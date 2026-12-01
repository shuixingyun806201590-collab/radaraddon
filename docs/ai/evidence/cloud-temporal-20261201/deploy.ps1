$ErrorActionPreference = 'Stop'
$evidence = 'D:/CodexBuilds/radar-bench-1129/cloud-temporal-1201'
$pack = 'C:/Users/3k9s/Desktop/mcmc/.minecraft/versions/大冒险海权论V2.3 海猴V1.0'
$candidate = Get-Content -LiteralPath (Join-Path $evidence 'candidate.json') -Raw | ConvertFrom-Json
$source = $candidate.frozen
$target = Join-Path $pack 'mods/early-warning-0.1.6.9.jar'
$oldHash = '48AF90EFBB6C4B3CB1D1AA8979B3975D66AF5846EA7F42A7E5F10B525478443F'
$newHash = $candidate.sha256.ToUpperInvariant()
function Hash($path) { (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash }
function Assert-GameClosed {
    $live=Get-CimInstance Win32_Process -Filter "Name='javaw.exe' OR Name='java.exe'" | Where-Object {$_.CommandLine -match 'BootstrapLauncher|cpw.mods.modlauncher.Launcher'}
    if ($live) { throw 'Minecraft is running; no files replaced.' }
}
$acceptance=Get-Content -LiteralPath (Join-Path $evidence 'acceptance.json') -Raw | ConvertFrom-Json
if (!$acceptance.passed -or $acceptance.candidate.sha256.ToUpperInvariant() -ne $newHash) { throw 'Completed acceptance for this candidate is required.' }
$visual=Get-Content -LiteralPath (Join-Path $evidence 'visual-acceptance.json') -Raw | ConvertFrom-Json
if (!$visual.passed -or $visual.sha256.ToUpperInvariant() -ne $newHash) { throw 'Visual acceptance required for this candidate.' }
Assert-GameClosed
if ((Hash $target) -ne $oldHash -or (Hash $source) -ne $newHash) { throw 'Expected production or frozen candidate changed.' }
$stamp=Get-Date -Format 'yyyyMMdd-HHmmss'
$backup=Join-Path 'D:/5/build/deployment-backups/haihou' ($stamp+'-cloud-temporal')
New-Item -ItemType Directory -Path $backup | Out-Null
$backupJar=Join-Path $backup 'early-warning-0.1.6.9.jar'
Copy-Item -LiteralPath $target -Destination $backupJar
if ((Hash $backupJar) -ne $oldHash) { throw 'Backup hash mismatch.' }
$configs=@{}
foreach($relative in @('options.txt','config/radaraddon-vsahead.toml','config/DistantHorizons.toml','config/radaraddon-dhground.toml')) {
    $path=Join-Path $pack $relative
    $configs[$relative]=Hash $path
    Copy-Item -LiteralPath $path -Destination (Join-Path $backup $relative.Replace('/','-'))
}
$stage=Join-Path $pack ('mods/early-warning-0.1.6.9.jar.'+$stamp+'.staged')
$atomicBackup=Join-Path $pack ('mods/early-warning-0.1.6.9.jar.'+$stamp+'.replaced')
Copy-Item -LiteralPath $source -Destination $stage
if ((Hash $stage) -ne $newHash) { throw 'Staged hash mismatch.' }
Assert-GameClosed
if ((Hash $target) -ne $oldHash) { throw 'Production changed before replacement.' }
[IO.File]::Replace($stage,$target,$atomicBackup)
if ((Hash $target) -ne $newHash -or (Hash $atomicBackup) -ne $oldHash) { throw 'Atomic replacement verification failed; preserve backups.' }
Remove-Item -LiteralPath $atomicBackup
foreach($relative in $configs.Keys) {
    if ((Hash (Join-Path $pack $relative)) -ne $configs[$relative]) { throw "Configuration changed: $relative" }
}
$receipt=[ordered]@{
    time=(Get-Date -Format o)
    authorization='User authorized interleaved cloud rendering and modest visual tradeoffs; consolidate testing, replace only if effective, retain their 13/68 setting.'
    target=$target; source=$source; sourceCommit=$candidate.sourceCommit; oldSha256=$oldHash; installedSha256=$newHash
    backup=$backupJar; bytes=(Get-Item -LiteralPath $target).Length; unchangedConfigHashes=$configs
    gameWasClosed=$true; gameStarted=$false; dedicatedServerDeployed=$false; acceptancePassed=$true
}
$receipt | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $backup 'deployment.json') -Encoding utf8
$receipt | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $evidence 'deployment.json') -Encoding utf8
$receipt | ConvertTo-Json -Depth 5
