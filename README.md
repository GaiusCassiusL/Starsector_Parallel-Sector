# Parallel Sector 0.5.0

Parallel Sector is a standalone Java 28 agent for **Starsector 0.98.5a-RC10**. Use **paced.properties** for the measured Windows mod pack. It adds faction and system lookup optimizations, typed orbit calls, fleet and market improvements, and adaptive waits in Fast Rendering. The unconfigured agent retains the conservative campaign default. No installer, game JAR edit or saved-game field is required.

**The new fleet worker is experimental.** In two normal-speed pairs 0.4.0 paced averaged 184.9 FPS and the 0.5.0 fleet profile averaged 183.0 FPS. In a separate validation run all 28,403 available distances matched. The worker usually finished after the game needed the result. Leave it off for routine play on the tested setup. Across the seven-run series the full 0.5.0 fleet profile averaged 181.9 FPS and a 32.9 FPS 1% low. The two runs without Parallel Sector averaged 163.6 FPS and a 36.9 FPS 1% low.

[0.5.0 campaign comparison](docs/results/FleetFPS.html) · [CPU and worker results](docs/FLEET.md)

**In 0.4.0, normal-speed campaign FPS rose from 171.99 to 184.09 (+7.04%) with paced.properties** in two matched pairs on a copied 330-mod Nexerelin save. The final-minute gain was 6.19%. The primary 1% low fell from 37.24 to 35.98 FPS. Long stalls remain, and extending the timing window by five seconds changes the direction of the low. The experimental 60 ms budget was inconsistent.

[Earlier 0.4.0 FPS comparison](docs/results/FinalFPS.html) · [All trials and limitations](docs/BENCHMARKS.md) · [Configuration and compatibility](docs/COMPATIBILITY.md)

The test measured game-loop intervals at 1280×800 with VSync off and a 240 FPS limit. The test cannot predict an individual FPS increase in a different scene. The default and campaign profiles use the same two optimizations. The 2× mod experiment remains unproven and its earlier build lost FPS.

Replace older properties files when upgrading. The default enables just system-name lookup and weather lookahead. Older releases used different defaults. Combat experiments and profiling stay off unless explicitly selected.

| What to read | Contents |
| --- | --- |
| [Benchmarks](docs/BENCHMARKS.md) | Live timings, replay measurements, costs and limits |
| [Engine map](docs/ENGINE.md) | Verified call sites, obfuscated names and candidate workloads |
| [Architecture](docs/ARCHITECTURE.md) | Algorithms, worker isolation, fallback paths and metric definitions |
| [Compatibility](docs/COMPATIBILITY.md) | Tested configurations, validation matrix and known issues |
| [Changelog](CHANGELOG.md) | Changes in this build |

## Install on this Windows setup

1. Close Starsector. Keep a copy of the launch configuration you actually use. The game root on the tested machine is `D:\Starsector\Starsector`. The working directory for the game JVM is `starsector-core`.
2. Copy `dist/ParallelSector.jar` and the desired properties files from `dist` to `starsector-core`. Keep the filenames intact. Use the actual Java 28 installation. The system Java on PATH here was Java 8.
3. For the active Mikohime launcher, edit **Miko_Simple.txt** at the game root. Put one agent argument immediately before the StarsectorPrepatcher agent, after AFAP. Keep logging, FR Resource Cache, Fast Rendering, AFAP and Prepatcher in their existing relative order. Retain all existing options on those lines. A regenerated Mikohime profile may need the line restored.
4. For a launcher that actually uses **vmparams**, insert the same argument before `-classpath` on its existing argument line. If its JVM does not start in starsector-core, use paths relative to its actual working directory, or quote the entire argument with absolute paths. Use just one launch configuration per run.
5. Launch normally, then inspect the newest `parallel-sector/<UTC timestamp>-<pid>/agent.log` under the JVM working directory. Look for the correct engine version, modes and positive Verified entries for the modules in use. Some targets first load when entering a campaign or battle. Unknown or already loaded classes may remain untouched.

For the tested 330-mod campaign configuration, copy both ParallelSector.jar and paced.properties from dist and use this single argument.

```text
-javaagent:ParallelSector.jar=paced.properties
```

This selects the campaign, market and mod optimizations and an adaptive one-millisecond wait in Fast Rendering. Active waiting can use additional power. The guard is limited to 20 one-millisecond requests per second on the limiter thread and only engages after repeated late sleeps. The higher-budget fast.properties gave inconsistent results and is experimental. For the same optimizations with the wait guard off use next.properties. Use next-shadow.properties on a copy of the save to check the pack-specific results first.

For the conservative default with weather and system names only, use this argument with the supplied default properties or no default file.

```text
-javaagent:ParallelSector.jar
```

For a compatibility check of the engine modules with a disposable save, use the validation profile.

