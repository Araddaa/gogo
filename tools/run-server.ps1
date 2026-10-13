# run.bat helper: runs the Jetty dev server and rebuilds + restarts it when Enter is pressed.
# jetty:run's own "Hit <enter> to redeploy" only reloads target/classes without compiling,
# so this script stops the whole Maven process and runs jetty:run again (compile included).
param(
    [Parameter(Mandatory = $true)][string]$Maven,
    [string]$BindHost,
    [int]$Port = 8080
)

# A DHCP address may change when the PC reconnects. Fail before launching Maven/SLM
# rather than reporting Jetty's misleading build failure for a missing local IP.
try {
    . (Join-Path $PSScriptRoot 'server-settings.ps1')
    $serverEnvironmentFile = if ($env:GOGO_ENV_FILE) { $env:GOGO_ENV_FILE } else { Join-Path $PSScriptRoot '../.env' }
    $BindHost = Resolve-GogoBindHost -BindHost $BindHost -EnvFile $serverEnvironmentFile
    if ($Port -lt 1 -or $Port -gt 65535) { throw 'Port must be between 1 and 65535.' }
    if ($BindHost -notmatch '^[a-zA-Z0-9.:-]+$') { throw 'BindHost must be an IP address or a local hostname.' }
    $literalBind = $null
    $bindAddresses = if ([System.Net.IPAddress]::TryParse($BindHost, [ref]$literalBind)) {
        @($literalBind)
    } else { [System.Net.Dns]::GetHostAddresses($BindHost) }
    $localAddresses = @([System.Net.NetworkInformation.NetworkInterface]::GetAllNetworkInterfaces() |
        Where-Object { $_.OperationalStatus -eq 'Up' } |
        ForEach-Object { $_.GetIPProperties().UnicastAddresses } |
        ForEach-Object { $_.Address.IPAddressToString })
    $validBind = @($bindAddresses | Where-Object {
        [System.Net.IPAddress]::IsLoopback($_) -or $_.Equals([System.Net.IPAddress]::Any) -or
        $_.Equals([System.Net.IPAddress]::IPv6Any) -or $localAddresses -contains $_.IPAddressToString
    })
    if ($validBind.Count -eq 0) {
        throw "Bind address $BindHost is not assigned to this PC. Active addresses: $($localAddresses -join ', '). Use 127.0.0.1 for local access, or set GOGO_BIND_HOST=0.0.0.0 in .env for LAN access."
    }
} catch {
    Write-Host "[ERROR] $($_.Exception.Message)" -ForegroundColor Red
    exit 1
}

try { [Console]::Title = "GOGO server - ${BindHost}:$Port" } catch { }
$browserHost = if ($BindHost -in @('0.0.0.0', '::')) { 'localhost' } elseif ($BindHost.Contains(':')) { "[$BindHost]" } else { $BindHost }
Write-Host "  Bind : $BindHost"
Write-Host "  URL  : http://${browserHost}:$Port/gogo/"
if ($BindHost -in @('0.0.0.0', '::')) { Write-Host "  LAN  : http://<this PC's LAN IP>:$Port/gogo/" }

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
    $mascotEnvironmentFile = $serverEnvironmentFile
    $mascotEnabled = $env:GOGO_MASCOT_SLM_ENABLED -eq 'true'
    if (!$env:GOGO_MASCOT_SLM_ENABLED -and (Test-Path -LiteralPath $mascotEnvironmentFile)) {
        $mascotEnabled = [bool](Select-String -LiteralPath $mascotEnvironmentFile -Pattern '^\s*GOGO_MASCOT_SLM_ENABLED\s*=\s*["'']?true["'']?\s*$' -Quiet)
    }
    # An endpoint off this PC (ai/start-colab-mascot.ps1) means Gamgam runs elsewhere: start nothing locally.
    $mascotEndpoint = $env:GOGO_MASCOT_SLM_ENDPOINT
    if (!$mascotEndpoint -and (Test-Path -LiteralPath $mascotEnvironmentFile)) {
        $mascotEndpoint = (Select-String -LiteralPath $mascotEnvironmentFile -Pattern '^\s*GOGO_MASCOT_SLM_ENDPOINT\s*=\s*["'']?([^"''\s]+)' | Select-Object -Last 1).Matches.Groups[1].Value
    }
    $mascotRemote = $mascotEndpoint -and $mascotEndpoint -notmatch '^https?://(127\.0\.0\.1|localhost)(:|/|$)'
    if ($mascotEnabled -and $mascotRemote) { Write-Host "Gamgam SLM: using $mascotEndpoint (no local model started)." }
    elseif ($mascotEnabled -and (Test-Path -LiteralPath $mascotLauncher)) {
        # A fresh clone has no models or Python environment: fetch them first (no-op once installed).
        $mascotFetch = Join-Path $PSScriptRoot '../ai/fetch-models.ps1'
        if (Test-Path -LiteralPath $mascotFetch) { & $mascotFetch }
        & $mascotLauncher -Background
    }
} catch { Write-Warning "Gamgam SLM could not start ($($_.Exception.Message)). The site will use basic mascot guidance. See ai/mascot/README.md." }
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
