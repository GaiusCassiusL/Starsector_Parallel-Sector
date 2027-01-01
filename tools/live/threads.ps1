# Optional CPU diagnostic for an isolated validation JVM only.
param(
    [Parameter(Mandatory)][string]$Game,
    [Parameter(Mandatory)][int]$ProcessId,
    [Parameter(Mandatory)][ValidatePattern('^[a-z0-9_-]+$')][string]$Label,
    [ValidateRange(1,240)][int]$Seconds=50
)
$ErrorActionPreference='Stop'
$lab=Join-Path $PSScriptRoot '..\..\work\live'
$core=Join-Path $lab 'starsector-core'
$bin=Join-Path $Game 'jdk-28+29\bin'
$java=Join-Path $bin 'javaw.exe'
$info=Get-CimInstance Win32_Process -Filter "ProcessId=$ProcessId"
$argPattern='(?:^|\s)"?@'+[regex]::Escape($Label)+'\.txt"?(?:\s|$)'
if ($info.ExecutablePath -ne $java -or $info.CommandLine -notmatch $argPattern -or
    !(Test-Path -LiteralPath "$lab\isolated-ps-lab") -or
    !(Select-String -LiteralPath "$core\$Label.txt" -Pattern "^-Dps\.direct=$Label$" -Quiet) -or
    !(Select-String -LiteralPath "$core\$Label-stderr.txt" -Pattern '^TRIAL .+ starting (Campaign|Combat)State' -Quiet)) {
    throw 'Expected an active isolated benchmark JVM'
}
$process=Get-Process -Id $ProcessId
$names=@{}
& "$bin\jcmd.exe" $ProcessId Thread.print | ForEach-Object {
    if ($_ -match '^"(main|PS-[^"]+)".*?nid=(\d+) ') {
        $names[[int]$Matches[2]]=$Matches[1]
    }
}
if ($LASTEXITCODE -or $names.Count -lt 2 -or $names.Values -notcontains 'main') {
    throw 'Could not map the main and worker threads'
}
function Read-BenchmarkCpu {
    $process.Refresh()
    $sample=@{time=[datetime]::UtcNow.Ticks; JVM=$process.TotalProcessorTime.TotalMilliseconds}
    foreach($thread in $process.Threads) {
        if($names.ContainsKey($thread.Id)) {
            $sample[$names[$thread.Id]]=$thread.TotalProcessorTime.TotalMilliseconds
        }
    }
    return $sample
}
$first=Read-BenchmarkCpu
Start-Sleep -Seconds $Seconds
$last=Read-BenchmarkCpu
$elapsed=($last.time-$first.time)/10000.0
foreach ($name in @('JVM')+@($names.Values|Sort-Object)) {
    if (!$first.ContainsKey($name) -or !$last.ContainsKey($name)) {throw "Lost thread $name"}
    $cpu=$last[$name]-$first[$name]
    [pscustomobject]@{trial=$Label;thread=$name;wall_ms=[math]::Round($elapsed,3)
        cpu_ms=$cpu;logical_cpus=[math]::Round($cpu/$elapsed,5)}
}
