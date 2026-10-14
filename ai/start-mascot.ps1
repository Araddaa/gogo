param([switch]$Background, [int]$Port = 8083, [int]$Threads = 8)
$ErrorActionPreference = 'Stop'
$mascotWorkspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$mascotPython = Join-Path $PSScriptRoot '.venv/Scripts/python.exe'
$mascotScript = Join-Path $PSScriptRoot 'mascot/server.py'
$mascotAdapter = Join-Path $PSScriptRoot 'models/mascot-v1/adapter'
$mascotVersion = 'gamgam-qwen3-0.6b-lora-v1'
$mascotModel = $null
$mascotActive = Join-Path $PSScriptRoot 'models/mascot-active.json'
& (Join-Path $PSScriptRoot 'start-recommendation.ps1') -Threads $Threads
# The optional 4B second opinion must never stop the mascot from starting.
try { & (Join-Path $PSScriptRoot 'start-escalation.ps1') -Threads $Threads } catch { Write-Warning "Gamgam 4B escalation skipped: $($_.Exception.Message)" }
if (Test-Path -LiteralPath $mascotActive) {
    $mascotSelection = Get-Content -LiteralPath $mascotActive -Raw -Encoding UTF8 | ConvertFrom-Json
    $mascotAdapter = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot $mascotSelection.adapter))
    $mascotModelRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot 'models')) + [IO.Path]::DirectorySeparatorChar
    if (!$mascotAdapter.StartsWith($mascotModelRoot, [StringComparison]::OrdinalIgnoreCase) -or $mascotSelection.modelVersion -notmatch '^gamgam-(qwen3-(0\.6b|1\.7b)|qwen2\.5-1\.5b)-lora-v[0-9]+$') { throw 'Invalid active mascot model selection.' }
    $mascotVersion = $mascotSelection.modelVersion
    if ($mascotSelection.baseModel) {
        $mascotModel = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot $mascotSelection.baseModel))
        $mascotAiRoot = [IO.Path]::GetFullPath($PSScriptRoot) + [IO.Path]::DirectorySeparatorChar
        if (!$mascotModel.StartsWith($mascotAiRoot, [StringComparison]::OrdinalIgnoreCase)) { throw 'Base model must be inside ai.' }
    }
}
if (!$mascotModel) {
    $mascotCache = Join-Path $PSScriptRoot 'runs/benchmark/cache/models--Qwen--Qwen3-0.6B/snapshots'
    $mascotSnapshots = @(Get-ChildItem -LiteralPath $mascotCache -Directory | Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'model.safetensors') })
    if ($mascotSnapshots.Count) { $mascotModel = $mascotSnapshots[0].FullName }
}
if (!(Test-Path -LiteralPath $mascotPython) -or !$mascotModel -or !(Test-Path -LiteralPath (Join-Path $mascotModel 'config.json')) -or !(Test-Path -LiteralPath (Join-Path $mascotAdapter 'adapter_model.safetensors'))) {
    throw 'Prepare the Python environment, base model cache, and trained adapter. See ai/mascot/README.md.'
}
try {
    $mascotHealth = Invoke-RestMethod -Uri "http://127.0.0.1:$Port/health" -TimeoutSec 2
    if ($mascotHealth.modelVersion -eq $mascotVersion -and ($mascotHealth.chatBackend -eq 'llama.cpp' -or $mascotHealth.quantization -eq 'fp32')) { Write-Output "Gamgam SLM is already running (127.0.0.1:$Port)."; return }
    throw 'Another service is using this port.'
} catch {
    if ($_.Exception.Message -eq 'Another service is using this port.') { throw }
}
$mascotProbe = New-Object Net.Sockets.TcpClient
try {
    $mascotConnection = $mascotProbe.ConnectAsync('127.0.0.1', $Port)
    if ($mascotConnection.Wait(500) -and $mascotProbe.Connected) { throw 'Another service is using this port.' }
} catch {
    if ($_.Exception.Message -eq 'Another service is using this port.') { throw }
} finally { $mascotProbe.Dispose() }
if (!$Background) {
    Push-Location $mascotWorkspace
    try { & $mascotPython -u $mascotScript --model $mascotModel --adapter $mascotAdapter --port $Port --threads $Threads }
    finally { Pop-Location }
    return
}
$mascotRunDirectory = Join-Path $PSScriptRoot 'runs/mascot'
New-Item -ItemType Directory -Path $mascotRunDirectory -Force | Out-Null
$mascotArguments = @('-u', ('"' + $mascotScript + '"'), '--model', ('"' + $mascotModel + '"'), '--adapter', ('"' + $mascotAdapter + '"'), '--port', $Port, '--threads', $Threads)
$mascotProcess = Start-Process -FilePath $mascotPython -ArgumentList $mascotArguments -WorkingDirectory $mascotWorkspace -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $mascotRunDirectory 'service.log') -RedirectStandardError (Join-Path $mascotRunDirectory 'service-errors.log')
$mascotProcess.Id | Set-Content -LiteralPath (Join-Path $mascotRunDirectory 'service.pid')
for ($mascotAttempt = 0; $mascotAttempt -lt 30; $mascotAttempt++) {
    if ($mascotProcess.HasExited) { throw 'Gamgam SLM exited during startup. Check ai/runs/mascot/service-errors.log.' }
    try {
        $mascotHealth = Invoke-RestMethod -Uri "http://127.0.0.1:$Port/health" -TimeoutSec 1
        if ($mascotHealth.modelVersion -eq $mascotVersion -and ($mascotHealth.chatBackend -eq 'llama.cpp' -or $mascotHealth.quantization -eq 'fp32')) {
            Write-Output "Gamgam SLM is ready (PID $($mascotProcess.Id), 127.0.0.1:$Port)."; return
        }
    } catch { }
    Start-Sleep -Milliseconds 500
}
throw 'Gamgam SLM did not become ready. Check ai/runs/mascot/service-errors.log.'
