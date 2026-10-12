param([int]$Threads=8)
$ErrorActionPreference='Stop'
$recommendationAi=[IO.Path]::GetFullPath($PSScriptRoot)
$recommendationProfilePath=Join-Path $recommendationAi 'models/mascot-recommendation-active.json'
if(!(Test-Path -LiteralPath $recommendationProfilePath)){return}
$recommendationProfile=Get-Content -LiteralPath $recommendationProfilePath -Raw -Encoding UTF8 | ConvertFrom-Json
$recommendationBinary=[IO.Path]::GetFullPath((Join-Path $recommendationAi $recommendationProfile.runtime))
$recommendationModel=[IO.Path]::GetFullPath((Join-Path $recommendationAi $recommendationProfile.model))
$recommendationAdapter=[IO.Path]::GetFullPath((Join-Path $recommendationAi $recommendationProfile.adapter))
$recommendationRoot=$recommendationAi+[IO.Path]::DirectorySeparatorChar
if(!$recommendationBinary.StartsWith($recommendationRoot,[StringComparison]::OrdinalIgnoreCase) -or !$recommendationModel.StartsWith($recommendationRoot,[StringComparison]::OrdinalIgnoreCase) -or !$recommendationAdapter.StartsWith($recommendationRoot,[StringComparison]::OrdinalIgnoreCase)){throw 'Recommendation files must stay inside ai.'}
if($recommendationProfile.endpoint -ne 'http://127.0.0.1:8084/v1/chat/completions'){throw 'Invalid local recommendation endpoint.'}
try {
    $recommendationHealth=Invoke-RestMethod 'http://127.0.0.1:8084/health' -TimeoutSec 1
    $recommendationModels=Invoke-RestMethod 'http://127.0.0.1:8084/v1/models' -TimeoutSec 1
    if($recommendationHealth.status -eq 'ok' -and $recommendationModels.data.id -contains 'gamgam-recommendation'){Write-Output 'Gamgam recommendation SLM already running (8084).';return}
    throw 'Another service is using port 8084.'
}catch{if($_.Exception.Message -eq 'Another service is using port 8084.'){throw}}
if(!(Test-Path -LiteralPath $recommendationBinary) -or !(Test-Path -LiteralPath $recommendationModel) -or !(Test-Path -LiteralPath $recommendationAdapter)){throw 'Prepare the official recommendation runtime and GGUF model. See ai/mascot/README.md.'}
$recommendationProbe=New-Object Net.Sockets.TcpClient
try{if($recommendationProbe.ConnectAsync('127.0.0.1',8084).Wait(500) -and $recommendationProbe.Connected){throw 'Another service is using port 8084.'}}
catch{if($_.Exception.Message -eq 'Another service is using port 8084.'){throw}}finally{$recommendationProbe.Dispose()}
$recommendationRun=Join-Path $recommendationAi 'runs/mascot-recommendation';New-Item -ItemType Directory -Path $recommendationRun -Force | Out-Null
# A chat-only adapter is loaded second (id 1); every request names the adapter it uses, so the other stays off.
$recommendationLoras=@('--lora',('"'+$recommendationAdapter+'"'))
if($recommendationProfile.chatAdapter){
    $recommendationChatAdapter=[IO.Path]::GetFullPath((Join-Path $recommendationAi $recommendationProfile.chatAdapter))
    if(!$recommendationChatAdapter.StartsWith($recommendationRoot,[StringComparison]::OrdinalIgnoreCase) -or !(Test-Path -LiteralPath $recommendationChatAdapter)){throw 'The chat adapter must exist inside ai.'}
    $recommendationLoras+=@('--lora',('"'+$recommendationChatAdapter+'"'))
}
$recommendationArguments=@('-m',('"'+$recommendationModel+'"'))+$recommendationLoras+@('--host','127.0.0.1','--port','8084','-t',$Threads,'-tb',$Threads,'-ngl','0','-np','1','--ctx-size','4096','--alias','gamgam-recommendation','--jinja','--reasoning','off','--no-webui','--log-disable')
$recommendationProcess=Start-Process -FilePath $recommendationBinary -ArgumentList $recommendationArguments -WorkingDirectory (Split-Path $recommendationBinary) -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $recommendationRun 'service.log') -RedirectStandardError (Join-Path $recommendationRun 'service-errors.log')
$recommendationProcess.Id | Set-Content -LiteralPath (Join-Path $recommendationRun 'service.pid')
for($recommendationAttempt=0;$recommendationAttempt -lt 60;$recommendationAttempt++){
    if($recommendationProcess.HasExited){throw 'Recommendation SLM exited during startup.'}
    try{if((Invoke-RestMethod 'http://127.0.0.1:8084/health' -TimeoutSec 1).status -eq 'ok'){Write-Output 'Gamgam recommendation SLM ready (8084).';return}}catch{}
    Start-Sleep -Milliseconds 500
}
throw 'Recommendation SLM startup timed out.'
