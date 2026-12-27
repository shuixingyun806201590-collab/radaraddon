# Standalone optional SRG attachment for the 1.20.1 client. ClassPath is the
# Forge runtime compile classpath (including JOML and LWJGL), without the mod.
param(
    [Parameter(Mandatory=$true)][string]$OutDir,
    [Parameter(Mandatory=$true)][string]$ClassPath,
    [Parameter(Mandatory=$true)][string]$SuperResolution,
    [switch]$Package
)
$ErrorActionPreference="Stop"
if((Get-FileHash -LiteralPath $SuperResolution).Hash -ne "945FD373428D6B6EE264F2A9473DE6084E2B7978FDA0BB25F4115D7D15DABAAB"){
    throw "Untested Super Resolution binary. Review capture and frame lifecycle hooks first."
}
$classes=Join-Path $OutDir "continuity-classes-$([guid]::NewGuid())"
New-Item -ItemType Directory -Path $classes -Force | Out-Null
# Use the same Vulkan binding that Forge loads from the pinned SR binary.
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::OpenRead($SuperResolution)
$vk=Join-Path $classes "lwjgl-vulkan-3.3.4.jar"
try {
    [IO.Compression.ZipFileExtensions]::ExtractToFile($zip.GetEntry("META-INF/jarjar/lwjgl-vulkan-3.3.4.jar"),$vk)
} finally { $zip.Dispose() }
$cp=("$ClassPath;$SuperResolution;$vk").Replace('\','/')
if($cp.Contains('"') -or $cp.Contains([char]10) -or $cp.Contains([char]13)){throw 'Invalid classpath'}
$argsPath=Join-Path $classes "classpath.args"
[IO.File]::WriteAllText($argsPath,'-cp "'+$cp+'"')
javac "-J-Dfile.encoding=UTF-8" --release 17 -proc:none -encoding UTF-8 "@$argsPath" -d $classes "$PSScriptRoot/GeneratedDetail.java" "$PSScriptRoot/StableCamera.java" "$PSScriptRoot/NativeInputs.java" "$PSScriptRoot/NativeFrameMod.java" "$PSScriptRoot/RealFramePolicy.java" "$PSScriptRoot/RealPresentation.java" "$PSScriptRoot/ResourceHandoff.java" "$PSScriptRoot/FramePulse.java" "$PSScriptRoot/CaptureInput.java" "$PSScriptRoot/GenerationGuard.java" "$PSScriptRoot/NativeFrameWatch.java"
if ($LASTEXITCODE) {throw "Failed to compile continuity"}
if ($Package) {
    jar --create --file "$OutDir/haihou-frame-continuity-1.0.jar" -C $classes haihou/frame/continuity -C "$PSScriptRoot/resources" .
    if ($LASTEXITCODE) {throw "Failed to package continuity"}
}
