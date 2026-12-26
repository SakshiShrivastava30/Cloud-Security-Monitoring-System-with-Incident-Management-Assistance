"""
Automatic Asset Discovery for the monitoring agent.

Collects details about this computer (hostname, IP, OS, CPU, RAM, storage and
basic security weaknesses) and reports them to the backend, which creates the
asset the first time and updates the same asset on every later report.

Every computer gets a permanent Agent ID, saved in
    %LOCALAPPDATA%\\SystemMonitor\\agent_id.txt
so the backend can recognise it again even if its name or IP address changes.

This module is read-only: it never changes any system setting.

Usage:
    python asset_discovery.py --print     # show what would be sent, send nothing
    python asset_discovery.py             # collect and send one report
sync_events.py --watch also sends a report at start-up and then every
ASSET_REPORT_INTERVAL_SECONDS (default 600 = 10 minutes).

Environment variables:
    MONITOR_AGENT_API_KEY          required for sending (same key as event sync)
    MONITOR_ASSET_API_URL          optional; default derived from MONITOR_API_URL,
                                   i.e. http://localhost:8080/api/monitor/assets/report
    MONITOR_AGENT_ID               optional; force a specific Agent ID
"""

import argparse
import getpass
import json
import os
import platform
import socket
import subprocess
import urllib.error
import urllib.request
import uuid
from datetime import datetime, timezone
from pathlib import Path

from agent_tls import https_context

try:
    import psutil
except ImportError:  # the monitor already needs psutil, but stay safe
    psutil = None

try:
    import winreg  # Windows only
except ImportError:
    winreg = None

IS_WINDOWS = platform.system() == "Windows"
AGENT_VERSION = "1.1"
DATA_DIR = Path(os.environ.get("LOCALAPPDATA", str(Path.home()))) / "SystemMonitor"
AGENT_ID_FILE = DATA_DIR / "agent_id.txt"
REQUEST_TIMEOUT = 30
GB = 1024 ** 3

# Read-only Windows checks, one PowerShell call. Each part has its own try/catch
# so a missing permission only loses that one value.
_WINDOWS_CHECKS = r"""
$o = [ordered]@{}
try { $cs = Get-CimInstance Win32_ComputerSystem -ErrorAction Stop; $o.manufacturer = $cs.Manufacturer; $o.model = $cs.Model; $o.domain = $cs.Domain } catch {}
try { $os = Get-CimInstance Win32_OperatingSystem -ErrorAction Stop; $o.os_caption = $os.Caption; $o.os_build = $os.BuildNumber; $o.os_architecture = $os.OSArchitecture } catch {}
try { $m = Get-MpComputerStatus -ErrorAction Stop; $o.defender = @{available=$true; real_time=$m.RealTimeProtectionEnabled; antivirus=$m.AntivirusEnabled; signature_age_days=$m.AntivirusSignatureAge} } catch { $o.defender = @{available=$false} }
try { $o.firewall = @(Get-NetFirewallProfile -ErrorAction Stop | ForEach-Object { @{name=$_.Name; enabled=[bool]$_.Enabled} }) } catch {}
try { $h = Get-HotFix -ErrorAction Stop | Where-Object { $_.InstalledOn } | Sort-Object InstalledOn -Descending | Select-Object -First 1; if ($h) { $o.latest_hotfix = @{id=$h.HotFixID; installed_on=$h.InstalledOn.ToString('yyyy-MM-dd')} } } catch {}
try { $o.uac_enabled = ((Get-ItemProperty 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Policies\System' -ErrorAction Stop).EnableLUA -eq 1) } catch {}
try { $o.rdp_enabled = ((Get-ItemProperty 'HKLM:\System\CurrentControlSet\Control\Terminal Server' -ErrorAction Stop).fDenyTSConnections -eq 0) } catch {}
try { $o.smb1_enabled = [bool](Get-SmbServerConfiguration -ErrorAction Stop).EnableSMB1Protocol } catch {}
try { $g = Get-LocalUser -Name 'Guest' -ErrorAction Stop; $o.guest_enabled = [bool]$g.Enabled } catch {}
try { $o.reboot_pending = (Test-Path 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\WindowsUpdate\Auto Update\RebootRequired') } catch {}
try { $b = Get-BitLockerVolume -MountPoint $env:SystemDrive -ErrorAction Stop; $o.bitlocker_system_drive = [string]$b.ProtectionStatus } catch {}
try { $o.usb_devices = @(Get-PnpDevice -PresentOnly -ErrorAction Stop | Where-Object { $_.InstanceId -like 'USB\*' } | ForEach-Object { @{name=$_.FriendlyName; class=[string]$_.Class; manufacturer=$_.Manufacturer} }) } catch {}
$o | ConvertTo-Json -Depth 5 -Compress
"""


