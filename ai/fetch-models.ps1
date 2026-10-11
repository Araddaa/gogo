# Prepares Gamgam on a PC that has only the repository: the Python environment and the model bundle described
# by ai/models-download.json (shared on Google Drive). run.bat calls this when GOGO_MASCOT_SLM_ENABLED=true.
# Nothing is downloaded when everything is already in place. Written for Windows PowerShell 5.1 (run.bat).
#
#   powershell -File ai/fetch-models.ps1                    # what run.bat does
#   powershell -File ai/fetch-models.ps1 -BundlePath x.zip  # install a zip you already have (no download)
param([string]$BundlePath = '')
$ErrorActionPreference = 'Stop'
$ai = [IO.Path]::GetFullPath($PSScriptRoot)
$sep = [IO.Path]::DirectorySeparatorChar
$manifest = Get-Content -LiteralPath (Join-Path $ai 'models-download.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$marker = Join-Path $ai 'models/.bundle-sha256'

function Test-Installed {
    foreach ($profilePath in @('models/mascot-active.json', 'models/mascot-recommendation-active.json')) {
        if (!(Test-Path -LiteralPath (Join-Path $ai $profilePath))) { return $false }
    }
    $recommend = Get-Content -LiteralPath (Join-Path $ai 'models/mascot-recommendation-active.json') -Raw -Encoding UTF8 | ConvertFrom-Json
    foreach ($path in @($recommend.model, $recommend.adapter, $recommend.runtime)) {
        if (!(Test-Path -LiteralPath (Join-Path $ai $path))) { return $false }
    }
    # Models trained on this PC have no marker and are kept as they are. A marker from an older bundle means
    # the shared bundle was updated, so it is installed again.
    if (!(Test-Path -LiteralPath $marker)) { return $true }
    return (Get-Content -LiteralPath $marker -Raw).Trim() -eq $manifest.sha256
}

function Get-PythonVersion([string]$exe, [string[]]$arguments) {
    # Native stderr plus $ErrorActionPreference=Stop throws in Windows PowerShell 5.1: probe without it.
    $previous = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    try { return (& $exe @arguments -c "import sys;print('%d.%d'%sys.version_info[:2])" 2>$null | Select-Object -First 1) }
    catch { return $null }
    finally { $ErrorActionPreference = $previous }
}

function Install-PythonEnvironment {
    $venvPython = Join-Path $ai '.venv/Scripts/python.exe'
    $lock = Join-Path $ai 'requirements-lock.txt'
    $lockHash = (Get-FileHash -LiteralPath $lock -Algorithm SHA256).Hash
    $installed = Join-Path $ai '.venv/.gogo-requirements-sha256'
    if (Test-Path -LiteralPath $venvPython) {
        # An environment this script did not create belongs to its owner: leave it alone.
        if (!(Test-Path -LiteralPath $installed)) { return }
        if ((Get-Content -LiteralPath $installed -Raw).Trim() -eq $lockHash) { return }
    } else {
        # requirements-lock.txt was made with 3.12; numpy 2.5 needs 3.12+ and torch 2.14 ships wheels up to 3.14.
        $supported = @('3.12', '3.13', '3.14')
        $launcher = $null
        if (Get-Command py.exe -ErrorAction SilentlyContinue) {
            foreach ($version in $supported) { if ((Get-PythonVersion 'py.exe' @("-$version")) -eq $version) { $launcher = @('py.exe', "-$version"); break } }
        }
        if (!$launcher -and (Get-Command python.exe -ErrorAction SilentlyContinue) -and $supported -contains (Get-PythonVersion 'python.exe' @())) { $launcher = @('python.exe') }
        if (!$launcher) { throw 'Python 3.12, 3.13 or 3.14 is required for Gamgam. Install it from python.org (with the py launcher), then run run.bat again.' }
        Write-Host '[Gamgam] Creating the Python environment (ai/.venv)...'
        $exe = $launcher[0]; $rest = @($launcher | Select-Object -Skip 1)
        & $exe @rest -m venv (Join-Path $ai '.venv')
        if ($LASTEXITCODE -ne 0) { throw 'Could not create ai/.venv.' }
        # Marks the environment as ours, so an interrupted install is resumed on the next run.
        Set-Content -LiteralPath $installed -Value 'pending' -NoNewline
    }
    Write-Host '[Gamgam] Installing Python packages (first time only, about 1 GB)...'
    & $venvPython -m pip install --disable-pip-version-check --extra-index-url https://download.pytorch.org/whl/cpu -r $lock
    if ($LASTEXITCODE -ne 0) { throw 'pip install failed. Check the network and run run.bat again.' }
    Set-Content -LiteralPath $installed -Value $lockHash -NoNewline
}

function Get-Bundle([string]$target) {
    if (!$manifest.driveFileId) { throw 'ai/models-download.json has no driveFileId yet. Ask the maintainer to share the model bundle.' }
    $base = "https://drive.usercontent.google.com/download?id=$($manifest.driveFileId)&export=download&confirm=t"
    $curl = Get-Command curl.exe -ErrorAction SilentlyContinue
    foreach ($attempt in 1..2) {
        $url = $base
        if ($attempt -eq 2) {
            # Drive answered with its large-file warning page: repeat with the token from that page.
            $page = Get-Content -LiteralPath $target -Raw -Encoding UTF8
            $uuid = [regex]::Match($page, 'name="uuid"\s+value="([^"]+)"').Groups[1].Value
            if (!$uuid) { throw 'Google Drive did not return the file. Is it shared as "anyone with the link"?' }
            $url = "$base&uuid=$uuid"
            Remove-Item -LiteralPath $target
        }
        Write-Host ("[Gamgam] Downloading {0} ({1:N2} GB)..." -f $manifest.bundle, ($manifest.size / 1GB))
        if ($curl) {
            & $curl.Source -L --fail --retry 3 --connect-timeout 20 -o $target $url
            if ($LASTEXITCODE -ne 0) { throw "Download failed (curl exit $LASTEXITCODE)." }
        } else {
            $ProgressPreference = 'SilentlyContinue'  # the progress bar makes Windows PowerShell downloads very slow
            Invoke-WebRequest -Uri $url -OutFile $target -UseBasicParsing
        }
        $head = New-Object byte[] 2
        $stream = [IO.File]::OpenRead($target); try { [void]$stream.Read($head, 0, 2) } finally { $stream.Dispose() }
        if ($head[0] -eq 0x50 -and $head[1] -eq 0x4B) { return }  # "PK": a zip, not an HTML page
    }
    throw 'Google Drive returned a web page instead of the model bundle.'
}

function Expand-Bundle([string]$zipPath) {
    Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::OpenRead($zipPath)
    try {
        foreach ($entry in $zip.Entries) {
            if (!$entry.Name) { continue }
            $destination = [IO.Path]::GetFullPath((Join-Path $ai $entry.FullName))
            # Never write outside ai/, whatever the archive says.
            if (!$destination.StartsWith($ai + $sep, [StringComparison]::OrdinalIgnoreCase)) { throw "Unsafe path in bundle: $($entry.FullName)" }
            New-Item -ItemType Directory -Path (Split-Path $destination) -Force | Out-Null
            [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $destination, $true)
        }
    } finally { $zip.Dispose() }
}

Install-PythonEnvironment
if (Test-Installed) { return }

$downloads = Join-Path $ai 'runs/download'
New-Item -ItemType Directory -Path $downloads -Force | Out-Null
$zipPath = if ($BundlePath) { [IO.Path]::GetFullPath($BundlePath) } else { Join-Path $downloads $manifest.bundle }
$reuse = (Test-Path -LiteralPath $zipPath) -and (Get-Item -LiteralPath $zipPath).Length -eq $manifest.size
if (!$BundlePath -and !$reuse) { Get-Bundle $zipPath }

Write-Host '[Gamgam] Verifying the bundle (SHA-256)...'
if ((Get-Item -LiteralPath $zipPath).Length -ne $manifest.size -or (Get-FileHash -LiteralPath $zipPath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $manifest.sha256) {
    if (!$BundlePath) { Remove-Item -LiteralPath $zipPath -ErrorAction SilentlyContinue }
    throw 'The model bundle does not match ai/models-download.json (incomplete download or a different file on Drive).'
}
Write-Host '[Gamgam] Installing the model files...'
Expand-Bundle $zipPath
Set-Content -LiteralPath $marker -Value $manifest.sha256 -NoNewline
if (!$BundlePath) { Remove-Item -LiteralPath $zipPath }
Write-Host "[Gamgam] Models ready: $($manifest.modelVersion)"
