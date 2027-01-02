# Parallel Sector 0.8.0

Parallel Sector is a Java 28 performance agent for Starsector 0.98.5a-RC10 on Windows 11. It moves selected calculations to background workers while the game thread handles simulation updates, mod callbacks and rendering.

**[Download Parallel Sector 0.8.0 for players](https://github.com/GaiusCassiusL/Starsector_Parallel-Sector/releases/download/v0.8.0/ParallelSector-0.8.0-player.zip)** · [Installation instructions](#install-on-this-windows-setup)

The player ZIP contains `ParallelSector.jar` and `adaptive.properties`. The [full ZIP](https://github.com/GaiusCassiusL/Starsector_Parallel-Sector/releases/download/v0.8.0/ParallelSector-0.8.0.zip) includes the same two files under `dist`, plus alternate profiles, source, tests and benchmark results.

## How it works

```mermaid
flowchart LR
    accTitle: How Parallel Sector uses campaign workers
    accDescr: The game thread copies numeric inputs and keeps running. When it needs a result, it uses the worker's answer only if it is ready and the inputs still match. Otherwise it calculates the answer itself.
    A["Game thread<br/>copies inputs"] --> B["Game thread<br/>keeps running"]
    A --> C["Fleet worker<br/>calculates<br/>distances"]
    A --> G["Orbit worker<br/>predicts speed<br/>and direction"]
    B --> D{"Result ready<br/>and inputs<br/>still match?"}
    C -.-> D
    G -.-> D
    D -->|Yes| E["Use result"]
    D -->|No| F["Game thread<br/>calculates"]
    F --> E
    classDef worker fill:#12483f,stroke:#6fe1c1,color:#ffffff
    classDef local fill:#543618,stroke:#efbd82,color:#ffffff
    class C,G worker
    class F local
```

In the campaign, the fleet and orbit workers can run independently. If a fleet moves after its position was copied, the game thread recalculates the distance without waiting.

## Performance

**Normal-speed campaign on the 330-mod Windows test setup** averaged **187.4 FPS** with 0.8.0 Adaptive, **176.8 FPS** without Parallel Sector and **168.4 FPS** with 0.7.0 Adaptive. The 0.8.0 mean 1% low was **33.4 FPS**, and main-thread CPU time averaged **5.22 ms per frame**. These results come from three, two and five launches respectively. One 0.7.0 run fell to 122.1 FPS. Excluding that run puts 0.7.0 at 180.0 FPS.

The 0.8.0 averages for dense fleets and combat were slightly lower than 0.7.0. Combat's 1% low improved. The game still has long economy stalls and can saturate its main thread. These measurements are specific to one machine and save.

[0.8.0 results](docs/RELEASE8.md) · [Interactive comparison](docs/results/Release8FPS.html) · [0.7.0 results](docs/RELEASE7.md) · [Scheduling and safety](docs/SCHEDULING.md) · [Install](#install-on-this-windows-setup)

## Four- and eight-core CPUs

Leave `workers=auto` in the Adaptive profile. The same download works on both. With Windows CPU detection, the agent counts physical cores, so a four-core CPU with eight hardware threads uses the first row.

| Physical cores | Weather workers | Minimum fleets per batch | Minimum combat bodies per batch |
| --- | ---: | ---: | ---: |
| 4 | 1 | 32 | 96 |
| 8, with at least four in the fastest class | 1 | 16 | 32 |
| 8, with fewer than four in the fastest class | 1 | 32 | 96 |

Larger thresholds on smaller CPUs keep short jobs on the game thread. The fleet, orbit, market, combat and projectile workers sleep between jobs. Windows schedules these threads across available cores. These choices have automated tests. The live FPS measurements above are from a 24-core CPU.

Check the `Scheduling Plan` line in the launch log to see what the agent detected. If Windows CPU information is unavailable, the agent estimates one physical core per two logical CPUs, rounding up. It disables workers below three usable cores or four logical CPUs.

## Install on this Windows setup

1. Close Starsector. Keep a copy of the launch configuration you actually use. The game root on the tested machine is `D:\Starsector\Starsector`. The working directory for the game JVM is `starsector-core`.
2. Extract the player ZIP into `starsector-core`. From the full archive, copy only `dist/ParallelSector.jar` and one chosen properties file to `starsector-core`. Keep the filenames intact. Use the actual Java 28 installation. The system Java on PATH here was Java 8.
3. For the active Mikohime launcher, edit **Miko_Simple.txt** at the game root. Put one agent argument immediately before the StarsectorPrepatcher agent, after AFAP. Keep logging, FR Resource Cache, Fast Rendering, AFAP and Prepatcher in their existing relative order. Retain all existing options on those lines. A regenerated Mikohime profile may need the line restored.
4. For a launcher that actually uses **vmparams**, insert the same argument before `-classpath` on its existing argument line. If its JVM does not start in starsector-core, use paths relative to its actual working directory, or quote the entire argument with absolute paths. Use just one launch configuration per run.
5. Launch normally, then inspect the newest `parallel-sector/<UTC timestamp>-<pid>/agent.log` under the JVM working directory. Look for the correct engine version, modes and positive Verified entries for the modules in use. Some targets first load when entering a campaign or battle. Unknown or already loaded classes may remain untouched.

For the player ZIP use this single argument.

```text
-javaagent:ParallelSector.jar=adaptive.properties
```

Adaptive combines the campaign and compact combat settings with the new scheduling, proximity, market and projectile paths. For validation with the full archive, use `adaptive-shadow.properties` on a copied save, review the validation log, then use `adaptive.properties` for timing. A shadow profile measures agreement and carries extra overhead. Use `combined.properties` from the full archive for the previous Balanced plus compact grid configuration.

| What to read | Contents |
| --- | --- |
| [Earlier releases](docs/PREVIOUS.md) | Historical results for 0.4.0 through 0.6.0 |
| [Benchmarks](docs/BENCHMARKS.md) | Live timings, replay measurements, costs and limits |
| [Engine map](docs/ENGINE.md) | Verified call sites, obfuscated names and candidate workloads |
| [Architecture](docs/ARCHITECTURE.md) | Algorithms, worker isolation, fallback paths and metric definitions |
| [Compatibility](docs/COMPATIBILITY.md) | Tested configurations, validation matrix and known issues |
| [Changelog](CHANGELOG.md) | Changes in this build |

## Alternative profiles

For the earlier full-pack configuration with the standard grid iterator, use the following argument.

```text
-javaagent:ParallelSector.jar=balanced.properties
```

This profile enables the campaign, market and pack optimizations, the orbit and combat workers, and a high-resolution Windows frame timer. It leaves tactical prediction and the compact combat iterator off. Run balanced-shadow.properties first on a copy to check the pinned hooks. Check the log for the version and nonzero validation counts. See the worker checks below.

For just the tested limiter improvement, use `-javaagent:ParallelSector.jar=timer.properties`. The 0.7.0 modded battle measurements use `-javaagent:ParallelSector.jar=sweep.properties`. The earlier 0.6.0 reduced battle comparison used `combat.properties`. These are standalone profiles in the full ZIP. Use one argument per launch.

The prior paced.properties settings remain available with adaptive one-millisecond waits, which can increase power use. The fast.properties experiment allows more active waiting and gave inconsistent results. Select next.properties for the earlier pack optimizations without frame pacing.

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
| combined.properties | Balanced with the compact grid iterator enabled. |
| adaptive.properties | Player ZIP configuration. Combined plus CPU detection, adaptive scheduling, fleet list reuse, tactical and market workers, and projectile sweeps. |
| adaptive-shadow.properties | Validation for Adaptive. Compares the numerical jobs and compact iterator against RC10. |
| sweep.properties | Combat, compact grid, projectile sweeps and CPU detection. Campaign features are off. |
| sweep-shadow.properties | Check projectile sweep bounds, body order, grid cells and iterator results. |
| balanced.properties | Paced pack with the Windows timer, memory and market shortcuts, orbit and combat workers. The compact combat iterator and tactical worker stay off. |
| balanced-shadow.properties | Test orbit, fleet, combat and pack predictions. Uses the new timer and memory paths. Run only on a copy. |
| combat.properties | Combat grid worker, compact iterator and Windows timer. Campaign optimizations are off. |
| timer.properties | Windows frame limiter only. No worker threads or gameplay changes. |
| combat-shadow.properties | Check combat cell bounds and iterator results while retaining the original results. |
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
| workers | auto, 0 or 1–64. Sets the weather worker count. A positive count also permits dedicated workers for enabled modules. Zero disables all workers. Without adaptive scheduling, auto selects one weather worker at four or more logical CPUs. |
| adaptiveScheduling | true or false. With auto, select thresholds by CPU topology. At 12 or more usable cores with at least six in the fastest class, allow two weather workers. Enabled in Adaptive and Sweep. |
| orbitBatch, combatBatch | off (default), validate or parallel. Compute orbit directions or combat grid bounds on separate numerical workers. |
| campaignLoops | true or false. Default false. Reduce repeated Memory.getString lookups and size the HullVariantSpec.getAllMods result list. |
| fastDemand | true or false. Default false. Read the initialized demand map directly in the pinned demandSources adapter. |
| preciseTimer | true or false. Default false. Use a high-resolution Windows wait for the framePacing hook. Requires native access. Falls back to the adaptive wait when unavailable. |
| fleetSearch | off (default), validate or parallel. Only the tactical campaign scan is eligible. |
| fleetMin | 2–1024. Default 16, or 16–32 with automatic scheduling. An explicit value overrides the automatic minimum. Lists outside the supported range stay on the game thread. |
| proximityBatch | off, validate or parallel. Uses the tactical worker's distances. When enabled its mode must match fleetSearch. |
| marketBatch | off, validate or parallel. Process a completed portion of the commodity reach calculation on a worker. |
| projectileSweeps | true or false. Requires combatBatch in validate or parallel mode. Predict projectile grid bounds. |
| fleetBuffers | true or false. Requires campaignLoops. Reuse private fleet buffers. |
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

## Check worker results

Run `adaptive-shadow.properties` on a copied campaign or `sweep-shadow.properties` in a separate battle. On normal exit check the agent log for positive comparison counts and zero mismatches in the exercised paths. In combat, the grid comparison total includes both ordinary bodies and projectile sweeps. Live profiles use predictions directly and report zero checks. Late results or changed inputs return to the engine calculation. See [scheduling and safety](docs/SCHEDULING.md).

The optional high-resolution wait uses the JDK foreign function API. The tested launcher already grants native access. Without it the agent can still use the adaptive limiter. Remove preciseTimer or set it to false to use just the older adaptive path. Disable framePacing to leave all limiter calls alone.

## Test the tactical worker in isolation

Copy the 0.8.0 JAR and the two fleet profiles from dist. Select one agent argument at a time. Start with `-javaagent:ParallelSector.jar=fleet-shadow.properties` on a copy of your campaign. Look for `Verified com/fs/starfarer/campaign/ai/TacticalModule` and `Verified com/fs/starfarer/campaign/BaseCampaignEntity`. On normal exit the final Fleet search line should have positive checked and accepted counts and zero mismatches. With `-javaagent:ParallelSector.jar=fleet.properties`, hits count distances consumed directly and checked is zero by design. Returning to paced.properties disables the new module.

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

Omit --grids for synthetic inputs only. Use --jdk to specify another JDK root. Omit --pack and --mod-benchmark when the exact Roider, AoTD and Ashlib folders are absent. The --steps setting controls weather lifecycle test length, including each chain run. The runner intentionally injects failures in the **Safety** and **FleetSafety** fixtures. A mismatch there is expected. It rejects unexpected validation discrepancies in the ordinary tests. The isolated dispatch fixture provides a clock, UI proxy and a constructor-free test entity because normal faction construction needs the complete game. None of that fixture code is in the production JAR.

The separate live benchmark source in tools/live is for a disposable, windowed workspace game copy only. It selects a test encounter or loads a copied save and exits that test JVM automatically. Never add Scenario.jar to a normal game profile. See the [live protocol](tools/live/README.md).
