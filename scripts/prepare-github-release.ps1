param(
    [Parameter(Mandatory=$true)][string]$Version,
    [string]$ApkPath = "app/build/outputs/apk/release/app-arm64-v8a-release.apk",
    [switch]$Publish
)

$ErrorActionPreference = 'Stop'
if (-not (Test-Path $ApkPath)) { throw "APK not found: $ApkPath" }
$apkEntries = @(tar.exe -tf $ApkPath)
if ($LASTEXITCODE -ne 0) { throw "Unable to inspect APK ZIP: $ApkPath" }
$requiredEntries = @('AndroidManifest.xml','classes.dex','lib/arm64-v8a/libflutter.so','lib/arm64-v8a/libapp.so','lib/arm64-v8a/libsongrecfp.so','lib/arm64-v8a/libspotiflac_mobile.so','assets/flutter_assets/AssetManifest.bin')
$missingEntries = @($requiredEntries | Where-Object { $_ -notin $apkEntries })
if ($missingEntries.Count -gt 0) { throw "APK completeness check failed. Missing: $($missingEntries -join ', ')" }
if (@($apkEntries | Where-Object { $_ -match '^classes(\d*)?\.dex$' }).Count -lt 1) { throw 'APK completeness check failed: no DEX files found.' }
Write-Output "APK completeness verified: $($apkEntries.Count) ZIP entries; required ARM64/native/Flutter files present."

$asset = Join-Path (Split-Path $ApkPath) 'AID-Android-arm64.apk'
Copy-Item -LiteralPath $ApkPath -Destination $asset -Force
$hash = (Get-FileHash -LiteralPath $asset -Algorithm SHA256).Hash.ToLower()
Write-Output "SHA256 $hash  $asset"

if (-not (Get-Command git -ErrorAction SilentlyContinue)) { throw 'git is required' }
git add README.md CHANGELOG.md SECURITY.md CONTRIBUTING.md BUILDING.md LICENSE.md assets scripts docs
git commit -m "Prepare AID $Version release"
git tag -a $Version -m "AID $Version"
git push origin HEAD
git push origin $Version

if ($Publish) {
    if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw 'gh is required for publication' }
    gh release create $Version $asset --title "AID $Version" --notes "Verified ARM64 APK. SHA-256: $hash"
} else {
    Write-Output 'Release not published. Re-run with -Publish after explicit approval.'
}
