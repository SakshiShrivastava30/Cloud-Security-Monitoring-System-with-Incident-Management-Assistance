# Starts the React dashboard on http://localhost:5173
$Host.UI.RawUI.WindowTitle = "4 - Frontend"
Set-Location (Join-Path $PSScriptRoot "..\Frontend\cloud-monitoring-frontend")
if (-not (Test-Path "node_modules")) {
    npm install
}
npm run dev
