param(
    [string]$Device = '',
    [string]$ApkPath = (Join-Path $PSScriptRoot '..\app\build\outputs\apk\debug\app-debug.apk'),
    [switch]$Launch
)
$ErrorActionPreference = 'Stop'

$sdk = 'C:\Users\Admin\AppData\Local\Android\Sdk'
$adb = Join-Path $sdk 'platform-tools\adb.exe'
$aapt2 = Join-Path $sdk 'build-tools\36.0.0\aapt2.exe'
$expectedPackage = 'com.aid.audioidentifier.v3.debug'

$resolvedApk = (Resolve-Path $ApkPath).Path
$badging = & $aapt2 dump badging $resolvedApk
$pkgLine = ($badging | Select-String -Pattern "package: name='([^']+)'" | Select-Object -First 1)
if (-not $pkgLine -or $pkgLine.Matches[0].Groups[1].Value -ne $expectedPackage) {
    throw "Refusing install: APK package ID is not '$expectedPackage'."
}

$devices = & $adb devices | Select-String '^(\S+)\s+device$' | ForEach-Object { $_.Matches[0].Groups[1].Value }
if (-not $devices) {
    throw 'No online Android device detected by adb.'
}
if ([string]::IsNullOrWhiteSpace($Device)) {
    if ($devices.Count -gt 1) {
        throw "Multiple Android devices connected ($($devices -join ', ')). Re-run with -Device <serial>."
    }
    $Device = $devices[0]
} elseif ($devices -notcontains $Device) {
    throw "Requested device '$Device' not found among online devices: $($devices -join ', ')"
}

Write-Host "Installing $resolvedApk to $Device via streamed ADB install..."
& $adb -s $Device install -r $resolvedApk
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

if ($Launch) {
    Write-Host "Launching $expectedPackage on $Device..."
    & $adb -s $Device shell monkey -p $expectedPackage -c android.intent.category.LAUNCHER 1
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}
