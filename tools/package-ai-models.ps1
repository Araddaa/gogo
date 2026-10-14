# Builds the Gamgam model bundle teammates download on run.bat (see ai/models-download.json).
# Only what the active profiles need at runtime is packed: the GGUF model and LoRA, the llama.cpp runtime,
# the chat adapter with its training report, and the base model's config/tokenizer (not its 3.8 GB weights,
# which the llama.cpp chat path never loads). Training data, checkpoints and experiment outputs stay local.
#
#   pwsh -File tools/package-ai-models.ps1                 # build the zip and record its size/SHA-256
#   pwsh -File tools/package-ai-models.ps1 -DriveLink URL  # after uploading: record the shared Drive file only
#
# The optional 4B model (ai/escalation-model.json) is a single GGUF, uploaded as it is rather than zipped:
#   pwsh -File tools/package-ai-models.ps1 -Escalation                    # verify the file and show what to upload
#   pwsh -File tools/package-ai-models.ps1 -EscalationDriveLink URL       # after uploading: record its Drive file id
param([string]$DriveLink = '', [switch]$Escalation, [string]$EscalationDriveLink = '')
$ErrorActionPreference = 'Stop'
$ai = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../ai'))
$sep = [IO.Path]::DirectorySeparatorChar
$manifestPath = Join-Path $ai 'models-download.json'

function Get-DriveId([string]$link) {
    $match = [regex]::Match($link, '(?:/d/|[?&]id=)([A-Za-z0-9_-]{20,})')
    if (!$match.Success) { throw 'Could not find a Google Drive file id in the link.' }
    return $match.Groups[1].Value
}

if ($Escalation -or $EscalationDriveLink) {
    $escalationPath = Join-Path $ai 'escalation-model.json'
    $escalationConfig = Get-Content -LiteralPath $escalationPath -Raw -Encoding UTF8 | ConvertFrom-Json
    $model = [IO.Path]::GetFullPath((Join-Path $ai $escalationConfig.model))
    if (!(Test-Path -LiteralPath $model)) { throw "Missing: $($escalationConfig.model)" }
    Write-Host 'Checking the 4B model against escalation-model.json (SHA-256)...'
    if ((Get-Item -LiteralPath $model).Length -ne [long]$escalationConfig.size -or (Get-FileHash -LiteralPath $model -Algorithm SHA256).Hash.ToLowerInvariant() -ne $escalationConfig.sha256) {
        throw 'The local 4B model does not match escalation-model.json; do not upload it.'
    }
    if ($EscalationDriveLink) {
        $escalationConfig | Add-Member -NotePropertyName driveFileId -NotePropertyValue (Get-DriveId $EscalationDriveLink) -Force
        ($escalationConfig | ConvertTo-Json) + "`n" | Set-Content -LiteralPath $escalationPath -Encoding utf8NoBOM -NoNewline
        Write-Host "ai/escalation-model.json: driveFileId = $($escalationConfig.driveFileId)"
        return
    }
    Write-Host ''
    Write-Host "Upload : $model"
    Write-Host ("Size   : {0:N0} bytes ({1:N2} GB), SHA-256 OK" -f $escalationConfig.size, ($escalationConfig.size / 1GB))
    Write-Host 'Then   : share it as "anyone with the link", and run'
    Write-Host '         pwsh -File tools/package-ai-models.ps1 -EscalationDriveLink "<the share link>"'
    return
}

