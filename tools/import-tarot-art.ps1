param(
    [Parameter(Mandatory = $true)][string]$CardId,
    [Parameter(Mandatory = $true)][string]$Source,
    [ValidateSet('classic', 'cute')][string]$Style = 'classic'
)

# Generated artwork is only resized and JPEG-encoded for delivery; no crop or repaint.
$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path $PSScriptRoot -Parent
$prompts = Get-Content -LiteralPath (Join-Path $repoRoot 'docs/tarot-art-prompts.json') -Raw -Encoding UTF8 | ConvertFrom-Json
if ($CardId -notin $prompts.cards.id) { throw "Unknown tarot card: $CardId" }
$sourceFile = Get-Item -LiteralPath $Source
$assetDir = Join-Path $repoRoot 'src/main/webapp/assets/images/tarot'
if ($Style -eq 'cute') { $assetDir = Join-Path $assetDir 'cute' }
New-Item -ItemType Directory -Path $assetDir -Force | Out-Null
$destination = Join-Path $assetDir ($CardId + '.jpg')

Add-Type -AssemblyName System.Drawing
$original = [System.Drawing.Image]::FromFile($sourceFile.FullName)
try {
    if ($original.Width -ge $original.Height) { throw "Expected portrait artwork: $CardId" }
    $width = 600
    $height = [int][Math]::Round($original.Height * $width / $original.Width)
    $bitmap = New-Object System.Drawing.Bitmap($width, $height)
    try {
        $graphics = [System.Drawing.Graphics]::FromImage($bitmap)
        try {
            $graphics.Clear([System.Drawing.Color]::FromArgb(243, 234, 210))
            $graphics.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
            $graphics.DrawImage($original, 0, 0, $width, $height)
        } finally { $graphics.Dispose() }
        $codec = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | Where-Object MimeType -eq 'image/jpeg'
        $parameters = New-Object System.Drawing.Imaging.EncoderParameters(1)
        try {
            $parameters.Param[0] = New-Object System.Drawing.Imaging.EncoderParameter([System.Drawing.Imaging.Encoder]::Quality, [long]90)
            $bitmap.Save($destination, $codec, $parameters)
        } finally { $parameters.Dispose() }
    } finally { $bitmap.Dispose() }
} finally { $original.Dispose() }

$metadata = [pscustomobject]@{
    id = $CardId
    file = $CardId + '.jpg'
    width = $width
    height = $height
    bytes = (Get-Item -LiteralPath $destination).Length
    sha256 = (Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash.ToLowerInvariant()
    originalFile = $sourceFile.Name
    originalSha256 = (Get-FileHash -LiteralPath $sourceFile.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
} | ConvertTo-Json -Compress
$metadataDir = Join-Path $repoRoot 'output/tarot-import'
if ($Style -eq 'cute') { $metadataDir = Join-Path $metadataDir 'cute' }
New-Item -ItemType Directory -Path $metadataDir -Force | Out-Null
[System.IO.File]::WriteAllText((Join-Path $metadataDir ($CardId + '.json')), $metadata, (New-Object System.Text.UTF8Encoding($false)))
$metadata
