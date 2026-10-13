# Runs Gamgam on a Colab T4 GPU through WSL (the Colab CLI does not support Windows) and connects this PC's site to it.
#
#   pwsh -File ai/start-colab-mascot.ps1             # start on Colab and print the endpoint
#   pwsh -File ai/start-colab-mascot.ps1 -WriteEnv   # also put it in .env (GOGO_MASCOT_SLM_ENABLED/ENDPOINT/TIMEOUT_MS)
#   pwsh -File ai/start-colab-mascot.ps1 -Status
#   pwsh -File ai/start-colab-mascot.ps1 -Stop       # release the GPU when you are done (it uses Colab quota)
#
# The endpoint is a temporary trycloudflare.com address: it changes on every new Colab session and stops working when
# the session ends, so run this again (with -WriteEnv) each time and restart the site.
param([switch]$WriteEnv, [switch]$Status, [switch]$Stop, [string]$Distro = 'Ubuntu-24.04')
$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$script = (wsl.exe -d $Distro wslpath -a ((Join-Path $PSScriptRoot 'colab/colab-mascot.sh') -replace '\\', '/')) -replace "`0", ''
if ($LASTEXITCODE -ne 0) { throw "WSL distro '$Distro' is not available. Install it with: wsl --install -d $Distro" }
$command = if ($Stop) { 'stop' } elseif ($Status) { 'status' } else { 'start' }

$endpoint = $null
$key = $null
wsl.exe -d $Distro bash $script.Trim() $command 2>&1 | ForEach-Object {
    $line = $_ -replace "`0", ''
    if ($line -match '^GAMGAM_KEY=([A-Za-z0-9_-]{16,})\s*$') { $key = $Matches[1]; return }  # never echo the key
    Write-Host $line
    if ($line -match '^GAMGAM_ENDPOINT=(https://[a-z0-9-]+\.trycloudflare\.com/v1/mascot/chat)\s*$') { $endpoint = $Matches[1] }
}
if ($LASTEXITCODE -ne 0) { throw "Colab $command failed (exit $LASTEXITCODE)." }
if ($command -ne 'start') { return }
if (!$endpoint) { throw 'The Colab setup finished without an endpoint. Check the output above.' }
if (!$key) { throw 'The Colab setup finished without an API key. Check the output above.' }

Write-Host ''
Write-Host "Gamgam on Colab: $endpoint" -ForegroundColor Green
# GOGO_MASCOT_RECOMMEND_TIMEOUT_MS is the request budget MascotSlmService reads (1000-60000 ms).
$settings = [ordered]@{
    GOGO_MASCOT_SLM_ENABLED          = 'true'
    GOGO_MASCOT_SLM_ENDPOINT         = $endpoint
    GOGO_MASCOT_SLM_KEY              = $key
    GOGO_MASCOT_RECOMMEND_TIMEOUT_MS = '45000'
}
if (!$WriteEnv) {
    Write-Host 'Put these lines in .env (or rerun with -WriteEnv), then restart the site. Keep the key private:'
    $settings.GetEnumerator() | ForEach-Object { Write-Host "  $($_.Key)=$($_.Value)" }
    return
}
$envFile = Join-Path $root '.env'
$lines = if (Test-Path -LiteralPath $envFile) { [Collections.Generic.List[string]](Get-Content -LiteralPath $envFile -Encoding UTF8) } else { [Collections.Generic.List[string]]::new() }
foreach ($key in $settings.Keys) {
    $index = $lines.FindIndex({ param($l) $l -match "^\s*$key\s*=" })
    if ($index -ge 0) { $lines[$index] = "$key=$($settings[$key])" } else { $lines.Add("$key=$($settings[$key])") }
}
Set-Content -LiteralPath $envFile -Value $lines -Encoding utf8NoBOM
Write-Host 'Updated .env. Restart the site (Enter in the run.bat window) to use it.'
