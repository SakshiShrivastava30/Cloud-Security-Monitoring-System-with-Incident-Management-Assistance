# Opens the four windows needed to run the whole system:
#   1 Backend, 2 Monitor, 3 Sync, 4 Frontend
# Run from the repository root:
#   powershell -ExecutionPolicy Bypass -File .\start-all.ps1
# Type the PostgreSQL password in the "1 - Backend" window when it asks.
# To stop everything, press Ctrl+C in each window (or just close them).

$scripts = Join-Path $PSScriptRoot "scripts"

foreach ($name in "start-backend", "start-monitor", "start-sync", "start-frontend") {
    $file = Join-Path $scripts "$name.ps1"
    Start-Process powershell.exe -ArgumentList @("-NoExit", "-ExecutionPolicy", "Bypass", "-File", "`"$file`"")
    Start-Sleep -Seconds 1
}

Write-Host "Started 4 windows. Enter the PostgreSQL password in the '1 - Backend' window."
Write-Host "Opening the dashboard in your browser in 15 seconds..."
Start-Sleep -Seconds 15
Start-Process "http://localhost:5173"
