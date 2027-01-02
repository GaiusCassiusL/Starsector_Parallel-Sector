# Reproducing the live tests

These files implement a **test harness**. Never add Scenario.jar to an ordinary game launch. The harness requests a mission, creates a gameplay-mod-free campaign or loads a save, advances the simulation, writes trial counters to stderr and calls System.exit in the test JVM after the timer. It can measure frames independently with Parallel Sector absent. The optional save test makes a new slot. Nothing under tools/live is linked into ParallelSector.jar.

## Isolate the game

Use a disposable, physical copy of the licensed RC10 installation with the relative structure work/live/starsector-core, work/live/mikohime, work/live/mods and work/live/saves. Use fresh local caches and logs. Avoid directory junctions, symbolic links and mod configurations referring to external write paths. Copy only the saves needed. Some mods have their own persistence and online version checks. Use a disposable OS account for strict isolation of external settings. Starsector's Continue destination is a Java preference outside the game. The campaign harness checks the destination after loading, at roughly three-second observations and on completion, including after an autosave. It restores the previous selection only if the new directory belongs to this lab. Avoid concurrent game sessions. A forced exit can interrupt restoration, so verify the destination after a crash.

The Windows scripts are for the particular RC10 Mikohime layout. Review local paths and launcher flags before using them elsewhere. Under PowerShell 7 at the project root, with the bundled JDK 28 on PATH, use the following to create a fresh lab. copy.ps1 copies the core, Mikohime, mods and saves to a new directory. Allow space for the game and rebuilt caches. The script creates the required marker work/live/isolated-ps-lab. Skip the copy step if you already made and verified a disposable copy with that marker.

```powershell
$game = 'D:\Starsector\Starsector'
$env:Path = "$game\jdk-28+29\bin;" + $env:Path
java Build.java
.\tools\live\copy.ps1 -Game $game
$lab = (Resolve-Path .\work\live).Path
$core = Join-Path $lab 'starsector-core'
javac -cp "$core\*" -d work/scenario tools/live/*.java
Set-Content -Encoding ascii work/scenario.mf 'Premain-Class: benchmark.Scenario'
jar cfm "$core\Scenario.jar" work/scenario.mf -C work/scenario benchmark
```

The offline Continue test uses simulated preferences and existing directories. Run it from the repository root after compiling the harness. Its classes stay out of Scenario.jar.

```powershell
javac -cp "work/scenario;$core\*" -d work/continue-test tools/CheckContinue.java
java -cp "work/continue-test;work/scenario;$core\*" benchmark.CheckContinue
```

## Windows 0.8.0 trials

Keep all of the isolation steps above. The frame harness, the game files and the active mod list must match across a comparison. The test copy uses `idleWhileWindowNotVisible=false` so that a background launch can reach the first unpaused campaign frame. Preserve the original setting and restore the test copy after the series. Leave the installed game unchanged.

Use the published 0.7.0 JAR at `work/r8/previous.jar` for the prior-version control. The launcher checks its SHA-256 digest. The 0.7.0 and 0.8.0 tests use the same profile text. The JAR selects the version. Use `-Profile original` to keep the launcher chain and remove Parallel Sector alone.

The example below assumes the Java 28 tools and Python are available. Set `$game` to the source game root, `$core` to the isolated core directory and `$slot` to the copied slot name. Choose new labels for every run.

```powershell
.\tools\live\prepare.ps1 -Game $game -Label r8-control -Profile adaptive -Slot $slot -Seconds 200 -Archived07
.\tools\live\prepare.ps1 -Game $game -Label r8-current -Profile adaptive -Slot $slot -Seconds 200
foreach ($trial in 'r8-control','r8-current') {
    Push-Location $core
    try {
        java "@$trial.txt" 1>"$trial-stdout.txt" 2>"$trial-stderr.txt"
        if ($LASTEXITCODE) {throw "Incomplete trial $trial"}
    } finally {Pop-Location}
    .\tools\live\collect.ps1 -Label $trial
}
python tools/live/audit.py $core work/evidence work/r8/NormalAudit.csv 10 190 r8-control=adaptive r8-current=adaptive
python tools/live/fps.py work/evidence work/r8/NormalFPS.csv 10 190 r8-control r8-current
python tools/live/workers.py work/evidence work/r8/Workers.csv r8-control r8-current
python tools/live/progression.py work/evidence work/r8/Progress.csv r8-current --core $core
```

