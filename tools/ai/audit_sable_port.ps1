param([string]$OutputDirectory = 'docs/migration/1.21.1-sable/evidence')
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$out = Join-Path $root $OutputDirectory
New-Item -ItemType Directory -Force -Path $out | Out-Null
$rows = foreach ($f in Get-ChildItem (Join-Path $root 'src/main/java') -Recurse -Filter '*.java') {
    $text = [IO.File]::ReadAllText($f.FullName)
    $path = $f.FullName.Substring($root.Length + 1).Replace('\', '/')
    $parts = $path.Split('/')
    [pscustomobject]@{
        path = $path
        module = $(if ($parts.Length -eq 7) { '(root)' } else { $parts[6] })
        lines = ($text -split "`n").Count
        bytes = $f.Length
        vsImport = ($text -match '(?m)^import .*valkyrienskies')
        vsAny = ($text -match 'valkyrienskies|VsPhysics|VS2|ShipForcesInducer|PhysShip|shipToWorld|worldToShip')
        forge = ($text -match 'net\.minecraftforge')
        create = ($text -match 'com\.simibubi\.create')
        taov = ($text -match '(?i)taov|controlcraft')
        network = ($text -match 'SimpleChannel|NetworkRegistry|FriendlyByteBuf')
        save = ($text -match 'SavedData|CompoundTag|\.getOrCreateTag\(')
    }
}
$rows | Sort-Object path | Export-Csv (Join-Path $out 'source-inventory.csv') -NoTypeInformation -Encoding utf8
$modules = $rows | Group-Object module | ForEach-Object {
    [pscustomobject]@{module=$_.Name;files=$_.Count;lines=($_.Group | Measure-Object lines -Sum).Sum;vsCandidates=@($_.Group | Where-Object vsAny).Count}
}
$modules | Sort-Object module | Export-Csv (Join-Path $out 'modules.csv') -NoTypeInformation -Encoding utf8
$summary = [ordered]@{method='UTF-8 Java files under src/main/java; split LF length includes trailing empty segment. Regex counts are candidate files, not semantic coverage.';files=$rows.Count;lines=($rows|Measure-Object lines -Sum).Sum;bytes=($rows|Measure-Object bytes -Sum).Sum}
foreach ($key in 'vsImport','vsAny','forge','create','taov','network','save') { $summary[$key] = @($rows | Where-Object { $_.$key }).Count }
$summary | ConvertTo-Json | Set-Content (Join-Path $out 'summary.json') -Encoding utf8
$summary | ConvertTo-Json
