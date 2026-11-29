[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [ValidatePattern('^\d+\.\d+\.\d+([-.][0-9A-Za-z.]+)?$')]
    [string]$Version,
    [string]$Message = "Release v$Version",
    [string]$ApkPath,
    [switch]$Publish
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot
$tag = "v$Version"
$remote = 'origin'

if (-not (git remote get-url $remote)) { throw "Missing Git remote '$remote'." }
if (git status --porcelain) {
    git add -A
    git diff --cached --check
    git commit -m $Message
}

git push $remote HEAD
if (-not (git rev-parse -q --verify "refs/tags/$tag")) { git tag -a $tag -m $Message }
git push $remote $tag

if (-not $Publish) {
    Write-Host "Source and tag pushed. No release was published; rerun with -Publish and a verified APK to publish."
    exit 0
}

if (-not $ApkPath -or -not (Test-Path -LiteralPath $ApkPath -PathType Leaf)) { throw 'Publishing requires -ApkPath pointing to a verified APK.' }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw 'GitHub CLI (gh) is required to publish a release.' }
gh auth status | Out-Host

$assetDirectory = Join-Path $env:TEMP "AID-release-$Version"
New-Item -ItemType Directory -Path $assetDirectory -Force | Out-Null
$asset = Join-Path $assetDirectory 'AID-Android-arm64.apk'
Copy-Item -LiteralPath $ApkPath -Destination $asset -Force
$hash = (Get-FileHash -LiteralPath $asset -Algorithm SHA256).Hash.ToLowerInvariant()
$checksum = Join-Path $assetDirectory 'AID-Android-arm64.apk.sha256'
"$hash  AID-Android-arm64.apk" | Set-Content -LiteralPath $checksum -NoNewline

gh release create $tag "$asset#AID-Android-arm64.apk" "$checksum#AID-Android-arm64.apk.sha256" --title "AID $tag" --generate-notes
Write-Host "Published $tag with AID-Android-arm64.apk and SHA-256 checksum."