Repeat the pair in reverse order. For the separate seeded collision test, run `python tools/live/compare_grid.py $game $verification` with the results folder printed by `verify.py` as `$verification`. This writes `docs/results/R8Grid.csv` and rejects any change in the candidate sequence digest. For a numerical check use `adaptive-shadow` and audit its label separately. Never score a validation or profiling launch as an FPS comparison. For a sampled profile add `-Stacks` to a separate 220-second direct trial. Run `java tools/MainPaths.java work/evidence/r8-sample 10 210` and `java tools/FrameSamples.java work/evidence/r8-sample 10 210` after collection, substituting the actual label. For an audited two-run comparison use `python tools/live/trace_summary.py $core work/evidence work/r8/traces.csv r8-trace r8-trace-e`, substituting the matching 0.7.0 and 0.8.0 labels. Allocation weights are sample estimates. The nested economy and location totals overlap.

For stress use `-ExtraFleets 96` on a disposable, unsaved copy. For combat omit the slot and use `sweep` or `sweep-shadow`. Count only completed runs on the exact candidate JAR in the duration report. The report excludes paused intervals, unchanging clocks and gaps longer than five seconds. For the save test, start three fresh JVMs in order with the same Adaptive profile. Use `-SaveCopy` in the first two runs (100 and 95 seconds). Each time, pass the new `save_ps_roundtrip_` directory name as the next run's `-Slot`. Run the final 7,500-second readback without `-SaveCopy`. Collect each run and substitute its label in the commands below. Check the original saves and Continue selection afterward.

```powershell
python tools/live/roundtrip.py $core work/r8/Roundtrip.csv r8-save-e r8-resave r8-soak
python tools/live/progression.py work/evidence work/r8/Duration.csv r8-save-e r8-resave r8-soak --core $core
python tools/live/autosaves.py $core work/evidence work/r8/Autosaves.csv r8-soak
```

The autosave report targets long saves within a single main-thread frame on an RC10 readback without `-SaveCopy`. It compares the logged save times with frame boundaries relative to the start of the campaign and reports the two durations separately. The game logger and JVM start at slightly different times. A restore marker indicates that the harness reported restoring Continue near that save. Verify the Windows preference separately. Once a test harness changes, start a separate duration report for the new series and keep the previous harness with the earlier evidence.

## Windows 0.7.0 trials

Complete the isolation steps above. Check that the save is a physical copy under the lab root. Use a unique label per launch. Run one JVM at a time and keep the window active. A launcher line beginning with a hash is ignored. The harness restores the Windows Continue preference after a load or isolated save if the new value points into the test lab.

Example for the Adaptive candidate, from a Java 28 PowerShell session at the repository root, after setting `$slot` to the copied campaign directory name.

```powershell
.\tools\live\prepare.ps1 -Game $game -Label r7-live -Profile adaptive -Slot $slot -Seconds 180
Push-Location $core
try { java '@r7-live.txt' 1>r7-live-stdout.txt 2>r7-live-stderr.txt } finally { Pop-Location }
.\tools\live\collect.ps1 -Label r7-live
python tools/live/fps.py work/evidence work/live-fps.csv 10 170 r7-live
python tools/live/workers.py work/evidence work/live-workers.csv r7-live
python tools/live/progression.py work/evidence work/live-duration.csv r7-live --core $core
```

* Repeat the same launch with `-Profile original` for the no-agent control. For a 0.6.0 comparison extract its JAR to `work/r7/previous.jar` and select `-Profile combined -Archived06`. The launcher checks the archived hash. The file `combined.properties` is Balanced plus `grid=compact`. Do not enable JFR for timed comparisons.
* Run `-Profile adaptive-shadow -ExtraFleets 96` with a copied campaign to compare the numerical workers in a generated dense system. The fixture spawns 96 patrols of four ships and refuses to save this scenario. Add `-FastForward` in a separate trial to use the game's configured campaign multiplier.
* For a battle omit `-Slot` and select `-Profile sweep-shadow` or `-Profile sweep`. Keep gameplay mods enabled for the pack check. Use `-NoGameplayMods` for the separate reduced battle. Use a fresh label and 75 seconds for each and score seconds 10 through 70.
* For generated hyperspace travel omit the slot and use `-NoGameplayMods -VanillaCampaign`. The generated character starts in hyperspace and heads toward the test destination. Confirm changing coordinates in the trial log. Generated campaigns and extra patrols are separate from real late-game saves.
* Use `-SaveCopy` with a copied slot for each save test. The harness creates a new directory beginning with `save_ps_roundtrip_` and requires both the descriptor and campaign data. Load that new directory with `-Slot` in a fresh JVM. Confirm another unpaused time progression before counting a successful round trip.
* For long sessions use up to 14,400 seconds. The duration report excludes gaps over five seconds, a stopped clock, pauses and transitions between campaign and combat. Long FPS reports have one-minute subwindows. Do not score a paused window as active gameplay.
* Use `-Stacks` on a separate direct trial for CPU analysis. It puts the JFR flags before the main class and selects a three-millisecond execution sample period. Check the completed recording with `java tools/FrameSamples.java work/evidence/r7-trace 10 190`. The JVM start clock and the test's uptime marker align sample times to within a few milliseconds. Inclusive stack counts overlap.