```text
-javaagent:ParallelSector.jar=validate.properties
```

After a normal exit, check log counts for actual coverage and zero mismatches. Validation does extra work and keeps original game results. For the optional Roider and AoTD integrations, first test mod-shadow.properties using a copy of the save. Check for nonzero fleet, view, market and demand comparisons and zero mismatches. Then use the following argument for the experiment.

```text
-javaagent:ParallelSector.jar=mod-experiment.properties
```

| Configuration | Behavior |
| --- | --- |
| ParallelSector.properties or campaign.properties | Campaign default. Ordered system name reuse and asynchronous weather, no JFR. |
| profile.properties | Profiling baseline, no simulation optimizations |
| validate.properties | JFR plus shadow comparisons for four engine modules |
| measured.properties | Same probes as profile.properties plus campaign defaults. Combat changes off. |
| fast.properties | Experimental full pack plus adaptive one-millisecond waits with a 60 ms budget per second. |
| paced.properties | Full pack plus adaptive one-millisecond waits with a 20 ms budget per second. |
| fleet.properties | Experimental paced profile with one additional worker for tactical distance and visibility candidates. |
| fleet-shadow.properties | Same scan, with the engine calculating every result and reporting bit comparisons at shutdown. |
| next.properties | RC10 pack candidate with the three additional campaign paths, market lists, Roider and AoTD. |
| next-shadow.properties | Compare text caches, fleet, market and demand results. Orbit calls run once through the new dispatch. |
| previous.properties | Archived campaign settings for the 0.3.0 comparison. The settings alone do not change the JAR version. |
| mod-shadow.properties | Check campaign calculations, Roider and AoTD against original results, no JFR |
| mod-experiment.properties | Campaign default plus compact market snapshots, fleet selection, fleet views and the AoTD empty-source shortcut |
| optimized.properties or ahead.properties | Explicit campaign lookahead profiles. Both leave combat unchanged. |
| ahead-validate.properties | Check weather lookahead with one worker and validate name reuse without JFR |
| systems.properties | Only the campaign system-name cache |
| serial.properties | Only single-thread weather |
| parallel.properties | Only weather with thresholded workers |
| grid.properties | Only compact combat query storage |
| angles.properties | Only bounded angle arithmetic |

The file after `=` replaces the default file. It is UTF-8 Java properties. A missing explicit file causes startup to skip the agent. With no explicit argument and no default file, the JAR uses the campaign default. A wrong JAR path can prevent the JVM from starting. Use forward slashes or double backslashes inside a properties file. The following table describes omitted keys in a custom file. Include profile=false to avoid recording.

| Setting | Values and defaults |
| --- | --- |
| profile, scripts, queries | true or false. Default true. scripts and queries only operate with profile. |
| output | Relative to working directory or absolute. Default parallel-sector. |
| recordingMiB | 16–4096. Default 256 per session. Older chunks can roll out. Separate sessions accumulate on disk. |
| weather | off, validate, serial or parallel. Default off. |
| workers | auto, 0 for no workers or 1–64. Auto enables one weather worker on machines with at least four logical CPUs. An enabled fleet module has one additional daemon when this value resolves to at least one. |
| fleetSearch | off (default), validate or parallel. Only the tactical campaign scan is eligible. |
| fleetMin | 2–1024. Default 16. Fleet lists outside the configured minimum and fixed maximum run in the engine. |
| parallelMinCells | Positive integer. Default 1048576. Used for synchronous parallel batches only. |
| weatherLookahead | true or false. Omitted in custom files means false. Enabled in the shipped default. Requires parallel or validate weather and at least one worker for work to run. |
| relationKeys | off, validate or cache. Default off. Reuse immutable lookup keys for faction relationships. |
| systemIds | off, validate or cache. Default off. Reuse lowercase conversion for system IDs. |
| entityDispatch | true or false. Default false. Use typed orbit calls with a fallback for custom orbits. |
| framePacing | true or false. Default false. Bounded active waiting after repeated late 1 ms sleeps. Applies to the Fast Rendering limiter across game modes. |
| pacingBudgetMs | 1–64. Default 20. Maximum one-millisecond active waits per second per limiter thread. |
| marketLists | off, validate or compact. Default off. Reuse the private key snapshot in Market.getAllCommodities. |
| grid | off, validate or compact. Default off. |
| angles | off, validate or fast. Default off. |
| systems | off, validate or cache. Default off. |
| roider | off, validate or select. Default off. Requires exact Roider Union class bytes. |
| fleetViews | off, validate or live. Requires roider. Use validate with roider=validate. Default off. |
| demandSources | off, validate or view. Default off. Targets the installed AoTD scheduler fork. |

## Try the tactical worker