# ---------------------------------------------------------------- agent id

def _machine_guid():
    """Windows' own per-installation id. Used to derive a stable Agent ID."""
    if winreg is None:
        return None
    try:
        with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE,
                            r"SOFTWARE\Microsoft\Cryptography") as key:
            return winreg.QueryValueEx(key, "MachineGuid")[0]
    except OSError:
        return None


def get_agent_id():
    """Permanent id for this computer. Created once, then read from disk.
    Derived from the Windows MachineGuid when possible, so deleting the file
    still gives the same id back on the same machine."""
    forced = os.environ.get("MONITOR_AGENT_ID", "").strip()
    if forced:
        return forced
    try:
        saved = AGENT_ID_FILE.read_text(encoding="utf-8").strip()
        if saved:
            return saved
    except OSError:
        pass

    guid = _machine_guid()
    agent_id = str(uuid.uuid5(uuid.NAMESPACE_DNS, f"csm-agent.{guid}")) if guid else str(uuid.uuid4())
    try:
        DATA_DIR.mkdir(parents=True, exist_ok=True)
        AGENT_ID_FILE.write_text(agent_id, encoding="utf-8")
    except OSError:
        pass  # still usable for this run
    return agent_id


# ---------------------------------------------------------------- collectors

def _primary_ip():
    """IP address used for outgoing traffic. A UDP 'connect' sends no packets."""
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        sock.connect(("8.8.8.8", 80))
        return sock.getsockname()[0]
    except OSError:
        try:
            return socket.gethostbyname(socket.gethostname())
        except OSError:
            return None
    finally:
        sock.close()


def _network(primary_ip):
    interfaces, mac = [], None
    if psutil is None:
        return interfaces, mac
    stats = psutil.net_if_stats()
    for name, addrs in psutil.net_if_addrs().items():
        ipv4 = [a.address for a in addrs if a.family == socket.AF_INET]
        ipv4 = [ip for ip in ipv4 if not ip.startswith(("127.", "169.254."))]
        if not ipv4:
            continue
        link = [a.address for a in addrs if getattr(psutil, "AF_LINK", None) == a.family]
        iface_mac = link[0].replace("-", ":").upper() if link else None
        interfaces.append({
            "name": name,
            "ipv4": ipv4,
            "mac": iface_mac,
            "up": bool(stats.get(name).isup) if stats.get(name) else None,
        })
        if primary_ip in ipv4:
            mac = iface_mac
    return interfaces, mac


def _cpu_model():
    if winreg is not None:
        try:
            with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE,
                                r"HARDWARE\DESCRIPTION\System\CentralProcessor\0") as key:
                return winreg.QueryValueEx(key, "ProcessorNameString")[0].strip()
        except OSError:
            pass
    if Path("/proc/cpuinfo").exists():
        for line in Path("/proc/cpuinfo").read_text(errors="ignore").splitlines():
            if line.lower().startswith("model name"):
                return line.split(":", 1)[1].strip()
    return platform.processor() or None


def _windows_version():
    if winreg is None:
        return None
    try:
        with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE,
                            r"SOFTWARE\Microsoft\Windows NT\CurrentVersion") as key:
            def value(name):
                try:
                    return winreg.QueryValueEx(key, name)[0]
                except OSError:
                    return None
            return {"product": value("ProductName"), "display_version": value("DisplayVersion"),
                    "build": value("CurrentBuild")}
    except OSError:
        return None


def _storage():
    disks = []
    if psutil is None:
        return disks
    for part in psutil.disk_partitions(all=False):
        if "cdrom" in part.opts or not part.fstype or part.fstype == "squashfs":
            continue
        try:
            usage = psutil.disk_usage(part.mountpoint)
        except (PermissionError, OSError):
            continue
        if usage.total < GB:  # skip tiny system/recovery partitions
            continue
        disks.append({
            "mount": part.mountpoint,
            "filesystem": part.fstype,
            "total_gb": round(usage.total / GB, 1),
            "free_gb": round(usage.free / GB, 1),
            "used_percent": usage.percent,
        })
    return disks


