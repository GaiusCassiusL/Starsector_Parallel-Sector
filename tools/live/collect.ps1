param(
    [Parameter(Mandatory=$true)][ValidatePattern('^[a-z0-9_-]+$',Options='None')][string]$Label
)
$ErrorActionPreference='Stop'
$root=(Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
$lab=Join-Path $root 'work\live'
$core=Join-Path $lab 'starsector-core'
$folder=Join-Path $root "work\evidence\$Label"
if (!(Test-Path -LiteralPath "$lab\isolated-ps-lab")) {throw 'Missing isolated lab'}
if (Test-Path -LiteralPath $folder) {throw 'Evidence already exists'}
$prefix=Join-Path $core $Label
$opts=Get-Content -LiteralPath "$prefix.txt"
if ($opts -cnotcontains "-Dps.direct=$Label") {throw 'Expected direct trial'}
$lines=Get-Content -LiteralPath "$prefix-stderr.txt"
$trial=@($lines -cmatch '^TRIAL ')
if (@($trial -cmatch ' end (CampaignState|CombatState) frames=\d+$').Count -ne 1 -or
    ($trial -match ' failed') -or ($lines -match '^Exception in thread "main"')) {throw 'Unsuccessful trial'}
$agent=@($lines -cmatch '^\[Parallel Sector\]')
if ($agent -match 'mismatches=[1-9]|Skipped |Skip unknown|disabled|Startup skipped|Falling back to standard limiter') {
    throw 'Agent error or incomplete coverage'
}
if (($opts -ccontains "-javaagent:$Label.jar=$Label.properties") -ne ($agent.Count -gt 0)) {throw 'Unexpected agent state'}
$cpu=$opts -ccontains '-javaagent:CpuProbe.jar'
if ($cpu -and (($lines -match '^CPU failed') -or !($lines -match '^CPU thread=main '))) {
    throw 'Missing CPU data'
}
$stacks=$opts -match '^-XX:StartFlightRecording='
$required=@("-frames.csv","-gc.log")
if ($stacks) {$required+=".jfr"}
foreach ($suffix in $required) {
    $path="$prefix$suffix"
    if (!(Test-Path -LiteralPath $path -PathType Leaf) -or (Get-Item -LiteralPath $path).Length -eq 0) {
        throw "Missing or incomplete $suffix"
    }
    $stream=[IO.File]::Open($path,'Open','Read','None')
    $stream.Dispose()
}
New-Item -ItemType Directory -Path $folder | Out-Null
Copy-Item -LiteralPath "$prefix-frames.csv" -Destination "$folder\frames.csv"
Copy-Item -LiteralPath "$prefix-gc.log" -Destination "$folder\gc.log"
$trial | Set-Content -Encoding utf8NoBOM -LiteralPath "$folder\trial.log"
$lines -cmatch '^PROBE ' | Set-Content -Encoding utf8NoBOM -LiteralPath "$folder\probes.log"
if ($agent) {$agent | Set-Content -Encoding utf8NoBOM -LiteralPath "$folder\agent.log"}
if ($cpu) {$lines -cmatch '^CPU ' | Set-Content -Encoding utf8NoBOM -LiteralPath "$folder\cpu.log"}
if ($stacks) {Copy-Item -LiteralPath "$prefix.jfr" -Destination "$folder\session.jfr"}
Write-Output $folder