Before removing an isolated copy, check the collections against the raw inputs with `python tools/live/audit.py $core work/evidence work/normal-audit.csv 10 170 r7-control=original r7-ref=combined r7-live=adaptive` using the actual labels. Audit the shadow profile separately. Keep raw diagnostics under work. They may contain local paths and save names.

## Comparing configurations

If the installed mod set changes, start a separate series. Verify the copied files and use different labels for every launch. The two release series used the same enabled list. Three installed components differed. Record these folders with `python tools/live/pack.py work/r7/previous-pack work/live/mods work/versions.csv` when both sets are available. The script excludes top-level logs and caches. It also records separate hashes of the graphics JAR and the class named in the launcher rollback.

For the updated normal campaign, run two matched pairs in control, Adaptive, Adaptive, control order. Score seconds 10–170. Use a separate `-FastForward` pair over seconds 10–155 of 165, and a separate `-ExtraFleets 96` pair over seconds 10–190 of 200. Use one workload per report. Never mix configurations in a pair. The comparison tool reads the audited files from the same directory as the destination HTML. For example, after collecting the four normal trials with the labels below, run

```powershell
python tools/live/audit.py $core work/evidence work/UpdatedNormalAudit.csv 10 170 r7-g6-ref1=original r7-g6-ps1=adaptive r7-g6-ps2=adaptive r7-g6-ref2=original
python tools/live/fps.py work/evidence work/UpdatedNormalFPS.csv 10 170 r7-g6-ref1 r7-g6-ps1 r7-g6-ps2 r7-g6-ref2
python tools/live/compare.py work/UpdatedFPS.html "UpdatedNormal=Normal campaign"
```

Use `progression.py --core` on completed agent trials to compare each tested binary to the release and the raw logs and frames to the collected evidence. The output records the profile and SHA-256 hashes of the binary, profile, current lab harness, frame stream and GC log. Keep the same Scenario.jar throughout the series. Exclude controls, earlier binaries and duplicate labels. The command also rejects identical frame streams under different labels. The elapsed time is a coverage measure. Keep performance comparisons separate from validation, diagnostic and stability runs.

The extended test completed 1,200 seconds of normal-speed campaign time. A separate session configured for 8,000 seconds was stopped early and excluded. Use the same copied slot. In a background window RC10 can idle before the first frame of a paused save. For the interrupted session only, the lab set `idleWhileWindowNotVisible` to false in its own copy of `starsector-core/data/config/settings.json`. Keep the original file and restore it after the run. All matched FPS comparisons used the original setting. No launcher change is needed for ordinary play.

For generated travel dismiss the hyperspace tutorial with the option to remember it cleared. The distance column adds the straight-line distances between consecutive active hyperspace positions. It excludes pauses and gaps. Use `python -B test/LiveEvidenceTest.py` to check time accounting, reported lows, long windows, truncated streams and validation counts without a game installation.

## Observing worker CPU time

Build a separate test agent with the same Java 28 JDK. It is only for the isolated lab.

```powershell
javac -d work/cpu-probe tools/live/CpuProbe.java
Set-Content -Encoding ascii work/probe.mf 'Premain-Class: benchmark.CpuProbe'
jar cfm "$core\CpuProbe.jar" work/probe.mf -C work/cpu-probe benchmark
.\tools\live\prepare.ps1 -Game $game -Label r7-cores -Profile adaptive -Slot $slot -CpuProbe -Seconds 125
Push-Location $core
try { java '@r7-cores.txt' 1>r7-cores-stdout.txt 2>r7-cores-stderr.txt } finally { Pop-Location }
.\tools\live\collect.ps1 -Label r7-cores
python tools/live/cpu.py "$core/r7-cores-stderr.txt" work/thread-cpu.csv
```

