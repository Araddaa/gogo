param([int]$Threads=8)
# Optional second-opinion model for Gamgam (Qwen3-4B Q4_K_M, llama.cpp, 127.0.0.1:8086).
# Without the model file this does nothing and the mascot runs on the 1.7B model alone.
$ErrorActionPreference='Stop'
$escalationAi=[IO.Path]::GetFullPath($PSScriptRoot)
$escalationConfig=Get-Content -LiteralPath (Join-Path $escalationAi 'escalation-model.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$escalationModel=[IO.Path]::GetFullPath((Join-Path $escalationAi $escalationConfig.model))
$escalationRoot=$escalationAi+[IO.Path]::DirectorySeparatorChar
if(!$escalationModel.StartsWith($escalationRoot,[StringComparison]::OrdinalIgnoreCase)){throw 'The escalation model must stay inside ai.'}
if(!(Test-Path -LiteralPath $escalationModel)){Write-Output 'Gamgam 4B escalation model not found; using the 1.7B model only.';return}
if($escalationConfig.endpoint -ne 'http://127.0.0.1:8086/v1/chat/completions'){throw 'Invalid local escalation endpoint.'}
try{
    $escalationModels=Invoke-RestMethod 'http://127.0.0.1:8086/v1/models' -TimeoutSec 1
    if($escalationModels.data.id -contains $escalationConfig.alias){Write-Output 'Gamgam 4B escalation already running (8086).';return}
    throw 'Another service is using port 8086.'
}catch{if($_.Exception.Message -eq 'Another service is using port 8086.'){throw}}
# Same runtime as the recommendation model.
$recommendationProfile=Get-Content -LiteralPath (Join-Path $escalationAi 'models/mascot-recommendation-active.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$escalationBinary=[IO.Path]::GetFullPath((Join-Path $escalationAi $recommendationProfile.runtime))
if(!$escalationBinary.StartsWith($escalationRoot,[StringComparison]::OrdinalIgnoreCase) -or !(Test-Path -LiteralPath $escalationBinary)){throw 'Prepare the llama.cpp runtime first (fetch-models.ps1).'}
# Checked once per file version: hashing 2.5 GB on every start would delay the server.
$escalationRun=Join-Path $escalationAi 'runs/mascot-escalation';New-Item -ItemType Directory -Path $escalationRun -Force | Out-Null
$escalationStamp=Join-Path $escalationRun 'verified.txt'
$escalationFile=Get-Item -LiteralPath $escalationModel
$escalationKey="$($escalationFile.Length) $($escalationFile.LastWriteTimeUtc.Ticks) $($escalationConfig.sha256)"
if(!(Test-Path -LiteralPath $escalationStamp) -or (Get-Content -LiteralPath $escalationStamp -Raw).Trim() -ne $escalationKey){
    if($escalationFile.Length -ne [long]$escalationConfig.size -or (Get-FileHash -LiteralPath $escalationModel -Algorithm SHA256).Hash.ToLowerInvariant() -ne $escalationConfig.sha256){
        Write-Warning 'The 4B escalation model does not match escalation-model.json; using the 1.7B model only.';return
    }
    Set-Content -LiteralPath $escalationStamp -Value $escalationKey -Encoding ASCII
}
$escalationArguments=@('-m',('"'+$escalationModel+'"'),'--host','127.0.0.1','--port','8086','-t',$Threads,'-tb',$Threads,'-ngl','0','-np','1','--ctx-size','4096','--alias',$escalationConfig.alias,'--jinja','--reasoning','off','--no-webui','--log-disable')
$escalationProcess=Start-Process -FilePath $escalationBinary -ArgumentList $escalationArguments -WorkingDirectory (Split-Path $escalationBinary) -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $escalationRun 'service.log') -RedirectStandardError (Join-Path $escalationRun 'service-errors.log')
$escalationProcess.Id | Set-Content -LiteralPath (Join-Path $escalationRun 'service.pid')
for($escalationAttempt=0;$escalationAttempt -lt 90;$escalationAttempt++){
    if($escalationProcess.HasExited){Write-Warning 'Gamgam 4B escalation exited during startup; using the 1.7B model only.';return}
    try{if((Invoke-RestMethod 'http://127.0.0.1:8086/health' -TimeoutSec 1).status -eq 'ok'){Write-Output 'Gamgam 4B escalation ready (8086).';return}}catch{}
    Start-Sleep -Milliseconds 500
}
Write-Warning 'Gamgam 4B escalation did not become ready; using the 1.7B model only.'
