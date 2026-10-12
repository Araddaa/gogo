# Only read the bind setting as data. Never execute .env content as shell code.
function Resolve-GogoBindHost {
    param(
        [string]$BindHost,
        [string]$EnvironmentHost = $env:GOGO_BIND_HOST,
        [string]$EnvFile
    )
    if (![string]::IsNullOrWhiteSpace($BindHost)) { return $BindHost.Trim() }
    if (![string]::IsNullOrWhiteSpace($EnvironmentHost)) { return $EnvironmentHost.Trim() }

    $fileHost = ''
    if ($EnvFile -and (Test-Path -LiteralPath $EnvFile -PathType Leaf)) {
        $settingsPath = (Resolve-Path -LiteralPath $EnvFile -ErrorAction Stop).Path
        foreach ($rawLine in [System.IO.File]::ReadAllLines($settingsPath, [System.Text.Encoding]::UTF8)) {
            $line = $rawLine.Trim().TrimStart([char]0xFEFF)
            if (!$line -or $line.StartsWith('#')) { continue }
            $equals = $line.IndexOf('=')
            if ($equals -lt 1 -or $line.Substring(0, $equals).Trim() -cne 'GOGO_BIND_HOST') { continue }
            $value = $line.Substring($equals + 1).Trim()
            if ($value.Length -ge 2 -and (
                ($value.StartsWith('"') -and $value.EndsWith('"')) -or
                ($value.StartsWith("'") -and $value.EndsWith("'"))
            )) { $value = $value.Substring(1, $value.Length - 2) }
            $fileHost = $value
        }
    }
    if (![string]::IsNullOrWhiteSpace($fileHost)) { return $fileHost.Trim() }
    return '127.0.0.1'
}
