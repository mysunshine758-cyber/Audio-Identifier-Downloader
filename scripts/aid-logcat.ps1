param(
    [string]$Device = '',
    [string]$Package = 'com.aid.audioidentifier.v3.debug',
    [switch]$Clear,
    [switch]$Dump
)
$ErrorActionPreference = 'Stop'

$adb = 'C:\Users\Admin\AppData\Local\Android\Sdk\platform-tools\adb.exe'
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

if ($Clear) {
    & $adb -s $Device logcat -c
    exit $LASTEXITCODE
}

$appPid = (& $adb -s $Device shell pidof -s $Package 2>$null).Trim()
$args = @('-s', $Device, 'logcat', '-v', 'time')
if ($Dump) {
    $args += '-d'
}
if (-not [string]::IsNullOrWhiteSpace($appPid)) {
    $args += "--pid=$appPid"
} else {
    $args += @('AndroidRuntime:E', '*:W')
}

& $adb @args
exit $LASTEXITCODE
