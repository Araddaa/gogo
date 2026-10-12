$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'server-settings.ps1')
$projectRoot = Split-Path $PSScriptRoot -Parent
$fixtureRoot = Join-Path $projectRoot ('tmp/server-settings-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $fixtureRoot -Force | Out-Null
$fixtureFile = Join-Path $fixtureRoot 'server settings.env'
$passed = 0
function Assert-Host($name, $expected, $actual) {
    if ($actual -cne $expected) { throw "$name failed: expected [$expected], got [$actual]" }
    $script:passed++
    Write-Host "PASS $name"
}
function Set-Fixture([string]$text) {
    [System.IO.File]::WriteAllText($fixtureFile, $text, [System.Text.UTF8Encoding]::new($false))
}
Assert-Host 'missing file defaults to loopback' '127.0.0.1' (Resolve-GogoBindHost -EnvironmentHost '' -EnvFile (Join-Path $fixtureRoot 'missing.env'))
Set-Fixture "GOGO_BIND_HOST=0.0.0.0`nUNRELATED_SECRET=not-executed"
Assert-Host 'file supplies LAN bind' '0.0.0.0' (Resolve-GogoBindHost -EnvironmentHost '' -EnvFile $fixtureFile)
Assert-Host 'environment overrides file' '127.0.0.2' (Resolve-GogoBindHost -EnvironmentHost '127.0.0.2' -EnvFile $fixtureFile)
Assert-Host 'explicit argument overrides environment' '::1' (Resolve-GogoBindHost -BindHost '::1' -EnvironmentHost '127.0.0.2' -EnvFile $fixtureFile)
Set-Fixture " # GOGO_BIND_HOST=bad`n GOGO_BIND_HOST = `"0.0.0.0`" `n"
Assert-Host 'comments spaces and double quotes' '0.0.0.0' (Resolve-GogoBindHost -EnvironmentHost '' -EnvFile $fixtureFile)
Set-Fixture "GOGO_BIND_HOST='127.0.0.1'"
Assert-Host 'single quotes' '127.0.0.1' (Resolve-GogoBindHost -EnvironmentHost '' -EnvFile $fixtureFile)
Set-Fixture "GOGO_BIND_HOST=0.0.0.0`nGOGO_BIND_HOST=127.0.0.1"
Assert-Host 'last definition wins like Java settings' '127.0.0.1' (Resolve-GogoBindHost -EnvironmentHost '' -EnvFile $fixtureFile)
Set-Fixture "GOGO_BIND_HOST=`nOTHER=ignored"
Assert-Host 'empty setting defaults to loopback' '127.0.0.1' (Resolve-GogoBindHost -EnvironmentHost '' -EnvFile $fixtureFile)
Set-Fixture "GOGO_BIND_HOSTNAME=0.0.0.0`ngogo_bind_host=0.0.0.0`nBROKEN_LINE"
Assert-Host 'only exact key is accepted' '127.0.0.1' (Resolve-GogoBindHost -EnvironmentHost '' -EnvFile $fixtureFile)
Set-Fixture (([string][char]0xFEFF) + 'GOGO_BIND_HOST=0.0.0.0')
Assert-Host 'UTF-8 BOM' '0.0.0.0' (Resolve-GogoBindHost -EnvironmentHost '' -EnvFile $fixtureFile)
$marker = Join-Path $fixtureRoot 'must-not-exist.txt'
Set-Fixture ('GOGO_BIND_HOST=$(New-Item -ItemType File -Path ' + $marker + ')')
$literal = Resolve-GogoBindHost -EnvironmentHost '' -EnvFile $fixtureFile
if ((Test-Path -LiteralPath $marker) -or !$literal.StartsWith('$(')) { throw 'Env content executed' }
$passed++; Write-Host 'PASS env values remain literal data'

# Run the complete launcher with a fake Maven that only records arguments.
# No Java app, model, database, or network listener is started.
$mavenHome = Join-Path $fixtureRoot 'maven'
New-Item -ItemType Directory -Path (Join-Path $mavenHome 'bin') -Force | Out-Null
$fakeMaven = Join-Path $mavenHome 'bin/mvn.cmd'
[System.IO.File]::WriteAllLines($fakeMaven, @('@echo off', '> "%GOGO_TEST_ARGS_FILE%" echo %*', 'exit /b 0'), [System.Text.Encoding]::ASCII)
$keys = @('GOGO_BIND_HOST','GOGO_ENV_FILE','GOGO_SKIP_SETUP','GOGO_NO_PAUSE','GOGO_MASCOT_SLM_ENABLED','GOGO_TEST_ARGS_FILE','MAVEN_HOME')
$saved = @{}
foreach($key in $keys) { $saved[$key] = [Environment]::GetEnvironmentVariable($key, 'Process') }
Push-Location $projectRoot
try {
    $env:GOGO_ENV_FILE = $fixtureFile
    $env:GOGO_SKIP_SETUP = '1'
    $env:GOGO_NO_PAUSE = '1'
    $env:GOGO_MASCOT_SLM_ENABLED = 'false'
    $env:MAVEN_HOME = $mavenHome
    $env:GOGO_TEST_ARGS_FILE = Join-Path $fixtureRoot 'maven-args.txt'
    $env:GOGO_BIND_HOST = $null
    Set-Fixture 'GOGO_BIND_HOST=0.0.0.0'
    $launchOutput = @(& $env:ComSpec /d /c "`"$projectRoot\run.bat`"" 2>&1)
    if ($LASTEXITCODE -ne 0) { throw "File launcher failed: $launchOutput" }
    $argsText = [System.IO.File]::ReadAllText($env:GOGO_TEST_ARGS_FILE)
    if ($argsText -notmatch '-Djetty.http.host=0\.0\.0\.0') { throw 'File bind did not reach Maven' }
    $passed++; Write-Host 'PASS run.bat custom env file reaches Maven'

    $env:GOGO_BIND_HOST = '127.0.0.1'
    $launchOutput = @(& $env:ComSpec /d /c "`"$projectRoot\run.bat`"" 2>&1)
    if ($LASTEXITCODE -ne 0) { throw "Environment launcher failed: $launchOutput" }
    $argsText = [System.IO.File]::ReadAllText($env:GOGO_TEST_ARGS_FILE)
    if ($argsText -notmatch '-Djetty.http.host=127\.0\.0\.1') { throw 'Environment bind did not reach Maven' }
    $passed++; Write-Host 'PASS run.bat environment precedence reaches Maven'

    $env:GOGO_BIND_HOST = $null
    $env:GOGO_TEST_ARGS_FILE = Join-Path $fixtureRoot 'invalid-must-not-run.txt'
    Set-Fixture 'GOGO_BIND_HOST=127.0.0.1 & echo invalid'
    $launchOutput = @(& $env:ComSpec /d /c "`"$projectRoot\run.bat`"" 2>&1)
    if ($LASTEXITCODE -eq 0 -or (Test-Path -LiteralPath $env:GOGO_TEST_ARGS_FILE)) { throw 'Invalid host reached Maven' }
    $passed++; Write-Host 'PASS invalid bind is rejected before process launch'
} finally {
    Pop-Location
    foreach($key in $keys) { [Environment]::SetEnvironmentVariable($key, $saved[$key], 'Process') }
}
Write-Host "$passed checks passed. Fixtures: $fixtureRoot"
