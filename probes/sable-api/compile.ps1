param(
    [Parameter(Mandatory=$true)][string]$JdkHome,
    [Parameter(Mandatory=$true)][string]$GradleHome,
    [Parameter(Mandatory=$true)][string]$GradleCache,
    [Parameter(Mandatory=$true)][string]$SocketFallbackDirectory
)
$ErrorActionPreference = 'Stop'
if (Test-Path -LiteralPath $SocketFallbackDirectory) {
    throw 'Socket fallback directory must remain absent; do not create or delete it automatically.'
}
if (-not [IO.Path]::IsPathFullyQualified($SocketFallbackDirectory)) {
    throw 'Provide an absolute, task-owned absent directory.'
}
$oldJava = $env:JAVA_HOME
$oldCache = $env:GRADLE_USER_HOME
$oldOptions = $env:JAVA_TOOL_OPTIONS
try {
    $env:JAVA_HOME = $JdkHome
    $env:GRADLE_USER_HOME = $GradleCache
    # JDK PipeImpl falls back to loopback TCP when AF_UNIX listener bind fails.
    # Scoped to this process and its launcher/daemon children; no OS setting change.
    $env:JAVA_TOOL_OPTIONS = ($oldOptions + ' "-Djdk.net.unixdomain.tmpdir=' + $SocketFallbackDirectory + '"').Trim()
    & (Join-Path $GradleHome 'bin/gradle.bat') -p $PSScriptRoot compileJava --no-daemon
    if ($LASTEXITCODE -ne 0) { throw "Gradle compileJava failed: $LASTEXITCODE" }
} finally {
    $env:JAVA_HOME = $oldJava
    $env:GRADLE_USER_HOME = $oldCache
    $env:JAVA_TOOL_OPTIONS = $oldOptions
}
