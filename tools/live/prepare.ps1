param(
    [Parameter(Mandatory=$true)][string]$Game,
    [Parameter(Mandatory=$true)][ValidatePattern('^[a-z0-9_-]+$',Options='None')][string]$Label,
    [Parameter(Mandatory=$true)][ValidatePattern('^[A-Za-z0-9_-]+$')][string]$Profile,
    [string]$Slot='',
    [ValidateRange(15,14400)][int]$Seconds=140,
    [switch]$FastForward,
    [switch]$NoGameplayMods,
    [switch]$VanillaCampaign,
    [switch]$ArchivedPaced,
    [switch]$Archived05,
    [switch]$Archived06,
    [switch]$Archived07,
    [switch]$SaveCopy,
    [switch]$Stacks,
    [switch]$CpuProbe,
    [ValidateRange(0,256)][int]$ExtraFleets=0,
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
if ($Slot -and ($Slot -notmatch '^save_[^:/\\\s"''#]+$' -or
    (!(Test-Path -LiteralPath "$lab\saves\$Slot\campaign.xml") -and !(Test-Path -LiteralPath "$lab\saves\$Slot\campaign.zip")))) {throw 'Invalid local slot'}
if ($Slot -and $NoGameplayMods) {throw 'Do not load a modded slot without its gameplay mods'}
if ($SaveCopy -and !$Slot) {throw 'Save tests need an isolated campaign slot'}
if ($ExtraFleets -and (!$Slot -or $SaveCopy)) {throw 'Extra fleets are for disposable, unsaved scenario tests only'}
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
if ($Archived06) {
    if ($Archived05 -or $ArchivedPaced -or $Profile -cnotin 'balanced','combat','timer','combined') {throw 'Choose a supported 0.6.0 reference profile'}
    $agentJar=Join-Path $project 'work\r7\previous.jar'
    if ((Get-FileHash -LiteralPath $agentJar -Algorithm SHA256).Hash -ne '1BF0CD5A775087815FAFC36E49490284E653B33AC3A8E6DF3FDDA65A76478266') {
        throw 'Expected archived Parallel Sector 0.6.0 jar'
    }
}
if ($Archived07) {
    if ($Archived06 -or $Archived05 -or $ArchivedPaced -or $Profile -cnotin 'adaptive','adaptive-shadow','sweep','sweep-shadow') {
        throw 'Choose a supported 0.7.0 reference profile'
    }
    $agentJar=Join-Path $project 'work\r8\previous.jar'
    if ((Get-FileHash -LiteralPath $agentJar -Algorithm SHA256).Hash -ne '7CA995DC64873003D782DA40B961D2C561F5B687B2CAFAF59B736D1C4727B087') {
        throw 'Expected archived Parallel Sector 0.7.0 jar'
    }
}
if ($CpuProbe -and ($Stacks -or $Jfr -or $Crossover -or !(Test-Path -LiteralPath "$core\CpuProbe.jar"))) {
    throw 'Use a separate direct diagnostic JVM with CpuProbe.jar'
}
if ($Stacks) {
    if ($Jfr -or $Crossover) {throw 'Stack sampling requires a separate direct trial'}
    $jfrTool=Join-Path $Game 'jdk-28+29\bin\jfr.exe'
    & $jfrTool configure --input profile.jfc --output "$core\$Label.jfc" 'jdk.ExecutionSample#period=3 ms' | Out-Null
    if ($LASTEXITCODE) {throw 'JFR configuration failed'}
}
$lines=@(
    if ($Stacks) {
        '-XX:FlightRecorderOptions=stackdepth=128'
        "-XX:StartFlightRecording=name=PS7,settings=$Label.jfc,maxsize=320m,dumponexit=true,filename=$Label.jfr"
    }
    if (!$Jfr) {"-Dps.direct=$Label"}
    if ($SaveCopy) {'-Dps.save=true'}
    if ($ExtraFleets) {"-Dps.extraFleets=$ExtraFleets"}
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
        if ($item.TrimStart().StartsWith('#')) {continue}
        if (Test-ParallelSectorArgument $item) {continue}
        if ($item -match '(?:^|\s)"?-Dps\.' -or $item -match '^\s*"?@') {
            throw 'Unsupported embedded launcher or benchmark arguments'
        }
        if ($item -match '^\s*"?-javaagent:.*StarsectorPrepatcherAgent\.jar') {
            if ($CpuProbe) {'-javaagent:CpuProbe.jar'}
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
