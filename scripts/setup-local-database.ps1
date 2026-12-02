param(
    [string]$PostgresBin = 'C:\Program Files\PostgreSQL\18\bin',
    [string]$DatabaseHost = '127.0.0.1',
    [int]$DatabasePort = 5432,
    [string]$AdminUser = 'postgres',
    [ValidatePattern('^[a-z][a-z0-9_]{0,62}$')]
    [string]$DatabaseName = 'document_approval',
    [ValidatePattern('^[a-z][a-z0-9_]{0,62}$')]
    [string]$ApplicationUser = 'document_app',
    [switch]$Start
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$localDirectory = Join-Path $projectRoot '.local'
$configPath = Join-Path $localDirectory 'database.json'
$statusPath = Join-Path $localDirectory 'setup-status.json'
$psql = Join-Path $PostgresBin 'psql.exe'
New-Item -ItemType Directory -Path $localDirectory -Force | Out-Null

function Set-SetupStatus([string]$State, [string]$Message) {
    @{ state = $State; message = $Message; updatedAt = [DateTimeOffset]::Now.ToString('o') } |
        ConvertTo-Json | Set-Content -LiteralPath $statusPath -Encoding utf8
}

function Invoke-DatabaseSql([string]$Sql, [string]$Database = 'postgres', [string]$User = $AdminUser) {
    # SQL travels over stdin, never command-line arguments. Do not enable SQL echoing.
    $result = $Sql | & $psql -X -w -q -A -t -v ON_ERROR_STOP=1 -h $DatabaseHost -p $DatabasePort -U $User -d $Database 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw 'PostgreSQL could not complete the command. Check the password, server settings, and CREATE ROLE / CREATE DATABASE permissions.'
    }
    return (($result | ForEach-Object { "$_" }) -join "`n").Trim()
}

function Protect-LocalSecret([string]$Value) {
    return ConvertFrom-SecureString (ConvertTo-SecureString $Value -AsPlainText -Force)
}

$savedPgPassword = [Environment]::GetEnvironmentVariable('PGPASSWORD', 'Process')
try {
    if (-not $IsWindows -and $PSVersionTable.PSVersion.Major -ge 6) { throw 'This setup uses Windows user-bound encryption. Run it on Windows.' }
    if (-not (Test-Path -LiteralPath $psql)) { throw "PostgreSQL tools were not found in $PostgresBin" }
    if (Test-Path -LiteralPath $configPath) {
        throw 'A local application configuration already exists. Use scripts/start-local-backend.ps1 to start it. Setup does not overwrite existing credentials.'
    }
    Write-Host 'Folio local PostgreSQL setup' -ForegroundColor Cyan
    Write-Host "Server: ${DatabaseHost}:$DatabasePort | Admin account: $AdminUser"
    Write-Host 'Your PostgreSQL admin password will not be saved or printed.'
    Set-SetupStatus 'waiting-for-password' 'Enter the PostgreSQL admin password in the setup window.'
    $adminSecret = Read-Host 'PostgreSQL admin password (the password used by your database tool)' -AsSecureString
    $env:PGPASSWORD = [System.Net.NetworkCredential]::new('', $adminSecret).Password
    [void](Invoke-DatabaseSql 'SELECT 1;')
    $databaseExists = Invoke-DatabaseSql "SELECT count(*) FROM pg_database WHERE datname = '$DatabaseName';"
    $roleExists = Invoke-DatabaseSql "SELECT count(*) FROM pg_roles WHERE rolname = '$ApplicationUser';"
    if ($databaseExists -ne '0' -or $roleExists -ne '0') {
        throw 'The proposed database or application role already exists. Nothing was changed. Choose unused names with -DatabaseName and -ApplicationUser, or configure that existing connection separately.'
    }
    Set-SetupStatus 'waiting-for-account-password' 'Choose a password for the local development author and reviewer accounts.'
    Write-Host ''
    Write-Host 'Choose a LOCAL DEVELOPMENT password for author@example.com and reviewer@example.com.'
    Write-Host 'New people will create their own author accounts using Sign up. Reviewer access is not public.'
    do {
        $demoSecret = Read-Host 'Local development account password (12+ characters, at most 72 UTF-8 bytes)' -AsSecureString
        $demoPassword = [System.Net.NetworkCredential]::new('', $demoSecret).Password
        $valid = -not [string]::IsNullOrWhiteSpace($demoPassword) -and $demoPassword.Length -ge 12 -and [Text.Encoding]::UTF8.GetByteCount($demoPassword) -le 72
        if (-not $valid) { Write-Host 'Please choose a password within those limits.' -ForegroundColor Yellow }
    } until ($valid)
    $confirmSecret = Read-Host 'Confirm the local development account password' -AsSecureString
    if ($demoPassword -cne [System.Net.NetworkCredential]::new('', $confirmSecret).Password) { throw 'The account passwords did not match. No database or role was created.' }

    $bytes = New-Object byte[] 32
    $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $generator.GetBytes($bytes) } finally { $generator.Dispose() }
    $applicationPassword = -join ($bytes | ForEach-Object { $_.ToString('x2') })
    $config = @{
        url = "jdbc:postgresql://${DatabaseHost}:${DatabasePort}/${DatabaseName}"
        username = $ApplicationUser
        password = Protect-LocalSecret $applicationPassword
        developmentPassword = Protect-LocalSecret $demoPassword
        databaseName = $DatabaseName
        databaseHost = $DatabaseHost
        databasePort = $DatabasePort
        ready = $false
    }
    # Retain an encrypted recovery configuration if provisioning is interrupted after creating the role.
    $config | ConvertTo-Json | Set-Content -LiteralPath $configPath -Encoding utf8
    Set-SetupStatus 'creating-database' 'Creating the dedicated database and application login.'
    [void](Invoke-DatabaseSql "CREATE ROLE $ApplicationUser LOGIN PASSWORD '$applicationPassword' NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;")
    [void](Invoke-DatabaseSql "CREATE DATABASE $DatabaseName OWNER $ApplicationUser ENCODING 'UTF8' TEMPLATE template0;")
    $env:PGPASSWORD = $applicationPassword
    [void](Invoke-DatabaseSql 'SELECT 1;' $DatabaseName $ApplicationUser)
    $config.ready = $true
    $config | ConvertTo-Json | Set-Content -LiteralPath $configPath -Encoding utf8
    Set-SetupStatus 'database-ready' "Created $DatabaseName with a dedicated application login."
    Write-Host "Created database '$DatabaseName' and application login '$ApplicationUser'." -ForegroundColor Green
    Write-Host 'The application credential is encrypted for your Windows account in .local/database.json.'
    Write-Host 'Your PostgreSQL admin password was not saved. Existing databases were not modified.'
} catch {
    Set-SetupStatus 'error' $_.Exception.Message
    Write-Host $_.Exception.Message -ForegroundColor Red
    throw
} finally {
    [Environment]::SetEnvironmentVariable('PGPASSWORD', $savedPgPassword, 'Process')
    $adminSecret = $null; $demoSecret = $null; $confirmSecret = $null
    $applicationPassword = $null; $demoPassword = $null
}

if ($Start) { & (Join-Path $PSScriptRoot 'start-local-backend.ps1') }
