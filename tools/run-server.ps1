# run.bat helper: runs the Jetty dev server and rebuilds + restarts it when Enter is pressed.
# jetty:run's own "Hit <enter> to redeploy" only reloads target/classes without compiling,
# so this script stops the whole Maven process and runs jetty:run again (compile included).
param(
    [Parameter(Mandatory = $true)][string]$Maven,
    [string]$BindHost = '127.0.0.1',
    [int]$Port = 8080
)

$mavenArgs = "-B -ntp -Dmaven.test.skip=true -Djetty.scan=-1 -Djetty.http.port=$Port `"-Djetty.http.host=$BindHost`" jetty:run"

function Start-Server {
    # cmd /c "<mvn.cmd>" ... : the child shares this console, so Maven and Jetty logs appear as before.
    $process = Start-Process -FilePath $env:ComSpec -ArgumentList "/d /c `"`"$Maven`" $mavenArgs`"" -NoNewWindow -PassThru
    $null = $process.Handle # keep the handle so ExitCode is available after the process ends
    $process
}

function Stop-Server($process) {
    if ($process -and -not $process.HasExited) {
        # mvn.cmd -> cmd -> java: end the whole tree so the port is released.
        & taskkill.exe /T /F /PID $process.Id *> $null
        $process.WaitForExit()
    }
}

# Returns $true when Enter was pressed, $false when the process ended by itself.
function Wait-EnterOrExit($process) {
    while (-not $process.HasExited) {
        try {
            if ([Console]::KeyAvailable -and [Console]::ReadKey($true).Key -eq 'Enter') { return $true }
        } catch {
            # No interactive console (input redirected): just wait for the server.
            $process.WaitForExit()
            break
        }
        Start-Sleep -Milliseconds 150
    }
    return $false
}

function Wait-Enter {
    while ($true) {
        try { if ([Console]::ReadKey($true).Key -eq 'Enter') { return } }
        catch { return }
    }
}

$server = $null
try {
    $mascotLauncher = Join-Path $PSScriptRoot '../ai/start-mascot.ps1'
    $mascotEnvironmentFile = if ($env:GOGO_ENV_FILE) { $env:GOGO_ENV_FILE } else { Join-Path $PSScriptRoot '../.env' }
    $mascotEnabled = $env:GOGO_MASCOT_SLM_ENABLED -eq 'true'
    if (!$env:GOGO_MASCOT_SLM_ENABLED -and (Test-Path -LiteralPath $mascotEnvironmentFile)) {
        $mascotEnabled = [bool](Select-String -LiteralPath $mascotEnvironmentFile -Pattern '^\s*GOGO_MASCOT_SLM_ENABLED\s*=\s*["'']?true["'']?\s*$' -Quiet)
    }
    if ($mascotEnabled -and (Test-Path -LiteralPath $mascotLauncher)) { & $mascotLauncher -Background }
} catch { Write-Warning 'Gamgam SLM could not start. The site will use basic mascot guidance. See ai/mascot/README.md.' }
try {
    while ($true) {
        Write-Host ''
        Write-Host '  [Enter] rebuild and restart    [Ctrl+C] stop' -ForegroundColor Cyan
        Write-Host ''
        $server = Start-Server
        if (Wait-EnterOrExit $server) {
            Write-Host ''
            Write-Host '>>> Enter pressed: stopping the server, then rebuilding and restarting...' -ForegroundColor Yellow
            Stop-Server $server
            continue
        }
        $code = $server.ExitCode
        if ($code -eq 0) { exit 0 }
        # Build/compile errors end Maven here. Keep the window so the error can be fixed and retried.
        Write-Host ''
        Write-Host "Server stopped with exit code $code. Fix the error above, then press Enter to rebuild (Ctrl+C to quit)." -ForegroundColor Red
        Wait-Enter
    }
} finally {
    Stop-Server $server
}
