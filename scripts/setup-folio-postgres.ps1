param(
    [string]$PostgresBin = 'C:\Program Files\PostgreSQL\18\bin',
    [ValidateRange(1024, 65535)]
    [int]$DatabasePort = 5433,
    [switch]$Start
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$localDirectory = Join-Path $projectRoot '.local'
$clusterRoot = Join-Path $localDirectory 'postgres'
$dataDirectory = Join-Path $clusterRoot 'data'
$passwordFile = Join-Path $clusterRoot 'init-password.txt'
$configPath = Join-Path $localDirectory 'database.json'
$statusPath = Join-Path $localDirectory 'setup-status.json'
$psql = Join-Path $PostgresBin 'psql.exe'
$pgCtl = Join-Path $PostgresBin 'pg_ctl.exe'
$savedPgPassword = [Environment]::GetEnvironmentVariable('PGPASSWORD', 'Process')
$started = $false
$finished = $false

function Set-FolioStatus([string]$State, [string]$Message) {
    @{ state = $State; message = $Message; updatedAt = [DateTimeOffset]::Now.ToString('o') } |
        ConvertTo-Json | Set-Content -LiteralPath $statusPath -Encoding utf8
}
function New-DatabasePassword {
    $bytes = New-Object byte[] 32
    $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $generator.GetBytes($bytes) } finally { $generator.Dispose() }
    return -join ($bytes | ForEach-Object { $_.ToString('x2') })
}
function Protect-FolioSecret([string]$Value) {
    return ConvertFrom-SecureString (ConvertTo-SecureString $Value -AsPlainText -Force)
}
function Invoke-FolioSql([string]$Sql, [string]$Database = 'postgres', [string]$User = 'folio_admin') {
    $result = $Sql | & $psql -X -w -q -A -t -v ON_ERROR_STOP=1 -h 127.0.0.1 -p $DatabasePort -U $User -d $Database 2>&1
    if ($LASTEXITCODE -ne 0) { throw 'The new Folio PostgreSQL instance could not complete setup. See .local/postgres/server.log.' }
}

