# Keeps the Colab runtime assigned while run.bat runs; run-server.ps1 starts this as a background job.
# Colab can take the GPU back at any time, and the site then answers only with basic guidance. Every minute this
# checks the endpoint in .env; after two failed checks in a row it runs start-colab-mascot.ps1 -WriteEnv, which
# reuses or creates the session and writes the new tunnel address and key to .env (Java reads .env on every request,
# so the site picks it up without a restart).
param(
    [Parameter(Mandatory = $true)][string]$Launcher,
    [Parameter(Mandatory = $true)][string]$EnvFile,
    [Parameter(Mandatory = $true)][int]$ParentId,
    [int]$IntervalSeconds = 60
)

function Test-Parent { [bool](Get-Process -Id $ParentId -ErrorAction SilentlyContinue) }

function Test-Gamgam {
    $line = Select-String -LiteralPath $EnvFile -Pattern '^\s*GOGO_MASCOT_SLM_ENDPOINT\s*=\s*["'']?([^"''\s]+)' | Select-Object -Last 1
    if (-not $line) { return $false }
    $health = $line.Matches[0].Groups[1].Value -replace '/v1/mascot/chat$', '/health'
    try { $null = Invoke-WebRequest -UseBasicParsing -TimeoutSec 20 -Uri $health; return $true } catch { return $false }
}

# start-colab-mascot.ps1 -Hold runs a tiny cell on the runtime every 5 minutes: without code running, Colab took back
# each runtime about 20 minutes after setup (three times on 2026-10-13) even though the CLI's keep-alive pinged every
# minute. It is restarted if it ends and stopped when this watchdog ends.
$holder = $null
function Start-Holder {
    if ($script:holder -and -not $script:holder.HasExited) { return }
    $script:holder = Start-Process powershell.exe -WindowStyle Hidden -PassThru `
        -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', "`"$Launcher`"", '-Hold'
}

$failures = 0
$attempt = 0
try {
    while (Test-Parent) {
        Start-Holder
        Start-Sleep -Seconds $IntervalSeconds
        if (-not (Test-Parent)) { break }
        if (Test-Gamgam) { $failures = 0; $attempt = 0; continue }
        if (++$failures -lt 2) { continue }
        $attempt++
        "Gamgam: the Colab runtime stopped answering. Assigning it again (attempt $attempt)..."
        try {
            & $Launcher -WriteEnv 2>&1 | ForEach-Object { "$_" } | Where-Object { $_ -match 'GAMGAM_ENDPOINT=|health:' } | ForEach-Object { "Gamgam: $_" }
            $failures = 0
            $attempt = 0
            'Gamgam: the Colab runtime is back.'
        } catch {
            # "Service Unavailable" when Colab has no T4 free: wait longer after each failed attempt (at most 5 minutes).
            "Gamgam: could not assign the Colab runtime ($($_.Exception.Message)). Trying again soon."
            Start-Sleep -Seconds ([Math]::Min(300, 60 * $attempt))
        }
        # run.bat ended while the runtime was being assigned: release it, as run.bat's own exit would have.
        if (-not (Test-Parent)) { & $Launcher -Stop -RestoreEnv *> $null }
    }
} finally {
    if ($holder -and -not $holder.HasExited) { & taskkill.exe /T /F /PID $holder.Id *> $null }
}
