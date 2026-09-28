# Download the publicly offered JSON export, then prepare a versioned, validated bundle.
# This does not write to MySQL. ImportNationalPlaces is a separate explicit step.
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location $projectRoot
try {
    New-Item -ItemType Directory -Path tmp -Force | Out-Null
    $header = Invoke-RestMethod -Uri 'https://www.data.go.kr/download/columList.json?pk=15021141&ext=JSON' -TimeoutSec 45
    $records = [Collections.Generic.List[object]]::new()
    for ($pageNumber = 1; $pageNumber -le [Math]::Ceiling($header.totalCount / 10000); $pageNumber++) {
        $query = @('publicDataPk=15021141', ('totalCount=' + $header.totalCount), ('svcTableNm=' + $header.tableVO.svcTableNm), 'perPage=10000', ('page=' + $pageNumber))
        $query += @($header.tableVO.colNmList | ForEach-Object { 'colNmList=' + [Uri]::EscapeDataString($_) })
        $pageRows = Invoke-RestMethod -Uri ('https://www.data.go.kr/download/standard.json?' + ($query -join '&')) -TimeoutSec 45
        foreach ($row in $pageRows) { $records.Add($row) }
    }
    ConvertTo-Json -InputObject $records.ToArray() -Depth 5 | Set-Content tmp/national-tourism-full.json -Encoding utf8
    Invoke-WebRequest -Uri 'https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/ne_50m_admin_0_countries.geojson' -OutFile tmp/countries.geojson -TimeoutSec 45
    node tools/prepare-national-data.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Dataset validation failed.' }
} finally { Pop-Location }