The probe records the Windows logical processor at game-frame and worker-job entry. It reads per-thread JVM CPU time at the beginning and end of the simulation, excluding loading and saving. Processor numbers describe scheduling over the entire run. Migration can produce several numbers for one thread. CPU time divided by wall time estimates each thread's share of a single logical CPU. Very short jobs can round down to zero in the Windows timer. Instrumentation adds work and these results must be kept out of direct timing comparisons.

## Direct FPS protocol

Choose a copied save by directory name. The examples use a placeholder for its private name. In each trial prepare.ps1 writes a new JVM argument file, selects an independent GC log and, when requested, copies the production JAR and its selected properties under the trial label. Check that all game, mod, screenshot, cache and save paths stay inside the copy. Relative paths assume the working directory is the copied starsector-core. Inspect the output and use one JVM at a time. The example below starts one visible test session.

Use a fresh lowercase label, letters, digits, hyphens or underscores only. Run one test JVM at a time. Preparation removes previously installed Parallel Sector and Scenario arguments from the copy, including renamed JARs identified by the manifest. Other required agents must stay in their expected order. The script rejects injected JVM agent options, ambiguous arguments and incompatible combinations of profile and -Jfr. A direct run requires profile=false. A JFR run requires profile=true. The original control supports direct mode only. Keep launcher agent arguments on separate lines.

```powershell
$slot = 'save_REPLACE_WITH_LOCAL_DIRECTORY_NAME'
$label = 'rate-a1'
.\tools\live\prepare.ps1 -Game $game -Label $label -Profile original -Slot $slot -Seconds 140
Get-Content -LiteralPath "$core\$label.txt"
$p = Start-Process "$game\jdk-28+29\bin\javaw.exe" -WorkingDirectory $core -ArgumentList "@$label.txt" -PassThru -RedirectStandardOutput "$core\$label-stdout.txt" -RedirectStandardError "$core\$label-stderr.txt"
$p.WaitForExit()
if ($p.ExitCode -ne 0) { throw "Trial failed" }
$dest = New-Item -ItemType Directory -Path "work\evidence\$label" -Force
Copy-Item "$core\$label-frames.csv" "$dest\frames.csv"
Copy-Item "$core\$label-gc.log" "$dest\gc.log"
Select-String -Path "$core\$label-stderr.txt" -Pattern '^TRIAL ' | ForEach-Object Line | Set-Content "$dest\trial.log"
Select-String -Path "$core\$label-stderr.txt" -Pattern '^\[Parallel Sector\]' | ForEach-Object Line | Set-Content "$dest\agent.log"
```

The historical 0.2.0 comparison used A, B, C, C, B, A order. The old protocol used original for A, campaign or ParallelSector for B and mod-experiment for C. Reproducing legacy profiles requires the earlier source and configuration. The first two C trials were recorded before the empty-map shortcut was added. The final C3 trial is reported separately. The sole instrumentation added by the lab to each control game loop is a callback immediately before the render call. It records System.nanoTime and the current thread CPU clock into preallocated arrays. The timer writes the per-interval CSV at exit. The profiler is off. Check that direct marker counts are one per traversal site, the save loaded, the clock advanced and the requested hooks verified. Confirm that the trial ends normally with no unexpected pauses or error dialog. Run the following commands from the project root.

```powershell
python tools/live/fps.py work/evidence work/comparison.csv 10 130 rate-a1 rate-b1 rate-c1 rate-c2 rate-b2 rate-a2 rate-c3
python tools/live/check_campaign.py work/evidence work/comparison.csv
python tools/live/report.py work/comparison.csv work/comparison.html
```

The output covers the complete inner window and consecutive ten-second slices. The script requires a valid monotonic timeline through the requested end time. An interval belongs to a window when its end is in [start, stop). GC records are aligned to the trial's JVM uptime at state start. Completed cycles give pre- and post-collection heap samples. Neither value is process memory. Pauses can occur independently of the interval that contains the cycle completion.

For mod checks, use a fresh label, -Profile mod-shadow -FastForward -Seconds 90 and the same slot. For a new gameplay-mod-free campaign omit -Slot and use -Profile validate -NoGameplayMods -VanillaCampaign -Jfr -Seconds 80. The latter generates a sector, then requests movement from (11500, −12000) toward (17000, −12000). Dismiss any first-entry tutorial without saving a preference. Record campaign clock and position to verify travel. The two validation modes are for correctness only.

## Current build checks

