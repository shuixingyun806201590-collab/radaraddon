param([Parameter(Mandatory=$true)][string]$OutDir)
$ErrorActionPreference = "Stop"
$classes = Join-Path $OutDir "classes"
New-Item -ItemType Directory -Path $classes -Force | Out-Null
javac --release 17 -encoding UTF-8 -proc:none -d $classes "$PSScriptRoot/PresentedFrames.java"
if ($LASTEXITCODE) { throw "Failed to compile FPS counter" }
jar --create --file "$OutDir/haihou-frame-present-1.0.jar" -C $classes haihou/frame/present -C "$PSScriptRoot/resources" .
if ($LASTEXITCODE) { throw "Failed to package FPS counter" }
