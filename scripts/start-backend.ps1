# Starts the Spring Boot backend. Asks for the PostgreSQL password (never stored).
$Host.UI.RawUI.WindowTitle = "1 - Backend (Spring Boot)"
Set-Location (Join-Path $PSScriptRoot "..\Backend")

if (-not $env:SPRING_DATASOURCE_URL) {
    $env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/cloud_security_monitoring"
}
if (-not $env:SPRING_DATASOURCE_USERNAME) {
    $env:SPRING_DATASOURCE_USERNAME = "postgres"
}
if (-not $env:SPRING_DATASOURCE_PASSWORD) {
    $secureDb = Read-Host "PostgreSQL password" -AsSecureString
    $env:SPRING_DATASOURCE_PASSWORD = [System.Net.NetworkCredential]::new("", $secureDb).Password
}
$env:SPRING_JPA_HIBERNATE_DDL_AUTO = "update"

if (-not $env:MONITOR_AGENT_API_KEY) {
    Write-Warning "MONITOR_AGENT_API_KEY is not set. The sync script will get HTTP 401 until it is."
}

if (-not $env:JWT_SECRET) {
    Write-Warning "JWT_SECRET is not set. A random key is used, so everyone must log in again after each restart."
}

.\mvnw.cmd spring-boot:run
