param(
    [Parameter(Mandatory=$true)][string]$Game,
    [Parameter(Mandatory=$true)][ValidatePattern('^[a-z0-9_-]+$',Options='None')][string]$Label,
    [Parameter(Mandatory=$true)][ValidatePattern('^[A-Za-z0-9_-]+$')][string]$Profile,
    [string]$Slot='',
    [ValidateRange(15,600)][int]$Seconds=140,
    [switch]$FastForward,
    [switch]$NoGameplayMods,
    [switch]$VanillaCampaign,
    [switch]$ArchivedPaced,
    [switch]$Archived05,
    [switch]$Crossover,
    [switch]$Jfr
)
$ErrorActionPreference='Stop'
$project=(Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
$lab=Join-Path $project 'work\live'
$core=Join-Path $lab 'starsector-core'
if (!(Test-Path -LiteralPath "$lab\isolated-ps-lab") -or !(Test-Path -LiteralPath "$core\Scenario.jar")) {
    throw 'Missing isolated lab or Scenario.jar'
}
if ($Slot -and ($Slot -notmatch '^save_[^:/\\\s"''#]+$' -or !(Test-Path -LiteralPath "$lab\saves\$Slot\campaign.xml"))) {throw 'Invalid local slot'}
if ($Slot -and $NoGameplayMods) {throw 'Do not load a modded slot without its gameplay mods'}
if ($VanillaCampaign -and !$NoGameplayMods) {throw 'Use -NoGameplayMods for a vanilla campaign'}
if ($Crossover -and (!$Slot -or $FastForward -or $Profile -cnotin @('campaign','next') -or $Jfr -or $Seconds -lt 230)) {
    throw 'Crossover requires a normal-speed campaign slot, campaign or next profile and 230 seconds or more'
}
foreach ($suffix in '.txt','.jar','.properties','-frames.csv','-gc.log','-stderr.txt','-stdout.txt') {
    if (Test-Path -LiteralPath "$core\$Label$suffix") {throw 'Choose a fresh label'}
}
foreach ($name in 'JAVA_TOOL_OPTIONS','JDK_JAVA_OPTIONS','_JAVA_OPTIONS') {
    if ([Environment]::GetEnvironmentVariable($name) -match '-javaagent:') {
        throw "Agent in $name would contaminate the comparison"
    }
}
function Test-ParallelSectorArgument([string]$Line) {
    $arg=$Line.Trim()
    if ($arg -notmatch '-javaagent:') {return $false}
    if ([regex]::Matches($arg,'(?i)-javaagent:').Count -ne 1) {throw 'Multiple agents on one launcher line'}
    if ($arg -match '^"-javaagent:([^"]+?\.jar)(?:=[^"]*)?"$' -or
        $arg -match '^-javaagent:"([^"]+?\.jar)"(?:=\S*)?$' -or
        $arg -match '^-javaagent:([^"\s]+?\.jar)(?:=\S*)?$') {
        $file=$Matches[1]
    } else {throw 'Unsupported embedded agent argument'}
    if ([IO.Path]::GetFileName($file) -in 'ParallelSector.jar','Scenario.jar') {return $true}
    if (![IO.Path]::IsPathRooted($file)) {$file=Join-Path $core $file}
    if (!(Test-Path -LiteralPath $file -PathType Leaf)) {throw 'Launcher agent missing from isolated copy'}
    $jar=[IO.Compression.ZipFile]::OpenRead($file)
    try {
        $entry=$jar.GetEntry('META-INF/MANIFEST.MF')
        if (!$entry) {throw 'Launcher agent without a manifest'}
        $reader=[IO.StreamReader]::new($entry.Open())
        try {
            $manifest=$reader.ReadToEnd() -replace '\r?\n ',''
            return $manifest -match '(?im)^Premain-Class:\s*(parallelsector\.Agent|benchmark\.Scenario)\s*$'
        } finally {$reader.Dispose()}
    } finally {$jar.Dispose()}
}
if ($Profile -ne 'original') {
    $path=Join-Path $project "dist\$Profile.properties"
    $keys=@(Get-Content -LiteralPath $path | Where-Object {$_ -match '^\s*profile\b'})
    $required=if ($Jfr) {'profile=true'} else {'profile=false'}
    if ($keys.Count -ne 1 -or $keys[0] -cne $required) {throw "This test requires $required"}
} elseif ($Jfr) {throw 'The original control uses only the direct harness'}
$agentJar=Join-Path $project 'dist\ParallelSector.jar'
if ($Profile -eq 'previous') {
    $agentJar=Join-Path $project 'work\next\previous.jar'
    if ((Get-FileHash -LiteralPath $agentJar -Algorithm SHA256).Hash -ne '708022998e3eaa4418745e800bc4c73012b166bfa6b11a69e29a2768a4ab483c') {
        throw 'Expected archived Parallel Sector 0.3.0 jar'
    }
}
if ($ArchivedPaced) {
    if ($Profile -cne 'paced') {throw 'Use the paced profile for 0.4.0'}
    $agentJar=Join-Path $project 'work\cpureview\previous.jar'
    if ((Get-FileHash -LiteralPath $agentJar -Algorithm SHA256).Hash -ne '860dd42cc4401590e924f14b1e7b4c0446968c54bf150b03dd4d816d7310cfac') {
        throw 'Expected archived Parallel Sector 0.4.0 jar'
    }
}
if ($Archived05) {
    if ($Profile -cne 'paced' -or $ArchivedPaced) {throw 'Choose one archived paced build'}
    $agentJar=Join-Path $project 'work\r6\previous.jar'
    if ((Get-FileHash -LiteralPath $agentJar -Algorithm SHA256).Hash -ne '2492d3f5c3109d15367000d5aff81dbd22617859148962858f040ebab384670f') {
        throw 'Expected archived Parallel Sector 0.5.0 jar'
    }
}
$lines=@(
    if (!$Jfr) {"-Dps.direct=$Label"}
    if ($Slot) {"-Dps.load=$Slot"}
    if ($FastForward) {'-Dps.fastForward=true'}
    if ($Crossover) {'-Dps.crossover=true'}
    if ($Crossover -and $Profile -ceq 'next') {'-Dps.extras=true'}
    if ($VanillaCampaign) {'-Dps.vanilla=true'}
    "-Dps.duration=$Seconds"
    '-DlaunchDirect=true'
    '-DstartRes=1280x800'
    '-DstartFS=false'
    '-DstartSound=false'
    foreach ($item in Get-Content -LiteralPath "$Game\Miko_Simple.txt") {
        if (Test-ParallelSectorArgument $item) {continue}
        if ($item -match '(?:^|\s)"?-Dps\.' -or $item -match '^\s*"?@') {
            throw 'Unsupported embedded launcher or benchmark arguments'
        }
        if ($item -match '^\s*"?-javaagent:.*StarsectorPrepatcherAgent\.jar') {
            '-javaagent:Scenario.jar'
            if ($Profile -ne 'original') {"-javaagent:$Label.jar=$Label.properties"}
        }
        if ($NoGameplayMods) {
            if ($item -match 'BytecodeVerification|UseLargePages|AFAPAgent.jar|StarsectorPrepatcherAgent.jar') {continue}
            if ($item -match '^-Dcom.fs.starfarer.settings.paths.mods=') {'-Dcom.fs.starfarer.settings.paths.mods=../vanilla';continue}
            if ($item -match '^-Dcom.fs.starfarer.settings.paths.saves=') {'-Dcom.fs.starfarer.settings.paths.saves=../vanilla-saves';continue}
        }
        $item.Replace('miko-heap.log',$Label+'-gc.log')
    }
)
if (@($lines | Where-Object {$_ -eq '-javaagent:Scenario.jar'}).Count -ne 1) {throw 'Unexpected agent layout'}
if ($Profile -ne 'original') {
    Copy-Item -LiteralPath $path -Destination "$core\$Label.properties"
    Copy-Item -LiteralPath $agentJar -Destination "$core\$Label.jar"
}
$lines | Set-Content -LiteralPath "$core\$Label.txt" -Encoding utf8NoBOM
$lines | Where-Object {$_ -match '^-Dps\.|^(-javaagent:|"-javaagent:)|^(-Dcom\.fs\.starfarer.settings.paths\.)'}