New-Item -ItemType Directory -Path $localDirectory -Force | Out-Null
try {
    if (-not $IsWindows -and $PSVersionTable.PSVersion.Major -ge 6) { throw 'Run this script on Windows so credentials can use Windows user-bound encryption.' }
    if (Test-Path -LiteralPath $configPath) { throw 'A local configuration already exists. It has not been overwritten. Use scripts/start-local-backend.ps1 if setup was completed.' }
    if (Test-Path -LiteralPath $dataDirectory) { throw 'A Folio PostgreSQL data directory already exists. It has not been changed. Review the previous setup before retrying.' }
    if (-not (Test-Path -LiteralPath $psql)) { throw "PostgreSQL tools were not found in $PostgresBin" }
    $probe = [Net.Sockets.TcpClient]::new()
    try {
        try { $occupied = $probe.ConnectAsync('127.0.0.1', $DatabasePort).Wait(800) -and $probe.Connected } catch { $occupied = $false }
    } finally { $probe.Dispose() }
    if ($occupied) { throw "Port $DatabasePort is already in use. Choose another port; no existing process was stopped." }
    Write-Host 'Set up a separate local PostgreSQL instance for Folio' -ForegroundColor Cyan
    Write-Host "New instance: 127.0.0.1:$DatabasePort. Your existing PostgreSQL server is not changed."
    Write-Host 'No existing PostgreSQL password is needed. Database credentials are generated and encrypted locally.'
    Write-Host 'Choose an APP password for the development author@example.com and reviewer@example.com accounts.'
    Set-FolioStatus 'waiting-for-account-password' 'Choose a NEW local development app password in the Folio setup window.'
    do {
        $secret = Read-Host 'New APP password (12+ characters, at most 72 UTF-8 bytes)' -AsSecureString
        $demoPassword = [Net.NetworkCredential]::new('', $secret).Password
        $valid = -not [string]::IsNullOrWhiteSpace($demoPassword) -and $demoPassword.Length -ge 12 -and [Text.Encoding]::UTF8.GetByteCount($demoPassword) -le 72
        if (-not $valid) { Write-Host 'Please choose a password within those limits.' -ForegroundColor Yellow }
    } until ($valid)
    $confirmation = Read-Host 'Confirm the new APP password' -AsSecureString
    if ($demoPassword -cne [Net.NetworkCredential]::new('', $confirmation).Password) { throw 'Passwords did not match. No PostgreSQL instance was created.' }

    New-Item -ItemType Directory -Path $clusterRoot -Force | Out-Null
    $adminPassword = New-DatabasePassword
    $applicationPassword = New-DatabasePassword
    $config = @{
        url = "jdbc:postgresql://127.0.0.1:$DatabasePort/document_approval"
        username = 'document_app'
        password = Protect-FolioSecret $applicationPassword
        developmentPassword = Protect-FolioSecret $demoPassword
        databaseName = 'document_approval'
        databaseHost = '127.0.0.1'
        databasePort = $DatabasePort
        postgresBin = $PostgresBin
        postgresDataDirectory = $dataDirectory
        adminUsername = 'folio_admin'
        adminPassword = Protect-FolioSecret $adminPassword
        ready = $false
    }
    $config | ConvertTo-Json | Set-Content -LiteralPath $configPath -Encoding utf8
    Set-FolioStatus 'creating-instance' 'Initializing the separate password-protected PostgreSQL instance.'
    [IO.File]::WriteAllText($passwordFile, $adminPassword, [Text.UTF8Encoding]::new($false))
    & (Join-Path $PostgresBin 'initdb.exe') -D $dataDirectory -U folio_admin -A scram-sha-256 --pwfile=$passwordFile --encoding=UTF8 --locale=C
    if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL initialization failed. No existing PostgreSQL server was changed.' }
    Remove-Item -LiteralPath $passwordFile
    & $pgCtl -D $dataDirectory -l (Join-Path $clusterRoot 'server.log') -o "-h 127.0.0.1 -p $DatabasePort" -w start
    if ($LASTEXITCODE -ne 0) { throw 'The separate PostgreSQL instance did not start. See .local/postgres/server.log.' }
    $started = $true
    $env:PGPASSWORD = $adminPassword
    Invoke-FolioSql "CREATE ROLE document_app LOGIN PASSWORD '$applicationPassword' NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;"
    Invoke-FolioSql 'CREATE DATABASE document_approval OWNER document_app ENCODING ''UTF8'' TEMPLATE template0;'
    $env:PGPASSWORD = $applicationPassword
    Invoke-FolioSql 'SELECT 1;' 'document_approval' 'document_app'
    $config.ready = $true
    $config | ConvertTo-Json | Set-Content -LiteralPath $configPath -Encoding utf8
    $finished = $true
    Set-FolioStatus 'database-ready' "Folio database created on port $DatabasePort."
    Write-Host "Created document_approval on 127.0.0.1:$DatabasePort." -ForegroundColor Green
    Write-Host 'Generated database credentials are encrypted in .local/database.json for your Windows account.'
    Write-Host 'Your existing PostgreSQL server and databases were not changed.'
} catch {
    Set-FolioStatus 'error' $_.Exception.Message
    throw
} finally {
    if (Test-Path -LiteralPath $passwordFile) { Remove-Item -LiteralPath $passwordFile }
    if ($started -and -not $finished) { & $pgCtl -D $dataDirectory -m fast -w stop }
    [Environment]::SetEnvironmentVariable('PGPASSWORD', $savedPgPassword, 'Process')
    $adminPassword = $null; $applicationPassword = $null; $demoPassword = $null
    $secret = $null; $confirmation = $null
}
if ($Start) { & (Join-Path $PSScriptRoot 'start-local-backend.ps1') }
