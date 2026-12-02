# Sends new events from SQLite to the backend every few seconds.
# Safe to start before the backend is ready: it keeps retrying.
$Host.UI.RawUI.WindowTitle = "3 - Sync"
Set-Location (Join-Path $PSScriptRoot "..\Backend\monitor-agent")
python .\sync_events.py --watch