def _run_windows_checks():
    if not IS_WINDOWS:
        return {}
    try:
        result = subprocess.run(
            ["powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
             "-Command", _WINDOWS_CHECKS],
            capture_output=True, text=True, timeout=90,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
        out = result.stdout.strip()
        return json.loads(out) if out else {}
    except (OSError, subprocess.SubprocessError, ValueError):
        return {}


# Plumbing that every USB controller shows; not useful in a device list.
_USB_NOISE = ("root hub", "host controller", "composite device", "generic usb hub", "usb hub")


def _usb_devices(checks):
    """Devices plugged in right now (keyboard, mouse, pendrive, phone...), Windows only."""
    devices, seen = [], set()
    raw = checks.pop("usb_devices", None) or []
    if isinstance(raw, dict):  # PowerShell sends a lone device as an object
        raw = [raw]
    for d in raw:
        if not isinstance(d, dict):
            continue
        name = (d.get("name") or "").strip()
        if not name or any(n in name.lower() for n in _USB_NOISE):
            continue
        key = (name, d.get("class"))
        if key in seen:
            continue
        seen.add(key)
        devices.append({"name": name, "class": d.get("class") or "", "manufacturer": d.get("manufacturer") or ""})
    return sorted(devices, key=lambda x: (x["class"], x["name"]))[:50]


# Ports that should not normally be reachable from the network.
# port: (severity, service, recommendation)
RISKY_PORTS = {
    21: ("HIGH", "FTP", "FTP sends passwords in clear text. Stop the FTP service or use SFTP."),
    23: ("HIGH", "Telnet", "Telnet sends everything in clear text. Disable it and use SSH."),
    5900: ("HIGH", "VNC", "Remote screen access. Stop VNC or allow it only through a VPN."),
    3389: ("MEDIUM", "Remote Desktop", "Allow RDP only through a VPN, or turn it off."),
    445: ("LOW", "SMB file sharing", "Normal on Windows; make sure the firewall blocks it on public networks."),
    139: ("LOW", "NetBIOS", "Legacy file sharing; disable NetBIOS over TCP/IP if not needed."),
    1433: ("MEDIUM", "SQL Server", "Database open to the network; bind it to localhost or firewall it."),
    3306: ("MEDIUM", "MySQL", "Database open to the network; bind it to localhost or firewall it."),
    5432: ("MEDIUM", "PostgreSQL", "Database open to the network; set listen_addresses = 'localhost' or firewall it."),
    27017: ("MEDIUM", "MongoDB", "Database open to the network; bind it to localhost or firewall it."),
    6379: ("MEDIUM", "Redis", "Redis open to the network; bind it to localhost and set a password."),
}
_LOCAL_ONLY = ("127.", "::1", "localhost")


def _listening_ports():
    """TCP ports this computer is listening on (read-only, uses psutil)."""
    if not psutil:
        return []
    try:
        conns = psutil.net_connections(kind="tcp")
    except (psutil.AccessDenied, OSError):
        return []
    found = {}
    for c in conns:
        if c.status != psutil.CONN_LISTEN or not c.laddr:
            continue
        ip, port = c.laddr.ip, c.laddr.port
        network = not ip.startswith(_LOCAL_ONLY)
        entry = found.setdefault(port, {"port": port, "address": ip, "network": network, "process": ""})
        if network and not entry["network"]:
            entry.update(address=ip, network=True)
        if not entry["process"] and c.pid:
            try:
                entry["process"] = psutil.Process(c.pid).name()
            except (psutil.Error, OSError):
                pass
    return sorted(found.values(), key=lambda e: e["port"])[:200]


def _finding(check, severity, title, recommendation):
    return {"check": check, "severity": severity, "title": title,
            "recommendation": recommendation}


def _vulnerabilities(checks, disks, ports=()):
    """Turn the read-only checks into a list of weaknesses. This is a basic
    configuration review, not a full CVE vulnerability scan."""
    found = []
    defender = checks.get("defender") or {}
    if defender.get("available"):
        if defender.get("real_time") is False:
            found.append(_finding("defender_realtime_off", "HIGH",
                                  "Defender real-time protection is off",
                                  "Turn real-time protection on in Windows Security."))
        if defender.get("antivirus") is False:
            found.append(_finding("antivirus_off", "HIGH", "Antivirus is disabled",
                                  "Enable Microsoft Defender Antivirus."))
        age = defender.get("signature_age_days")
        if isinstance(age, int) and age > 7:
            found.append(_finding("av_signatures_old", "MEDIUM",
                                  f"Antivirus signatures are {age} days old",
                                  "Run a Defender definitions update."))
    for profile in checks.get("firewall") or []:
        if profile.get("enabled") is False:
            found.append(_finding(f"firewall_off_{str(profile.get('name', '')).lower()}", "HIGH",
                                  f"Firewall {profile.get('name')} profile is off",
                                  "Turn the firewall on for this profile."))
    hotfix = checks.get("latest_hotfix") or {}
    if hotfix.get("age_days") is not None and hotfix["age_days"] > 60:
        found.append(_finding("updates_old", "MEDIUM",
                              f"Last Windows update was {hotfix['age_days']} days ago",
                              "Install pending Windows updates."))
    if checks.get("uac_enabled") is False:
        found.append(_finding("uac_disabled", "HIGH", "User Account Control is disabled",
                              "Enable UAC (EnableLUA = 1)."))
    if checks.get("smb1_enabled") is True:
        found.append(_finding("smb1_enabled", "HIGH", "SMBv1 protocol is enabled",
                              "Disable SMBv1; it is used by ransomware such as WannaCry."))
    if checks.get("guest_enabled") is True:
        found.append(_finding("guest_enabled", "MEDIUM", "Guest account is enabled",
                              "Disable the built-in Guest account."))
    if checks.get("rdp_enabled") is True:
        found.append(_finding("rdp_enabled", "LOW", "Remote Desktop is enabled",
                              "Disable RDP if it is not needed, or restrict it to VPN."))
    if checks.get("reboot_pending") is True:
        found.append(_finding("reboot_pending", "LOW", "A restart is pending to finish updates",
                              "Restart the computer to complete updates."))
    if checks.get("bitlocker_system_drive") in ("Off", "0"):
        found.append(_finding("bitlocker_off", "MEDIUM", "System drive is not encrypted",
                              "Turn on BitLocker for the system drive."))
    for disk in disks:
        if disk.get("used_percent", 0) >= 90:
            found.append(_finding(f"disk_full_{disk['mount']}", "LOW",
                                  f"Drive {disk['mount']} is {disk['used_percent']}% full",
                                  "Free up disk space; full disks stop logging and updates."))
    rdp_reported = any(f["check"] == "rdp_enabled" for f in found)
    for p in ports:
        rule = RISKY_PORTS.get(p["port"])
        if not rule or not p["network"] or (p["port"] == 3389 and rdp_reported):
            continue
        severity, service, advice = rule
        who = f" ({p['process']})" if p.get("process") else ""
        found.append(_finding(f"open_port_{p['port']}", severity,
                              f"Port {p['port']} {service} is open to the network{who}", advice))
    return found


def _patch_status(checks):
    """Matches the Asset Inventory values: Patched / Pending / Outdated."""
    age = (checks.get("latest_hotfix") or {}).get("age_days")
    if age is None:
        return None
    if age <= 30:
        return "Patched"
    return "Pending" if age <= 60 else "Outdated"


def collect_asset():
    """Gather everything about this computer into one report (read-only)."""
    checks = _run_windows_checks()
    hotfix = checks.get("latest_hotfix") or {}
    if hotfix.get("installed_on"):
        try:
            installed = datetime.strptime(hotfix["installed_on"], "%Y-%m-%d").replace(tzinfo=timezone.utc)
            hotfix["age_days"] = (datetime.now(timezone.utc) - installed).days
        except ValueError:
            pass

    primary_ip = _primary_ip()
    interfaces, mac = _network(primary_ip)
    disks = _storage()
    win = _windows_version() or {}

    if IS_WINDOWS:
        os_name = checks.get("os_caption") or win.get("product") or f"Windows {platform.release()}"
        os_version = " ".join(str(v) for v in (win.get("display_version"),
                                               f"build {checks.get('os_build') or win.get('build') or platform.version()}") if v)
    else:
        os_name = f"{platform.system()} {platform.release()}"
        try:
            os_name = platform.freedesktop_os_release().get("PRETTY_NAME", os_name)
        except (OSError, AttributeError):
            pass
        os_version = platform.version()

    memory = psutil.virtual_memory() if psutil else None
    usb = _usb_devices(checks)
    ports = _listening_ports()
    findings = _vulnerabilities(checks, disks, ports)

    return {
        "agentId": get_agent_id(),
        "agentVersion": AGENT_VERSION,
        "hostname": socket.gethostname(),
        "ipAddress": primary_ip,
        "macAddress": mac,
        "operatingSystem": os_name,
        "osVersion": os_version,
        "architecture": checks.get("os_architecture") or platform.machine(),
        "manufacturer": checks.get("manufacturer"),
        "model": checks.get("model"),
        "cpuModel": _cpu_model(),
        "cpuCores": psutil.cpu_count(logical=False) if psutil else None,
        "cpuThreads": psutil.cpu_count(logical=True) if psutil else os.cpu_count(),
        "ramTotalGb": round(memory.total / GB, 1) if memory else None,
        "ramUsedPercent": memory.percent if memory else None,
        "storageTotalGb": round(sum(d["total_gb"] for d in disks), 1) if disks else None,
        "storageFreeGb": round(sum(d["free_gb"] for d in disks), 1) if disks else None,
        "disks": disks,
        "networkInterfaces": interfaces,
        "loggedInUser": getpass.getuser(),
        "bootTime": (datetime.fromtimestamp(psutil.boot_time(), timezone.utc).isoformat()
                     if psutil else None),
        "patchStatus": _patch_status(checks),
        "latestHotfix": hotfix or None,
        "vulnerabilities": findings,
        "securityChecks": checks,
        "usbDevices": usb,
        "listeningPorts": ports,
        "collectedAt": datetime.now(timezone.utc).isoformat(),
    }


# ---------------------------------------------------------------- sending

def asset_api_url():
    explicit = os.environ.get("MONITOR_ASSET_API_URL")
    if explicit:
        return explicit
    events_url = os.environ.get("MONITOR_API_URL",
                                "http://localhost:8080/api/monitor/events/batch")
    return events_url.replace("/events/batch", "/assets/report")


def send_asset(report, api_key):
    """Returns (ok, message)."""
    request = urllib.request.Request(
        asset_api_url(),
        data=json.dumps(report, default=str).encode("utf-8"),
        headers={"Content-Type": "application/json", "X-Agent-Key": api_key},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=REQUEST_TIMEOUT,
                                    context=https_context()) as response:
            result = json.loads(response.read().decode("utf-8") or "{}")
        action = "created" if result.get("created") else "updated"
        return True, (f"Asset {result.get('assetId')} {action} "
                      f"({report['hostname']}, {len(report['vulnerabilities'])} finding(s))")
    except urllib.error.HTTPError as error:
        if error.code == 401:
            return False, ("Asset report: HTTP 401. Either MONITOR_AGENT_API_KEY does not match the backend, "
                           "or the backend is still running old code without the asset endpoint (restart it).")
        body = error.read().decode("utf-8", errors="replace")[:200]
        return False, f"Asset report: HTTP {error.code}: {body}"
    except (urllib.error.URLError, TimeoutError, ConnectionError) as error:
        return False, f"Asset report: backend unreachable ({getattr(error, 'reason', error)})"


def scan_requested(api_key):
    """True when someone pressed "Start scan" in the dashboard. Never raises."""
    from urllib.parse import urlencode
    url = asset_api_url().replace("/assets/report", "/assets/pending-scan")
    request = urllib.request.Request(f"{url}?{urlencode({'agentId': get_agent_id()})}",
                                     headers={"X-Agent-Key": api_key}, method="GET")
    try:
        with urllib.request.urlopen(request, timeout=10,
                                    context=https_context()) as response:
            return bool(json.loads(response.read().decode("utf-8") or "{}").get("scan"))
    except Exception:
        return False


def report_asset(api_key):
    """Collect and send one report. Never raises, so callers stay safe."""
    try:
        return send_asset(collect_asset(), api_key)
    except Exception as error:  # discovery must never break event syncing
        return False, f"Asset discovery failed: {error}"


def main():
    parser = argparse.ArgumentParser(description="Discover this computer and report it as an asset.")
    parser.add_argument("--print", action="store_true",
                        help="only show the collected details, do not send them")
    args = parser.parse_args()

    if args.print:
        print(json.dumps(collect_asset(), indent=2, default=str))
        return

    api_key = os.environ.get("MONITOR_AGENT_API_KEY")
    if not api_key:
        print("ERROR: MONITOR_AGENT_API_KEY environment variable is missing.")
        return
    ok, message = report_asset(api_key)
    print(message)


if __name__ == "__main__":
    main()
