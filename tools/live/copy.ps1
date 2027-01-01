# Create a fresh physical copy of the active Windows RC10 layout.
# Never mirror back to the installation. No links, registry edits or launches.
param([Parameter(Mandatory=$true)][string]$Game)
$ErrorActionPreference = 'Stop'
$gameRoot = (Resolve-Path -LiteralPath $Game).Path
$project = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
$work = Join-Path $project 'work'
$dest = Join-Path $work 'live'
if ([IO.Path]::GetFileName($gameRoot) -ne 'Starsector' -or !(Test-Path -LiteralPath "$gameRoot\starsector-core\starfarer_obf.jar")) {
    throw 'Choose the directory containing starsector-core'
}
if ($dest.StartsWith($gameRoot+'\',[StringComparison]::OrdinalIgnoreCase) -or (Test-Path -LiteralPath $dest)) {
    throw 'Use a separate project with an unused work\live directory'
}
New-Item -ItemType Directory -Force -Path $work | Out-Null
if ((Get-Item -LiteralPath $work).Attributes -band [IO.FileAttributes]::ReparsePoint) {throw 'Unexpected work directory link'}
New-Item -ItemType Directory -Path $dest | Out-Null
foreach($dir in 'saves','starsector-core','mikohime','mods') {
    $src=Join-Path $gameRoot $dir
    if ((Get-Item -LiteralPath $src).Attributes -band [IO.FileAttributes]::ReparsePoint) {throw 'Unexpected source link'}
    $out=Join-Path $dest $dir
    $exclude=@("$gameRoot\mods\AFAP-0.5.0-rc1\cache","$gameRoot\mods\StarsectorPrepatcher-0.25.0-rc1\cache",
        "$gameRoot\mods\StarsectorPrepatcher-0.25.0-rc1\logs","$gameRoot\mikohime\backups")
    robocopy.exe $src $out /E /XJ /R:1 /W:1 /MT:8 /NJH /NDL /NFL /NP /XD $exclude /XF *.log *.log.* *.jfr *.bak *.inprogress
    if($LASTEXITCODE -ge 8) {throw "Copy failed for $dir"}
}
if (Get-ChildItem -LiteralPath $dest -Attributes ReparsePoint -Recurse -Force | Select-Object -First 1) {throw 'Reparse point detected'}
foreach($dir in 'screenshots','vanilla','vanilla-saves'){
    New-Item -ItemType Directory -Path (Join-Path $dest $dir) | Out-Null
}
Set-Content -LiteralPath "$dest\vanilla\enabled_mods.json" -Value '{"enabledMods":[]}' -Encoding ascii
New-Item -ItemType File -Path "$dest\isolated-ps-lab" | Out-Null
Write-Output "Created $dest"