For the accelerated campaign series use -Seconds 175 -FastForward and the same copied slot throughout. Do not include mod-shadow in a speed comparison. Run each command after copying the logs and frames but before removing the isolated game. audit.py compares arguments after removing trial labels and the test agent. It checks startup and shutdown records and rejects different start states, agent builds or profile bytes under one profile name. It writes only hashes and labels. fps.py checks interval arithmetic, sufficient duration and frame counts.

```powershell
python tools/live/audit.py $core work/evidence work/builds.csv 10 165 rev-a1=original rev-b1=mod-experiment
python tools/live/fps.py work/evidence work/fps.csv 10 165 rev-a1 rev-b1
```

Append each subsequent label to both commands and give audit.py the corresponding =profile suffix. For combat use -NoGameplayMods -Seconds 65, omit -Slot and -FastForward, then analyze seconds 10–60. Use original, grid, angles and original for the four launch profiles. The older chart script and check_campaign.py apply only to the historical normal-speed series.

To recreate the normal-speed 0.3.0 measurements and plot, use -Seconds 140 without -FastForward. Pass all four launches to the following commands in order. The late window uses the last 60 seconds. The stall totals include the entire duration of every frame over each threshold. Counts overlap across thresholds. The final series starts with A2, the control shared with the preceding trial. C1 and C2 identify the final campaign JAR. A3 is the subsequent control.

```powershell
python tools/live/audit.py $core work/evidence docs/results/NormalBuilds.csv 10 130 normal-a2=original normal-c1=campaign normal-c2=campaign normal-a3=original
python tools/live/fps.py work/evidence docs/results/NormalFPS.csv 10 130 normal-a2 normal-c1 normal-c2 normal-a3
python tools/live/fps.py work/evidence docs/results/NormalLate.csv 70 130 normal-a2 normal-c1 normal-c2 normal-a3
python tools/live/fps.py work/evidence docs/results/NormalExtended.csv 10 135 normal-a2 normal-c1 normal-c2 normal-a3
python tools/live/stalls.py work/evidence docs/results/NormalStalls.csv 10 130 normal-a2 normal-c1 normal-c2 normal-a3
python tools/live/report.py docs/results/NormalFPS.csv docs/results/NormalFPS.html docs/results/NormalBuilds.csv
```

## Release 0.4.0 comparison

The three profiles for the 330-mod normal-speed series are previous, next and original. For previous, extract only the 0.3.0 JAR from its archived distribution into work/next/previous.jar. The launcher checks its SHA-256. Use one Scenario.jar throughout the comparison. Use the same isolated slot and -Seconds 140 for every run. Keep the first ten seconds and last ten seconds out of the primary measurement. Test next-shadow separately with -Seconds 92 and review the comparisons before measuring speed.

From the project root, run these commands after copying each trial's evidence into its work/evidence directory.

```powershell
$core = "work/live/starsector-core"
$labels = "r4-a1","r4-b1","r4-o1","r4-o2","r4-b2","r4-a2"
$groups = "r4-a1=previous","r4-b1=next","r4-o1=original","r4-o2=original","r4-b2=next","r4-a2=previous"
python tools/live/audit.py $core work/evidence docs/results/ReleaseBuilds.csv 10 130 @groups
python tools/live/fps.py work/evidence docs/results/ReleaseFPS.csv 10 130 @labels
python tools/live/fps.py work/evidence docs/results/ReleaseLate.csv 70 130 @labels
python tools/live/fps.py work/evidence docs/results/ReleaseExtended.csv 10 135 @labels
python tools/live/stalls.py work/evidence docs/results/ReleaseStalls.csv 10 130 @labels
python tools/live/report.py docs/results/ReleaseFPS.csv docs/results/ReleaseFPS.html docs/results/ReleaseBuilds.csv
```

Additional comparisons use the same protocol. For the fixed-budget development runs use r4-p1=paced, r4-n1=next, r4-o3=original, r4-o4=original, r4-n2=next, r4-p2=paced. Use the Paced prefix instead of Release for the output files. For the experimental 60 ms budget use r4-h1=fast, r4-o5=original, r4-o6=original, r4-h2=fast and the Fast prefix. Each series needs its own audit. Early series used development builds and the direct timing harness used then. A fresh build reproduces the protocol with new hashes.

To reproduce the experimental 60 ms series, use the same slot with -Seconds 140, profile fast on H and original on O. Collect evidence as above, then run the following.

