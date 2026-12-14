package com.example.demo.service;

import com.example.demo.entity.KnowledgeBaseEntry;

import java.util.List;

/**
 * Built-in Knowledge Base entries: one for every rule in AlertRuleEngine.
 * Added once on startup; Admins and Analysts can edit them afterwards.
 */
final class KnowledgeBaseDefaults {

    private KnowledgeBaseDefaults() {
    }

    private static KnowledgeBaseEntry e(String code, String name, String category, String severity,
                                        int weight, String mitre, String description,
                                        String investigate, String mitigate) {
        KnowledgeBaseEntry k = new KnowledgeBaseEntry();
        k.setRuleCode(code);
        k.setThreatName(name);
        k.setCategory(category);
        k.setSeverity(severity);
        k.setRiskWeight(weight);
        k.setMitreTechnique(mitre);
        k.setDescription(description);
        k.setInvestigationSteps(investigate);
        k.setMitigationSteps(mitigate);
        return k;
    }

    static List<KnowledgeBaseEntry> entries() {
        return List.of(
            e("HONEYPOT_SENSITIVE_ACCESS", "Access to decoy secrets", "Deception", "CRITICAL", 90,
                "T1552 Unsecured Credentials",
                "Someone requested decoy credentials, an API key or a token from the honeypot. "
                    + "Legitimate users never go there, so this is almost always an attacker looking for secrets.",
                """
                Note the source IP and the exact path requested in Honeypot Monitoring.
                Search Log Management for other events from the same IP in the last 24 hours.
                Check whether the IP belongs to your own network (a compromised internal machine) or the internet.
                Look for real sign-in attempts from the same IP on other systems.""",
                """
                Block the source IP at the firewall or cloud security group.
                If the IP is internal, isolate that machine and run a full antivirus scan.
                Rotate any real credentials that share a name or format with the decoy.
                Keep the honeypot running to keep collecting attacker behaviour."""),

            e("HONEYPOT_INTERACTION", "Honeypot interaction", "Deception", "HIGH", 70,
                "T1595 Active Scanning",
                "A request reached the decoy admin, login or dashboard pages. This usually means "
                    + "automated scanning or an attacker mapping the network.",
                """
                Check how many requests the IP made and which paths it tried.
                See if the same IP touched real services in Log Management.
                Check the user agent: scanners often identify themselves.""",
                """
                Block or rate-limit the IP if it keeps scanning.
                Make sure real admin pages are not reachable from the same network.
                Review firewall rules for ports that do not need to be open."""),

            e("DEFENDER_THREAT", "Malware not removed by Defender", "Malware", "CRITICAL", 90,
                "T1204 User Execution",
                "Microsoft Defender detected malware but could not clean or quarantine it, "
                    + "so the threat may still be active on the device.",
                """
                Open Windows Security > Protection history on the device and note the threat name and file path.
                Check System Activity Monitoring for processes started from that path.
                Find out how the file arrived: download, USB drive or email attachment.
                Check other devices for the same file name.""",
                """
                Disconnect the device from the network until it is clean.
                Run a Microsoft Defender Offline scan.
                Delete or quarantine the file by hand if Defender still cannot.
                Change passwords used on the device after it is clean."""),

            e("DEFENDER_THREAT_HANDLED", "Malware removed by Defender", "Malware", "MEDIUM", 50,
                "T1204 User Execution",
                "Defender found malware and removed or quarantined it. The device is probably safe, "
                    + "but the way the malware got there is still open.",
                """
                Check Protection history for the threat name and where the file was.
                Find out how it arrived (browser download, USB, email).
                Check whether it ran before it was removed.""",
                """
                Run a full scan to make sure nothing else is left.
                Teach the user about the source (e.g. unsafe download sites).
                Block the source website or file type if it keeps happening."""),

            e("DEFENDER_PROTECTION_DISABLED", "Antivirus protection turned off", "Defense Evasion", "HIGH", 85,
                "T1562.001 Disable or Modify Tools",
                "Real-time or scanning protection of Microsoft Defender was switched off. "
                    + "Malware often does this before doing anything else.",
                """
                Ask the device owner whether they turned it off and why.
                Check who was signed in at that time in Log Management.
                Look for new programs, services or startup entries around the same time.""",
                """
                Turn real-time protection back on.
                Enable Tamper Protection so programs cannot switch Defender off.
                Run a full scan if nobody can explain the change."""),

            e("EVENT_LOG_CLEARED", "Windows event log cleared", "Defense Evasion", "CRITICAL", 90,
                "T1070.001 Clear Windows Event Logs",
                "The Windows Security or System event log was cleared. Attackers do this to hide what they did.",
                """
                Find which account cleared the log (event 1102 or 104).
                Check what happened just before: sign-ins, new services, new programs.
                Compare with copies of the logs kept by this system in Log Management.""",
                """
                Treat the device as possibly compromised until explained.
                Limit who has administrator rights on the device.
                Keep forwarding logs to this system so a local clear cannot erase them."""),

            e("DISGUISED_EXECUTABLE", "Program disguised as a document", "Malware", "HIGH", 85,
                "T1036.007 Double File Extension",
                "A file name like invoice.pdf.exe pretends to be a document but is a program. "
                    + "This is a classic phishing trick.",
                """
                Find where the file came from (Downloads folder, email, USB).
                Check whether the file was opened in System Activity Monitoring.
                Upload the file hash to a malware scanner.""",
                """
                Delete the file and empty the recycle bin.
                Turn on "show file extensions" in Windows Explorer for users.
                Block double-extension attachments at the mail gateway."""),

            e("SUSPICIOUS_FILE", "Suspicious file in a risky location", "Execution", "MEDIUM", 45,
                "T1105 Ingress Tool Transfer",
                "A script or program appeared in a folder malware often uses (Temp, Downloads, AppData).",
                """
                Check the file name, size and who created it.
                Check if it is a known installer the user downloaded on purpose.
                Scan the file with antivirus.""",
                """
                Remove the file if it is not needed.
                Block script execution from Temp and Downloads with application control."""),

            e("SUSPICIOUS_PROCESS", "Suspicious program started", "Execution", "MEDIUM", 65,
                "T1059 Command and Scripting Interpreter",
                "A process started from an unusual location or with a suspicious command line "
                    + "(e.g. hidden PowerShell or encoded commands).",
                """
                Look at the full command line and the parent process.
                Check whether the user knowingly ran it.
                Look for network connections made by the process.""",
                """
                Stop the process and quarantine the program file.
                Restrict PowerShell to signed scripts where possible."""),

            e("STARTUP_PERSISTENCE", "Program added to startup", "Persistence", "MEDIUM", 70,
                "T1547.001 Registry Run Keys / Startup Folder",
                "Something registered itself to start automatically at sign-in. Malware uses this to survive reboots.",
                """
                Find the startup entry (Task Manager > Startup, or the Run registry key).
                Check the publisher and path of the program it starts.
                Check when it was added and what else happened at that time.""",
                """
                Disable the startup entry if it is not a known application.
                Remove the program if it is unwanted and scan the device."""),

            e("SERVICE_INSTALLED", "New Windows service installed", "Persistence", "MEDIUM", 60,
                "T1543.003 Windows Service",
                "A new background service was installed. Services run with high privileges and start automatically.",
                """
                Check the service name, path and account it runs as.
                Check whether a known software installation happened at that time.""",
                """
                Stop and disable the service if it is not expected.
                Limit who can install software on the device."""),

            e("ACCOUNT_LOCKOUT", "User account locked out", "Credential Access", "HIGH", 60,
                "T1110 Brute Force",
                "Too many wrong passwords locked an account. This can be a forgotten password or someone guessing it.",
                """
                Ask the user whether they mistyped their password.
                Check the source of the failed attempts (device or IP).
                Look for lockouts of other accounts at the same time (password spraying).""",
                """
                Reset the password if the user did not cause it.
                Turn on multi-factor authentication.
                Block the source IP if the attempts came from outside."""),

            e("REPEATED_FAILED_LOGINS", "Repeated failed logins", "Credential Access", "MEDIUM", 55,
                "T1110.001 Password Guessing",
                "Many failed sign-ins in a short time, a sign of password guessing.",
                """
                Check which account and from where the attempts came.
                Check whether any attempt succeeded afterwards.""",
                """
                Enforce strong passwords and account lockout.
                Enable multi-factor authentication."""),

            e("REMOVABLE_MEDIA_SUSPICIOUS", "Suspicious files on a USB drive", "Initial Access", "HIGH", 75,
                "T1091 Replication Through Removable Media",
                "A scan of a USB drive found programs or scripts that could infect the device.",
                """
                Find who plugged in the drive and where it came from.
                Check whether any file from the drive was opened.""",
                """
                Remove the drive and scan the device.
                Disable AutoRun and consider blocking unknown USB storage."""),

            e("SECURITY_POSTURE_WEAK", "Weak security settings", "Configuration", "MEDIUM", 40,
                "T1562 Impair Defenses",
                "A settings check found a weakness such as firewall off, old updates or no disk encryption.",
                """
                Open the alert to see which check failed.
                Check whether the setting was changed on purpose.""",
                """
                Fix the setting (turn the firewall on, install updates, enable BitLocker).
                Re-run the check from Compliance Manager."""),

            e("CRITICAL_EVENT", "Critical security event", "General", "CRITICAL", 85,
                "Varies",
                "The monitoring agent reported an event as critical that no specific rule covers yet.",
                """
                Read the event details in Log Management.
                Decide whether it is a real threat and which category it belongs to.""",
                """
                Follow the response steps for the closest category.
                Ask an Admin to add a specific Knowledge Base entry if it repeats."""),

            e("HIGH_SEVERITY_EVENT", "High severity security event", "General", "HIGH", 65,
                "Varies",
                "The monitoring agent reported a high severity event that no specific rule covers yet.",
                """
                Read the event details in Log Management.
                Check the device and user involved.""",
                """
                Follow the response steps for the closest category.
                Add a specific Knowledge Base entry if it keeps appearing.""")
        );
    }
}
