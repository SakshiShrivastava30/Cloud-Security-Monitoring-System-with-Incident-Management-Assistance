# Starts the Windows endpoint monitor (writes events to local SQLite).
$Host.UI.RawUI.WindowTitle = "2 - Monitor"
Set-Location (Join-Path $PSScriptRoot "..")
python .\system_monitor_script.py
