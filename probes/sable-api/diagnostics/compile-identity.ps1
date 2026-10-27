param(
    [Parameter(Mandatory=$true)][string]$JdkHome,
    [Parameter(Mandatory=$true)][string]$ArtifactDirectory,
    [Parameter(Mandatory=$true)][string]$OutputDirectory
)
$ErrorActionPreference = 'Stop'
$expected = @{
    'sable-common-1.21.1-2.0.6.jar' = '1f186af8267c162ea5a707a7e50fb6d08f7704cbab5f88c0edcbd20a1d0be568'
    'sable-companion-common-1.21.1-1.6.0.jar' = '873633e35046e3761b277ff8a1ecad0d55d9a3014fa81a0b084c9aecba1f3bed'
}
$classpath = foreach ($entry in $expected.GetEnumerator()) {
    $path = Join-Path $ArtifactDirectory $entry.Key
    if ((Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant() -ne $entry.Value) {
        throw "Unexpected artifact: $($entry.Key)"
    }
    (Resolve-Path -LiteralPath $path).Path
}
New-Item -ItemType Directory -Force -Path $OutputDirectory | Out-Null
& (Join-Path $JdkHome 'bin/javac.exe') -cp ($classpath -join ';') -d $OutputDirectory (Join-Path $PSScriptRoot 'IdentityApiProbe.java')
if ($LASTEXITCODE -ne 0) { throw 'Restricted identity API compilation failed' }
& (Join-Path $JdkHome 'bin/javap.exe') -classpath $OutputDirectory -c IdentityApiProbe
if ($LASTEXITCODE -ne 0) { throw 'Compiled class inspection failed' }
Write-Output 'PASS: restricted identity signatures only; no NeoForge build or runtime verification.'