```powershell
$core = "work/live/starsector-core"
$labels = "r4-h1","r4-o5","r4-o6","r4-h2"
$groups = "r4-h1=fast","r4-o5=original","r4-o6=original","r4-h2=fast"
python tools/live/audit.py $core work/evidence docs/results/FastBuilds.csv 10 130 @groups
python tools/live/fps.py work/evidence docs/results/FastFPS.csv 10 130 @labels
python tools/live/fps.py work/evidence docs/results/FastLate.csv 70 130 @labels
python tools/live/fps.py work/evidence docs/results/FastExtended.csv 10 135 @labels
python tools/live/stalls.py work/evidence docs/results/FastStalls.csv 10 130 @labels
python tools/live/report.py docs/results/FastFPS.csv docs/results/FastFPS.html docs/results/FastBuilds.csv
```

For the final 20 ms series, use the four commands for measurement windows and the same audit and report commands with the Final prefix instead of Fast. Keep the chronological label order r4-o7, r4-p3, r4-p4, r4-o8. The O runs use original. The P runs use paced.properties. The final JAR is the same one used in the 60 ms experiment. Use the separate report for each group.

For a separate within-session test, use -Crossover -Profile next -Seconds 230. The test harness switches the two new text caches, orbit dispatch, Roider selector and fleet views, and AoTD demand-source iteration. The weather, name and market-list optimizations stay active. The off blocks include the installed hooks and fallback branches. This estimates the combination's effect in a single process. It does not reproduce a separate release or isolate each helper. Analyze with crossover.py as below.

For the extra-module crossover only, Scenario also times the Thread.sleep call inside Fast Rendering's Sync.sync. It preserves the original sleep and logs aggregate requested time, elapsed time, late calls and maximum duration by active group and requested milliseconds. These totals cover each full block after warmup. Five milliseconds or more share the final duration bucket. This observer is separate from the release pacing hook. Do not enable both together.

## Within-session comparison

Build the included Scenario.jar in the lab, then use -Crossover -Profile campaign -Slot $slot -Seconds 230 without -Jfr or -FastForward. Keep the label distinct, for example normal-switch. The test harness accesses the campaign helpers' enable flags on the caller thread and rejects unexpected changes. It starts with 25 seconds of warmup. It then alternates fallback, enabled, enabled and fallback in ten-second blocks, five times. Copy the logs and frames as for a direct run. Run `python tools/live/crossover.py work/evidence work/switch.csv normal-switch` to analyze the middle eight seconds of each block. The first and last seconds are excluded at each boundary. The fallback still pays for both hooks. Use the separate original launches for comparisons with a completely absent agent. This extra harness mode was added after the direct tests, so rebuilding Scenario.jar changes its digest.

## Profiling protocol

Pass -Jfr and select profile, measured or validate. For a manually prepared file, start from the private working Mikohime arguments. Use one argument per line ahead of the main class. The tests used the following common options.

```text
-DlaunchDirect=true
-DstartRes=1280x800
-DstartFS=false
-DstartSound=false
```

For manual preparation only, copy the agent and the desired configurations from dist to the copied core, then insert the two arguments below after AFAP and before StarsectorPrepatcher. In this mode Scenario adds a callback to the profiler's frame marker. Use the same settings in each pair. The profiled control uses profile.properties, the comparison uses measured.properties and the shadow run uses validate.properties. The tested settings had vsync off, fps 240, Shenandoah, 4096 MiB initial heap and 16384 MiB maximum.

```text
-javaagent:Scenario.jar
-javaagent:ParallelSector.jar=profile.properties
```

### Battle

For direct measurement run prepare.ps1 with -NoGameplayMods -Seconds 65, omit -Slot and -Jfr, and use battle-control with -Profile original followed by battle-test with -Profile optimized. Collect each direct trial using the commands above. Run `python tools/live/fps.py work/evidence work/battles.csv 10 60 battle-control battle-test`.

Omit ps.load. The test starts after 120 title markers. The encounter has five Eagle Assault, five Condor Attack and five Hammerhead Balanced variants on each side, attack objectives, standoff range 4200, and an 11000 × 8000 map. Autopilot is requested on marker 5. The standard duration is 55 seconds. For the gameplay-mod-free runs the paths pointed at empty vanilla and vanilla-saves directories. Logging, FR and its cache remained enabled. AFAP, Prepatcher, large pages and the pack's two verification overrides were omitted. For the full-pack shadow encounter set -Dps.duration=100 and use the complete copied agent chain and working modded VM settings.

### Campaign

