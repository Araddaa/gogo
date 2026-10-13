# Runs Gamgam on a Colab T4 GPU through WSL (the Colab CLI does not support Windows) and connects this PC's site to it.
# run.bat calls this automatically when .env has GOGO_MASCOT_COLAB=true (start before the site, stop when it ends).
#
#   pwsh -File ai/start-colab-mascot.ps1                    # start on Colab and print the endpoint
#   pwsh -File ai/start-colab-mascot.ps1 -WriteEnv          # also put the endpoint and key in .env
#   pwsh -File ai/start-colab-mascot.ps1 -Status
#   pwsh -File ai/start-colab-mascot.ps1 -Stop              # release the GPU when you are done (it uses Colab quota)
#   pwsh -File ai/start-colab-mascot.ps1 -Stop -RestoreEnv  # ... and point .env back at the local server
#   pwsh -File ai/start-colab-mascot.ps1 -Hold              # keep the runtime from idling out; runs until stopped
#
# The endpoint is a temporary trycloudflare.com address: it changes on every new Colab session and stops working when
# the session ends, so run this again (with -WriteEnv) each time and restart the site.
# Works in Windows PowerShell 5.1 (run.bat) and PowerShell 7.
param([switch]$WriteEnv, [switch]$Status, [switch]$Stop, [switch]$RestoreEnv, [switch]$Hold, [string]$Distro = 'Ubuntu-24.04')
$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$envFile = if ($env:GOGO_ENV_FILE) { $env:GOGO_ENV_FILE } else { Join-Path $root '.env' }
$localEndpoint = 'http://127.0.0.1:8083/v1/mascot/chat'

# Sets (value) or removes ($null) keys in .env, keeping every other line as it is (UTF-8 without BOM).
function Update-EnvFile([System.Collections.IDictionary]$values) {
    $lines = New-Object 'System.Collections.Generic.List[string]'
    if (Test-Path -LiteralPath $envFile) { foreach ($line in [IO.File]::ReadAllLines($envFile, [Text.Encoding]::UTF8)) { $lines.Add($line) } }
    foreach ($name in $values.Keys) {
        $pattern = '^\s*' + [regex]::Escape($name) + '\s*='
        $index = -1
        for ($i = 0; $i -lt $lines.Count; $i++) { if ($lines[$i] -match $pattern) { $index = $i; break } }
        if ($null -eq $values[$name]) { if ($index -ge 0) { $lines.RemoveAt($index) } }
        elseif ($index -ge 0) { $lines[$index] = "$name=$($values[$name])" }
        else { $lines.Add("$name=$($values[$name])") }
    }
    [IO.File]::WriteAllLines($envFile, $lines, (New-Object Text.UTF8Encoding($false)))
}

$script = (wsl.exe -d $Distro wslpath -a ((Join-Path $PSScriptRoot 'colab/colab-mascot.sh') -replace '\\', '/')) -replace "`0", ''
if ($LASTEXITCODE -ne 0) { throw "WSL distro '$Distro' is not available. Install it with: wsl --install -d $Distro" }
$command = if ($Stop) { 'stop' } elseif ($Status) { 'status' } else { 'start' }
if ($Hold) {
    # Blocks until this process is ended (tools/colab-watchdog.ps1 starts and ends it with run.bat).
    wsl.exe -d $Distro bash $script.Trim() hold *> $null
    return
}

$endpoint = $null
$apiKey = $null
# Windows PowerShell 5.1 turns a native command's stderr line into a terminating error under 'Stop' (the Colab CLI
# prints update notices there), so read the output with 'Continue' and judge success by the exit code.
$ErrorActionPreference = 'Continue'
wsl.exe -d $Distro bash $script.Trim() $command 2>&1 | ForEach-Object {
    $line = "$_" -replace "`0", ''
    if ($line -match '^GAMGAM_KEY=([A-Za-z0-9_-]{16,})\s*$') { $apiKey = $Matches[1]; return }  # never echo the key
    Write-Host $line
    if ($line -match '^GAMGAM_ENDPOINT=(https://[a-z0-9-]+\.trycloudflare\.com/v1/mascot/chat)\s*$') { $endpoint = $Matches[1] }
}
$exitCode = $LASTEXITCODE
$ErrorActionPreference = 'Stop'
if ($command -eq 'stop' -and $RestoreEnv -and (Test-Path -LiteralPath $envFile)) {
    # The tunnel address dies with the session: point the site back at this PC so a later run.bat works without Colab.
    Update-EnvFile ([ordered]@{ GOGO_MASCOT_SLM_ENDPOINT = $localEndpoint; GOGO_MASCOT_SLM_KEY = $null })
    Write-Host '.env: GOGO_MASCOT_SLM_ENDPOINT restored to the local server.'
}
if ($exitCode -ne 0) { throw "Colab $command failed (exit $exitCode)." }
if ($command -ne 'start') { return }
if (!$endpoint) { throw 'The Colab setup finished without an endpoint. Check the output above.' }
if (!$apiKey) { throw 'The Colab setup finished without an API key. Check the output above.' }

Write-Host ''
Write-Host "Gamgam on Colab: $endpoint" -ForegroundColor Green
# GOGO_MASCOT_RECOMMEND_TIMEOUT_MS is the request budget MascotSlmService reads (1000-60000 ms).
$settings = [ordered]@{
    GOGO_MASCOT_SLM_ENABLED          = 'true'
    GOGO_MASCOT_SLM_ENDPOINT         = $endpoint
    GOGO_MASCOT_SLM_KEY              = $apiKey
    GOGO_MASCOT_RECOMMEND_TIMEOUT_MS = '45000'
}
if (!$WriteEnv) {
    Write-Host 'Put these lines in .env (or rerun with -WriteEnv), then restart the site. Keep the key private:'
    foreach ($name in $settings.Keys) { Write-Host "  $name=$($settings[$name])" }
    return
}
Update-EnvFile $settings
Write-Host 'Updated .env with the Colab endpoint and key.'
