param(
    [string]$PostgresBin = 'C:\Program Files\PostgreSQL\18\bin',
    [int]$Port = 55432,
    [ValidateSet('test', 'verify')]
    [string]$MavenPhase = 'test',
    [ValidateSet('', 'with-ui')]
    [string]$MavenProfile = ''
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$runDirectory = Join-Path ([IO.Path]::GetTempPath()) ('document-approval-postgres-test-' + [guid]::NewGuid().ToString('N'))
$dataDirectory = Join-Path $runDirectory 'data'
$passwordFile = Join-Path $runDirectory 'password.txt'
$logFile = Join-Path $runDirectory 'postgres.log'
$savedEnvironment = @{}
foreach ($name in @('TEST_DB_URL', 'TEST_DB_USERNAME', 'TEST_DB_PASSWORD', 'PGPASSWORD', 'MAVEN_OPTS')) {
    $savedEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}
$started = $false
$testExitCode = 1
try {
    New-Item -ItemType Directory -Path $runDirectory -Force | Out-Null
    Write-Host "Temporary PostgreSQL files: $runDirectory"
    $testPassword = [guid]::NewGuid().ToString('N')
    [IO.File]::WriteAllText($passwordFile, $testPassword, [Text.UTF8Encoding]::new($false))
    & (Join-Path $PostgresBin 'initdb.exe') -D $dataDirectory -U postgres -A scram-sha-256 --pwfile=$passwordFile --encoding=UTF8 --locale=C
    if ($LASTEXITCODE -ne 0) { throw 'Test PostgreSQL initialization failed.' }
    & (Join-Path $PostgresBin 'pg_ctl.exe') -D $dataDirectory -l $logFile -o "-h 127.0.0.1 -p $Port" -w start
    if ($LASTEXITCODE -ne 0) { throw "Test PostgreSQL startup failed. See $logFile" }
    $started = $true
    $env:PGPASSWORD = $testPassword
    & (Join-Path $PostgresBin 'createdb.exe') -h 127.0.0.1 -p $Port -U postgres document_approval_test
    if ($LASTEXITCODE -ne 0) { throw 'Test database creation failed.' }
    $env:TEST_DB_URL = "jdbc:postgresql://127.0.0.1:$Port/document_approval_test"
    $env:TEST_DB_USERNAME = 'postgres'
    $env:TEST_DB_PASSWORD = $testPassword
    $env:MAVEN_OPTS = "$($savedEnvironment['MAVEN_OPTS']) -Xmx256m -XX:ActiveProcessorCount=2"
    Push-Location $projectRoot
    try {
        $mavenArguments = @('clean', $MavenPhase)
        if ($MavenProfile) { $mavenArguments += "-P$MavenProfile" }
        & .\mvnw.cmd @mavenArguments
        $testExitCode = $LASTEXITCODE
    } finally {
        Pop-Location
    }
} finally {
    if ($started) {
        & (Join-Path $PostgresBin 'pg_ctl.exe') -D $dataDirectory -m fast -w stop
        if ($LASTEXITCODE -ne 0) { Write-Warning "Could not stop test PostgreSQL at $dataDirectory" }
    }
    if (Test-Path -LiteralPath $passwordFile) { Remove-Item -LiteralPath $passwordFile }
    foreach ($name in $savedEnvironment.Keys) {
        [Environment]::SetEnvironmentVariable($name, $savedEnvironment[$name], 'Process')
    }
}
exit $testExitCode