Add -Dps.load= followed immediately by a single copied slot directory name, and -Dps.duration=74. Do not use an absolute path. The campaign is unpaused on marker 15. The normal comparison has no movement or interaction commands. The optional -Dps.save=true requests a new independent save through RC10's CampaignGameManager **after** the timed segment. For a reload use its generated directory name, omit ps.save and use validation. The optional -Dps.fastForward=true requests the existing campaign fast-forward flag during an unpaused reload. Verify the observed clock progression separately before attributing speed to this option. These options are properties of the harness only.

Run one JVM at a time, e.g. from the copied core directory using Java 28 in PowerShell.

```powershell
java '@experiment.txt' 1> run-stdout.txt 2> run-stderr.txt
```

## Collect JFR evidence

After exit preserve each session.jfr and agent.log under a separate local work/evidence/RUN folder. Copy the corresponding miko-heap.log there as gc.log before the next launch rotates it. Write lines beginning TRIAL from the run's stderr to trial.log in the same folder as UTF-8. Only compare completed runs. The following command recreates the CSV structure in a private output folder using the published label conventions. The trial-base and trial-fast runs use 12–54 seconds from JFR origin, pack uses 162–242 seconds, and the campaign comparison uses 10–70 seconds after the first campaign interval. If your game starts at a different time, adjust the battle windows to match the active phase before comparing them.

```powershell
python tools/live/summarize.py java work/evidence work/tables trial-base trial-fast pack camp-val camp-base camp-fast camp-reload trial-fast2 trial-base2
```

The tool rejects incomplete intervals. Its GC log alignment is approximate, based on trial uptime at the start of the state and the first recorded interval. Missing GC logs give blank pause fields. The CSV stores aggregates, class names and source labels. Review paths before sharing. Keep recordings and unsanitized launch output private.

## Reproduce the 0.6.0 comparisons

Follow the isolation and direct FPS protocol above. Keep the initial game and mod settings fixed. Use the copied slot and the game's own normal speed for the campaign. Keep VSync off and FPS set to 240 in the copy. Retain the launcher agents for the campaign. Skip JFR and the crossover flag for every session below. To run the old paced control, extract dist/ParallelSector.jar from the 0.5.0 distribution to work/r6/previous.jar. The preparation script checks its SHA-256.

Use the following list with the per-run preparation, launch and collection steps above. Wait for a normal exit before starting the next run. Each profile file is copied from dist. Do not edit a staged file. The trial names preserve local numbering, including gaps left by development builds and separate validation runs.

| Trial | Profile | Settings for prepare.ps1 |
| --- | --- | --- |
| r6-s3 | balanced-shadow | -Slot $slot -Seconds 155 |
| r6-battle-s3 | combat-shadow | -NoGameplayMods -Seconds 75 |
| r6-battle-a3, r6-battle-a4 | original | -NoGameplayMods -Seconds 75 |
| r6-battle-b5, r6-battle-b6 | combat | -NoGameplayMods -Seconds 75 |
| r6-a1, r6-a2 | paced | -Slot $slot -Seconds 140 -Archived05 |
| r6-b7, r6-b8, r6-b9 | balanced | -Slot $slot -Seconds 140 |
| r6-o1, r6-o2 | original | -Slot $slot -Seconds 140 |

The direct comparisons are ordered below. A1 in the campaign was recorded before the final validation and battle runs. To reproduce this comparison on another day, run the direct measurements consecutively in the given order after validation. Allow for compilation, thermal and simulation variability. Keep the raw evidence private. Run the audits before removing the lab. Each validation uses a separate audit. The FPS comparisons require matching launcher settings, controls and the release JAR in dist.

```powershell
$labCore = 'work/live/starsector-core'
$evidence = 'work/evidence'
python tools/live/audit.py $labCore $evidence work/BalancedShadowAudit.csv 10 130 r6-s3=balanced-shadow
python tools/live/audit.py $labCore $evidence work/CombatShadowAudit.csv 10 70 r6-battle-s3=combat-shadow
python tools/live/audit.py $labCore $evidence work/CombatAudit.csv 10 70 r6-battle-a3=original r6-battle-b5=combat r6-battle-b6=combat r6-battle-a4=original
python tools/live/fps.py $evidence work/CombatBatchFPS.csv 10 70 r6-battle-a3 r6-battle-b5 r6-battle-b6 r6-battle-a4
python tools/live/report.py work/CombatBatchFPS.csv work/CombatFPS.html work/CombatAudit.csv
python tools/live/audit.py $labCore $evidence work/BalancedAudit.csv 10 130 r6-a1=paced r6-b7=balanced r6-b8=balanced r6-a2=paced r6-o1=original r6-b9=balanced r6-o2=original
$labels = 'r6-a1','r6-b7','r6-b8','r6-a2','r6-o1','r6-b9','r6-o2'
python tools/live/fps.py $evidence work/BalancedFPS.csv 10 130 @labels
python tools/live/fps.py $evidence work/BalancedWarm.csv 70 130 @labels
python tools/live/fps.py $evidence work/BalancedExtended.csv 10 135 @labels
python tools/live/stalls.py $evidence work/BalancedStalls.csv 10 130 @labels --peak
python tools/live/stalls.py $evidence work/BalancedExtendedStalls.csv 10 135 @labels --peak
python tools/live/report.py work/BalancedFPS.csv work/BalancedFPS.html work/BalancedAudit.csv
```

