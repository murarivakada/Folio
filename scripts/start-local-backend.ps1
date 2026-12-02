param([int]$Port = 8080)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$localDirectory = Join-Path $projectRoot '.local'
$configPath = Join-Path $localDirectory 'database.json'
$statusPath = Join-Path $localDirectory 'setup-status.json'
$jarPath = Join-Path $projectRoot 'target\module1-Api-0.0.1-SNAPSHOT.jar'
$environmentNames = @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'SPRING_PROFILES_ACTIVE', 'DEV_AUTHOR_PASSWORD', 'DEV_REVIEWER_PASSWORD')
$savedEnvironment = @{}
foreach ($name in $environmentNames) { $savedEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }

function Write-BackendStatus([string]$State, [string]$Message) {
    @{ state = $State; message = $Message; updatedAt = [DateTimeOffset]::Now.ToString('o') } |
        ConvertTo-Json | Set-Content -LiteralPath $statusPath -Encoding utf8
}

try {
    if (-not (Test-Path -LiteralPath $configPath)) { throw 'Run scripts/setup-local-database.ps1 first.' }
    if (-not (Test-Path -LiteralPath $jarPath)) { throw 'Build the application JAR before starting the backend.' }
    $config = Get-Content -LiteralPath $configPath -Raw | ConvertFrom-Json
    if (-not $config.ready) { throw 'Database setup did not finish. Review .local/setup-status.json before starting.' }
    if ($config.postgresDataDirectory) {
        $pgCtl = Join-Path $config.postgresBin 'pg_ctl.exe'
        & $pgCtl -D $config.postgresDataDirectory status | Out-Null
        if ($LASTEXITCODE -ne 0) {
            $databaseProbe = [Net.Sockets.TcpClient]::new()
            try {
                try { $databasePortOccupied = $databaseProbe.ConnectAsync('127.0.0.1', [int]$config.databasePort).Wait(800) -and $databaseProbe.Connected } catch { $databasePortOccupied = $false }
            } finally { $databaseProbe.Dispose() }
            if ($databasePortOccupied) { throw 'The Folio database port is occupied by another process. No process was stopped.' }
            $databaseLog = Join-Path (Split-Path -Parent $config.postgresDataDirectory) 'server.log'
            & $pgCtl -D $config.postgresDataDirectory -l $databaseLog -o "-h 127.0.0.1 -p $($config.databasePort)" -w start
            if ($LASTEXITCODE -ne 0) { throw 'Could not start the Folio PostgreSQL instance. Inspect .local/postgres/server.log.' }
        }
    }
    $probe = [Net.Sockets.TcpClient]::new()
    try {
        $connection = $probe.ConnectAsync('127.0.0.1', $Port)
        try { $occupied = $connection.Wait(800) -and $probe.Connected } catch { $occupied = $false }
    } finally { $probe.Dispose() }
    if ($occupied) { throw "Port $Port is already in use. No process was stopped. Choose a free port with -Port." }

    $env:DB_URL = $config.url
    $env:DB_USERNAME = $config.username
    $env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', (ConvertTo-SecureString $config.password)).Password
    $demoPassword = [System.Net.NetworkCredential]::new('', (ConvertTo-SecureString $config.developmentPassword)).Password
    $env:SPRING_PROFILES_ACTIVE = 'dev'
    $env:DEV_AUTHOR_PASSWORD = $demoPassword
    $env:DEV_REVIEWER_PASSWORD = $demoPassword
    $javaPath = (Get-Command java -ErrorAction Stop).Source
    Write-BackendStatus 'starting-backend' 'Applying migrations and starting Spring Boot.'
    $backendProcess = Start-Process -FilePath $javaPath -ArgumentList @('-Xmx384m', '-XX:ActiveProcessorCount=2', '-jar', ('"' + $jarPath + '"'), '--server.address=127.0.0.1', "--server.port=$Port") -WorkingDirectory $projectRoot -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $localDirectory 'backend.log') -RedirectStandardError (Join-Path $localDirectory 'backend-error.log')
    $backendProcess.Id | Set-Content -LiteralPath (Join-Path $localDirectory 'backend.pid')
    $ready = $false
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        $backendProcess.Refresh()
        if ($backendProcess.HasExited) { throw 'The backend exited during startup. Check .local/backend.log and .local/backend-error.log.' }
        try {
            $response = Invoke-WebRequest -Uri "http://127.0.0.1:$Port/api/v1/csrf" -UseBasicParsing -TimeoutSec 2
            if ($response.StatusCode -eq 200) { $ready = $true; break }
        } catch { }
        Start-Sleep -Seconds 1
    }
    if (-not $ready) { throw 'The backend has not become ready yet. It may still be starting; inspect .local/backend.log.' }
    Write-BackendStatus 'ready' "Folio is connected to PostgreSQL at http://127.0.0.1:$Port/"
    Write-Host "Folio is running at http://127.0.0.1:$Port/" -ForegroundColor Green
    Write-Host 'Create your own author account using Create an account.'
    Write-Host 'For local reviewer access, sign in as reviewer@example.com using the development password you chose.'
} catch {
    if (Test-Path -LiteralPath $localDirectory) { Write-BackendStatus 'error' $_.Exception.Message }
    throw
} finally {
    foreach ($name in $savedEnvironment.Keys) { [Environment]::SetEnvironmentVariable($name, $savedEnvironment[$name], 'Process') }
    $demoPassword = $null
}
