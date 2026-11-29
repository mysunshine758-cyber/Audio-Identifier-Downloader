param(
    [string]$Device = '',
    [switch]$Launch
)
$ErrorActionPreference = 'Stop'

& (Join-Path $PSScriptRoot 'aid-build.ps1') -Tasks @('assembleDebug')
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$installArgs = @{}
if (-not [string]::IsNullOrWhiteSpace($Device)) {
    $installArgs['Device'] = $Device
}
if ($Launch) {
    $installArgs['Launch'] = $true
}

& (Join-Path $PSScriptRoot 'aid-install.ps1') @installArgs
exit $LASTEXITCODE
