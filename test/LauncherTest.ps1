param([Parameter(Mandatory=$true)][string]$Fixture)
$ErrorActionPreference='Stop'
if (Test-Path -LiteralPath $Fixture) {throw 'Use a fresh fixture'}
$root=Join-Path $PSScriptRoot '..'
$core="$Fixture\work\live\starsector-core"
New-Item -ItemType Directory -Path $core,"$Fixture\tools\live","$Fixture\dist" | Out-Null
New-Item -ItemType File -Path "$Fixture\work\live\isolated-ps-lab" | Out-Null
Copy-Item "$root\tools\live\prepare.ps1","$root\tools\live\collect.ps1" "$Fixture\tools\live"
Copy-Item "$root\dist\ParallelSector.jar","$root\dist\campaign.properties","$root\dist\validate.properties" "$Fixture\dist"
Copy-Item "$root\dist\ParallelSector.jar" "$core\renamed.jar"
Set-Content "$core\Scenario.jar" 'fixture'
function New-TestAgent([string]$File) {
    $archive=[IO.Compression.ZipFile]::Open("$core\$File",[IO.Compression.ZipArchiveMode]::Create)
    $writer=[IO.StreamWriter]::new($archive.CreateEntry('META-INF/MANIFEST.MF').Open())
    $writer.WriteLine('Premain-Class: fixture.Agent')
    $writer.Dispose()
    $archive.Dispose()
}
New-TestAgent 'fr.jar'
New-TestAgent 'StarsectorPrepatcherAgent.jar'
$prepare="$Fixture\tools\live\prepare.ps1"
Set-Content "$Fixture\Miko_Simple.txt" @(
    '-javaagent:fr.jar',
    '"-javaagent:../space here/ParallelSector.jar=campaign.properties"',
    '-javaagent:renamed.jar',
    '#-javaagent:ParallelSector.jar=balanced.properties',
    '-javaagent:"renamed.jar"=campaign.properties',
    '-javaagent:Scenario.jar',
    '"-javaagent:StarsectorPrepatcherAgent.jar"',
    'fixture.Main')
foreach ($profile in 'original','campaign','validate') {
    $label="test-$profile"
    & $prepare -Game $Fixture -Profile $profile -Label $label -Jfr:($profile -eq 'validate') | Out-Null
    $agents=Get-Content "$core\$label.txt" | Where-Object {$_ -match 'javaagent:'}
    $expected=@('-javaagent:fr.jar','-javaagent:Scenario.jar')
    if($profile -ne 'original') {$expected+="-javaagent:$label.jar=$label.properties"}
    $expected+='"-javaagent:StarsectorPrepatcherAgent.jar"'
    if(($agents -join '|') -cne ($expected -join '|')) {throw "Agent mix for $profile"}
}
foreach ($profile in 'original','campaign','validate') {
    $failed=$false
    try {& $prepare -Game $Fixture -Profile $profile -Label bad -Jfr:($profile -ne 'validate') | Out-Null}
    catch { $failed=$_.Exception.Message -match 'requires profile=|original control' }
    if(!$failed -or (Test-Path "$core\bad.*")) {throw "Unexpected mode allowed for $profile"}
}
foreach ($item in '-javaagent:fr.jar -javaagent:renamed.jar','-Xmx1G -Dps.direct=extra','@other.txt') {
    Set-Content "$Fixture\Miko_Simple.txt" @($item,'-javaagent:StarsectorPrepatcherAgent.jar')
    $failed=$false
    try {& $prepare -Game $Fixture -Profile original -Label mixed | Out-Null}
    catch {$failed=$_.Exception.Message -match 'Multiple agents|Unsupported embedded'}
    if(!$failed -or (Test-Path "$core\mixed.*")) {throw "Unsupported argument accepted"}
}
$collect="$Fixture\tools\live\collect.ps1"
foreach ($label in 'test-original','test-campaign') {
    $lines=@('TRIAL 1 starting CampaignState','TRIAL 500 end CampaignState frames=2')
    if ($label -ceq 'test-campaign') {$lines+='[Parallel Sector] Weather calls=1 mismatches=0'}
    Set-Content "$core\$label-gc.log" 'GC fixture'
    Set-Content "$core\$label-frames.csv" @('end_ns,interval_ns,cpu_ns','1,1,1')
    Set-Content "$core\$label-stderr.txt" @($lines;'TRIAL 505 failed')
    $failed=$false
    try {& $collect -Label $label | Out-Null} catch {$failed=$_.Exception.Message -eq 'Unsuccessful trial'}
    if (!$failed) {throw 'Failed trial accepted'}
    Set-Content "$core\$label-stderr.txt" $lines
    & $collect -Label $label | Out-Null
    if (!(Test-Path "$Fixture\work\evidence\$label\trial.log")) {throw 'Missing trial'}
    $failed=$false
    try {& $collect -Label $label | Out-Null} catch {$failed=$_.Exception.Message -eq 'Evidence already exists'}
    if (!$failed) {throw 'Overwrote evidence'}
}
'Launcher and evidence collection OK'
