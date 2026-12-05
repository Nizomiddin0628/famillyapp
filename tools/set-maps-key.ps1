# Puts the Google Maps key into android\birga\local.properties as MAPS_API_KEY=...
# The key is typed hidden and is never shown. local.properties stays out of git and out of the zip
# (apply-zip.ps1 does not touch it). After it, build the app again: the map shows a run's route.
#
# Usage, from the repo folder:
#   powershell -ExecutionPolicy Bypass -File tools\set-maps-key.ps1           (add or change the key)
#   powershell -ExecutionPolicy Bypass -File tools\set-maps-key.ps1 -Remove   (take it out)
param([switch]$Remove)
$ErrorActionPreference = "Stop"

$repo = Split-Path -Parent $PSScriptRoot
$file = Join-Path $repo "android\birga\local.properties"
$lines = @()
if (Test-Path -LiteralPath $file) {
    $lines = @(Get-Content -LiteralPath $file | Where-Object { $_ -notmatch '^\s*MAPS_API_KEY\s*=' })
}

if ($Remove) {
    Set-Content -LiteralPath $file -Value $lines -Encoding ASCII
    Write-Host "Done: the Maps key is taken out. Build the app again: the route is drawn without the map."
    exit 0
}

$secure = Read-Host "Maps API key (it is not shown while you paste it)" -AsSecureString
$pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try {
    $key = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
}
$key = $key.Trim()
if ($key -notmatch '^AIza[0-9A-Za-z_\-]{35}$') {
    Write-Host "STOP: that does not look like a Google Maps key (AIza and 35 more characters). Nothing changed."
    exit 1
}
$lines += "MAPS_API_KEY=$key"
Set-Content -LiteralPath $file -Value $lines -Encoding ASCII
$key = $null
Write-Host "Done: the Maps key is in android\birga\local.properties. Build the app again."
