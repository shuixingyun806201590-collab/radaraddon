param([Parameter(Mandatory=$true)][string]$OutputFile)
$stream = [System.IO.StreamWriter]::new($OutputFile, $false, [System.Text.UTF8Encoding]::new($false))
$stream.AutoFlush = $true
try {
    $stream.WriteLine('utc,path,value')
    Get-Counter -Counter '\Processor Information(_Total)\% Processor Performance','\Processor Information(_Total)\% Processor Time','\Processor Information(_Total)\% Processor Utility' -SampleInterval 1 -Continuous -ErrorAction Stop | ForEach-Object {
        foreach ($sample in $_.CounterSamples) {
            $stamp = $sample.Timestamp.ToUniversalTime().ToString('o')
            $value = $sample.CookedValue.ToString('R', [System.Globalization.CultureInfo]::InvariantCulture)
            $stream.WriteLine($stamp + ',"' + $sample.Path + '",' + $value)
        }
    }
} finally { $stream.Dispose() }