Copy the 0.5.0 JAR and the two fleet profiles from dist. Select one agent argument at a time. Start with `-javaagent:ParallelSector.jar=fleet-shadow.properties` on a copy of your campaign. Look for `Verified com/fs/starfarer/campaign/ai/TacticalModule` and `Verified com/fs/starfarer/campaign/BaseCampaignEntity`. On normal exit the final Fleet search line should have positive checked and accepted counts and zero mismatches. With `-javaagent:ParallelSector.jar=fleet.properties`, hits count distances consumed directly and checked is zero by design. Returning to paced.properties disables the new module.

The worker uses primitive position snapshots. It can supply center distances and a prediction for the first visibility gate. The game still calls its live sensor rules, selects targets and applies effects in order. See [worker details and results](docs/FLEET.md).

## Read a profile

Start with `-javaagent:ParallelSector.jar=profile.properties`. Exit normally to finalize session.jfr. From starsector-core in PowerShell use the following.

```powershell
$java = '..\jdk-28+29\bin\java.exe'
$recording = Get-ChildItem .\parallel-sector\*\session.jfr |
    Where-Object Length -gt 0 | Sort-Object LastWriteTime -Descending | Select-Object -First 1
& $java -jar .\ParallelSector.jar $recording.FullName
# Optional window from 120 through 180 seconds of the retained trace
& $java -jar .\ParallelSector.jar $recording.FullName 120 180
```

For a live checkpoint use the matching JDK's `jcmd <game-pid> JFR.dump name=ParallelSector filename=checkpoint.jfr`. The agent never attaches itself to another process. The JAR can read the checkpoint or a completed recording without a game classpath. Flight recordings can contain paths, JVM arguments, stack traces and environment information. Keep raw traces local unless reviewed. JDK Mission Control can inspect the same events in more detail.

To find individual stalls, run `java tools/SlowFrames.java <recording> CampaignState` from the project root with the Java 28 JDK. Replace CampaignState with CombatState for battles. Optionally supply start and end seconds after the state name. The output is a CSV of the ten longest intervals with inclusive phase times. Use the interval end time and duration to zoom into a stall with the JAR's report command.

For a breakdown below a particular method, run `java tools/Callers.java <recording> com.fs.starfarer.campaign.econ.Economy.advance <start_seconds> <end_seconds>`. It counts sampled methods beneath the specified stack frame. A sample can include several nested methods. Truncated stacks can omit the parent. These counts are useful for finding hot paths and should not be added up as execution times.

## Remove

Close the game. Remove only the Parallel Sector argument from the active launch file or restore the saved configuration. Remove its JAR and profiles if desired. Logs and recordings can be archived independently. No save conversion is required for Parallel Sector. Leave other agents in place, especially the Prepatcher Zstandard support required by the saves on this installation.

## Build

From the project root, using the bundled JDK on Windows, run

```powershell
& 'D:\Starsector\Starsector\jdk-28+29\bin\java.exe' Build.java
```

On Linux use `"$JAVA_HOME/bin/java" Build.java` with JDK 28. No game downloads, Maven, Gradle, ASM exports or network access are needed. The build creates a JAR and profiles under dist. All agent source is under src. Build.java sorts entries and fixes their timestamps. Identical inputs and compiler builds should yield identical bytes. Run `python tools/package.py` to produce the source and binary ZIP plus SHA256SUMS.txt under dist. The engine and mod files are never packaged.

## Repeat the tests

The integration runner uses a user-owned game installation. The Windows launcher test needs PowerShell 7 on PATH. Python 3.10+ is sufficient for the runner. Optional grids.py uses Python 3.14+ for Zstandard. The runner leaves private traces and local test copies under work/verify-* and never writes to the installation. The --chain option is specific to the tested Windows folder names.

```powershell
$game = 'D:\Starsector\Starsector'
python tools/audit.py $game
python tools/grids.py "$game\saves"
python tools/verify.py $game --grids work/grids --chain --pack --campaign-benchmark --lookup-benchmark --mod-benchmark --steps 5000
```

Omit --grids for synthetic inputs only. Use --jdk to specify another JDK root. Omit --pack and --mod-benchmark when the exact Roider, AoTD and Ashlib folders are absent. The --steps setting controls weather lifecycle test length, including each chain run. The runner intentionally injects failures in **Safety** only. A mismatch there is expected. It rejects unexpected validation discrepancies in the ordinary tests. The isolated dispatch fixture provides a clock, UI proxy and a constructor-free test entity because normal faction construction needs the complete game. None of that fixture code is in the production JAR.

The separate live benchmark source in tools/live is for a disposable, windowed workspace game copy only. It selects a test encounter or loads a copied save and exits that test JVM automatically. Never add Scenario.jar to a normal game profile. See the [live protocol](tools/live/README.md).