To check how much of the combat improvement is explained by frame pacing, run three more battles with the same options. Use timer.properties for r6-battle-t1 and r6-battle-t2, with a combat.properties session named r6-battle-b7 between them. The last direct control A4 is included as a reference in this second table. Count it only once. Run one more combat-shadow session called r6-battle-s4 for a separate CPU sample.

```powershell
python tools/live/audit.py $labCore $evidence work/TimerAudit.csv 10 70 r6-battle-a4=original r6-battle-t1=timer r6-battle-b7=combat r6-battle-t2=timer
python tools/live/fps.py $evidence work/TimerFPS.csv 10 70 r6-battle-a4 r6-battle-t1 r6-battle-b7 r6-battle-t2
python tools/live/audit.py $labCore $evidence work/CombatThreadAudit.csv 10 70 r6-battle-s4=combat-shadow
python tools/live/batches.py $evidence work/BatchWorkers.csv r6-s3 r6-b7 r6-b8 r6-b9 r6-battle-s3 r6-battle-b5 r6-battle-b6 r6-battle-b7 r6-battle-s4
```

For CPU diagnostics, use the validation session only. In a second PowerShell window, about ten seconds after the combat start marker or twenty seconds after the campaign start marker, run the following command with the process ID returned by Start-Process. For campaign use label r6-s3 and a 101-second sample. The script maps the JDK thread IDs to the Windows thread list and subtracts two readings of accumulated processor time. The JVM row includes every worker. Very short spans can round to zero because of OS clock granularity.

```powershell
.\tools\live\threads.ps1 -Game $game -ProcessId $p.Id -Label r6-battle-s4 -Seconds 51 | Export-Csv work/CombatCPU.csv
```

The primary rate is frames divided by measured interval length. The lows invert the mean of the slowest fraction of intervals. Compare per-run statistics before taking group means. Use the longer and warmer campaign windows to check sensitivity to rare stalls. Worker counters cover the entire process, including menus. Ready means the job finished by the time the game asked for the result. Hit means it was ready and all required inputs matched.

## 0.5.0 fleet comparison

Use one isolated lab for the whole series. Extract the archived 0.4.0 agent as `work/cpureview/previous.jar` and prepare two controls with `-Profile paced -ArchivedPaced`. The launcher verifies the old JAR digest. Prepare both 0.5.0 candidates with `-Profile fleet`. Use 140 seconds and the same copied campaign slot, no fast-forward and no JFR. Run those four in A1, B1, B2, A2 order. For the whole-profile comparison run O1, B3, O2 afterward, where O uses -Profile original and B3 uses -Profile fleet. Run a separate `-Profile fleet-shadow -Seconds 110` trial before using the new path. Copy the lines beginning with [Parallel Sector] from each stderr log to agent.log alongside the trial log, frame times and GC log in its evidence directory.

```powershell
python tools/live/fleet.py work/evidence work/FleetWorker.csv r5-s1 r5-b1 r5-b2 r5-b3
python tools/live/fps.py work/evidence work/FleetFPS.csv 10 130 r5-a1 r5-b1 r5-b2 r5-a2 r5-o1 r5-b3 r5-o2
python tools/live/audit.py work/live/starsector-core work/evidence work/FleetAudit.csv 10 130 r5-a1=paced r5-b1=fleet r5-b2=fleet r5-a2=paced r5-o1=original r5-b3=fleet r5-o2=original
python tools/live/report.py work/FleetFPS.csv work/FleetFPS.html work/FleetAudit.csv
```

The validation table uses the per-module totals in the local agent logs. This separate command handles both the direct and JFR fixtures. Omit any session you did not run.

```powershell
python tools/live/validation.py work/evidence work/validation.csv camp-val pack camp-reload hyperspace pack-views pack-empty
```