if ($DriveLink) {
    $match = [regex]::Match($DriveLink, '(?:/d/|[?&]id=)([A-Za-z0-9_-]{20,})')
    if (!$match.Success) { throw 'Could not find a Google Drive file id in the link.' }
    $current = Get-Content -LiteralPath $manifestPath -Raw -Encoding UTF8 | ConvertFrom-Json
    $current.driveFileId = $match.Groups[1].Value
    ($current | ConvertTo-Json) + "`n" | Set-Content -LiteralPath $manifestPath -Encoding utf8NoBOM -NoNewline
    Write-Host "ai/models-download.json: driveFileId = $($current.driveFileId)"
    return
}
$chat = Get-Content -LiteralPath (Join-Path $ai 'models/mascot-active.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$recommend = Get-Content -LiteralPath (Join-Path $ai 'models/mascot-recommendation-active.json') -Raw -Encoding UTF8 | ConvertFrom-Json

function Inside([string]$relative) {
    $full = [IO.Path]::GetFullPath((Join-Path $ai $relative))
    if (!$full.StartsWith($ai + $sep, [StringComparison]::OrdinalIgnoreCase)) { throw "Outside ai/: $relative" }
    if (!(Test-Path -LiteralPath $full)) { throw "Missing: $relative" }
    return $full
}

$files = [Collections.Generic.List[string]]::new()
$files.Add((Inside 'models/mascot-active.json'))
$files.Add((Inside 'models/mascot-recommendation-active.json'))
$files.Add((Inside $recommend.model))
$files.Add((Inside $recommend.adapter))
Get-ChildItem -LiteralPath (Split-Path (Inside $recommend.runtime)) -File | ForEach-Object { $files.Add($_.FullName) }
$adapter = Inside $chat.adapter
Get-ChildItem -LiteralPath $adapter -File | ForEach-Object { $files.Add($_.FullName) }
$files.Add((Inside ([IO.Path]::GetRelativePath($ai, (Join-Path (Split-Path $adapter) 'training-report.json')))))
Get-ChildItem -LiteralPath (Inside $chat.baseModel) -File |
    Where-Object { $_.Name -notlike '*.safetensors' -and $_.Name -ne 'model.safetensors.index.json' } |
    ForEach-Object { $files.Add($_.FullName) }

$bundle = "gogo-ai-models-$($chat.modelVersion).zip"
$dist = Join-Path $ai 'runs/ai-models-dist'
New-Item -ItemType Directory -Path $dist -Force | Out-Null
$zipPath = Join-Path $dist $bundle
if (Test-Path -LiteralPath $zipPath) { Remove-Item -LiteralPath $zipPath }
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::Open($zipPath, [IO.Compression.ZipArchiveMode]::Create)
try {
    foreach ($file in $files | Sort-Object -Unique) {
        $entry = [IO.Path]::GetRelativePath($ai, $file).Replace('\', '/')
        # Model weights do not compress; skipping deflate keeps packing and extraction fast.
        $level = if ($file -match '\.(gguf|safetensors)$') { [IO.Compression.CompressionLevel]::NoCompression } else { [IO.Compression.CompressionLevel]::Optimal }
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $file, $entry, $level) | Out-Null
        Write-Host "  + $entry"
    }
} finally { $zip.Dispose() }

$size = (Get-Item -LiteralPath $zipPath).Length
$sha = (Get-FileHash -LiteralPath $zipPath -Algorithm SHA256).Hash.ToLowerInvariant()
$driveId = ''
if (Test-Path -LiteralPath $manifestPath) {
    $previous = Get-Content -LiteralPath $manifestPath -Raw -Encoding UTF8 | ConvertFrom-Json
    # A new build replaces the file on Drive too: keep the old id only when the bundle is byte-identical.
    if ($previous.sha256 -eq $sha) { $driveId = $previous.driveFileId }
}
$manifest = [ordered]@{
    modelVersion = $chat.modelVersion
    recommendationModelVersion = $recommend.modelVersion
    bundle = $bundle
    size = $size
    sha256 = $sha
    driveFileId = $driveId
}
($manifest | ConvertTo-Json) + "`n" | Set-Content -LiteralPath $manifestPath -Encoding utf8NoBOM -NoNewline
Write-Host ''
Write-Host "Bundle : $zipPath"
Write-Host ("Size   : {0:N0} bytes ({1:N2} GB)" -f $size, ($size / 1GB))
Write-Host "SHA-256: $sha"
Write-Host "Updated: ai/models-download.json$(if (!$driveId) { ' (driveFileId empty: upload the zip to Drive, share as anyone with the link, then rerun with -DriveLink)' })"
