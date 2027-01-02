# Parallel Sector 0.6.0

This release tests which calculations can leave Starsector's main thread while preserving the order of decisions and simulation updates. The two new numerical workers have separate bounded input buffers. Each daemon parks while idle. It can finish an old batch while the game falls back to its own calculation. Neither worker receives a list, grid, entity, class loader or callback from the game.

## Normal-speed campaign results

[Interactive campaign report](results/BalancedFPS.html) · [Direct measurements](results/BalancedFPS.csv) · [Audit](results/BalancedAudit.csv) · [Reproduction](../tools/live/README.md)

Each comparison used a new Java 28 JVM on Windows, the same RC10 campaign save with 330 enabled mods including Nexerelin, the same agents apart from Parallel Sector, 1280 × 800, VSync off and a 240 FPS cap. The game ran at ordinary speed. A small independent harness measured intervals between consecutive pre-render markers, including long frames. These are game-loop measurements. The monitor's actual presentation times were not measured. Shadow comparisons and profiling were off. Absolute rates can differ from the roughly 120 FPS reported in regular play.

The primary window was seconds 10–130 of each 140-second session. Results below are arithmetic means of per-run statistics. The 1% and 0.1% lows invert the average duration of the respective slowest frames. CPU is main-thread time per frame.

| Campaign profile | Runs | Mean FPS | 1% low | 0.1% low | p99 frame | Main CPU per frame |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| No Parallel Sector | 2 | 157.49 | 34.93 | 12.31 | 17.01 ms | 6.23 ms |
| 0.5.0 paced | 2 | 164.49 | 34.12 | 11.35 | 17.06 ms | 5.99 ms |
| 0.6.0 balanced | 3 | 177.41 | 33.24 | 8.74 | 15.55 ms | 5.54 ms |

The two opposing pairs A1/B7 and B8/A2 averaged 176.16 FPS with balanced against 164.49 with the archived paced JAR, a 7.10% gain. The separate B9 run averaged 179.90 FPS, between no-agent runs of 158.04 and 156.95 FPS in launch order. All three balanced runs averaged 12.64% above the no-agent mean. These are small samples on one machine. The measurements do not isolate individual campaign optimizations.

### Stalls and sensitivity to the measurement window

The primary 1% low fell by 1.69 FPS relative to no agent. The 0.1% low also fell. [The longest intervals](results/BalancedStalls.csv) in the balanced runs were 903–954 ms, ending between seconds 128.49 and 129.04. The main thread consumed about 891–953 ms during those intervals. CPU accounting uses coarse operating system ticks, so a short excess over elapsed time is possible. The largest individual logged GC pause in any primary window was under 0.33 ms. This points to work on the main thread during these stalls. The counters do not identify a single responsible method.

The same pattern of two intervals over half a second appears in [all seven runs through second 135](results/BalancedExtendedStalls.csv). In the four controls the larger interval ended at 130.05–130.72 seconds, just after the primary cutoff. The [extended window](results/BalancedExtended.csv) gave 178.00 FPS and a 33.67 FPS 1% low for balanced, 163.58 and 29.36 for paced, and 156.74 and 30.25 without Parallel Sector. The [last minute of the primary window](results/BalancedWarm.csv) gave 193.10 FPS with balanced and a 30.93 FPS 1% low. The improvement in average FPS persisted across windows. The lows depend heavily on the cutoff. There is no reliable campaign stall fix in this release.

The campaign missed the goals of 200 average FPS, 50 FPS for the 1% low and under 4.5 ms of main CPU per frame. Both new numerical workers exceeded 80% readiness in their respective direct workloads. Orbit reuse averaged over 99% of probes. Combat reuse was 67–68% because matching inputs are also required. The optional tactical worker and existing weather lookahead were less effective. During the three direct campaign sessions, weather recorded 244 hits for 5,376 submissions.

## Battle results

[Interactive battle report](results/CombatFPS.html) · [Direct measurements](results/CombatBatchFPS.csv) · [Audit](results/CombatAudit.csv)

| Battle profile | Mean FPS | 1% low | 0.1% low | p99 frame | Main CPU per frame |
| --- | ---: | ---: | ---: | ---: | ---: |
| No Parallel Sector | 150.41 | 49.53 | 33.67 | 17.68 ms | 2.98 ms |
| 0.6.0 combat | 235.99 | 129.05 | 51.22 | 5.75 ms | 2.45 ms |

Across two 60-second windows per configuration the combat profile increased average FPS by 56.9%. Intervals longer than 16.67 ms fell from 240 to 11 in total. One candidate interval took 65.94 ms. The trial included projectile traffic, target candidates and fighters. The 240 FPS limit was unchanged. This comparison covers a scripted deployment of 15 ships per side without gameplay mods. The two simulations diverge during play, and headroom near the cap is limited.

In an [earlier timing experiment](results/CombatPilotFPS.csv) with a [different JAR](results/CombatPilotAudit.csv), the native timer handled just one-millisecond sleeps. That version increased average FPS from 135.56 to 192.66 but the 1% low fell from 56.43 to 48.92. Limiter bytecode showed it also requests longer waits. The release handles requests up to four milliseconds. In the two direct release runs it handled 25,902 waits, 16,182 of which were longer than one millisecond. None lasted more than six milliseconds. The two series have different controls and should not be pooled.

### Which change produced the combat gain?

The [timer-only comparison](results/TimerFPS.csv) used the [same JAR](results/TimerAudit.csv) with workers, combat hooks and game logic changes disabled in T1 and T2. T1 averaged 236.98 FPS and T2 averaged 238.71. A third run with the full combat profile between them averaged 236.88 FPS. The 1% lows were 121.75, 141.66 and 116.44 FPS respectively. The table also includes the previously reported A4 control for reference. It was run earlier and counts only once in the primary comparison.

The timer alone reproduced the average FPS gain. No independent throughput advantage from the grid worker was identifiable in this battle near the cap. Choose timer.properties for just the limiter improvement. The combat profile is useful for exercising the new multithreaded calculations.

In an additional [combat validation](results/CombatThreadAudit.csv) with a [51.02-second CPU sample](results/CombatCPU.csv), the JVM used 3.07 logical CPUs. The main thread used 29.58 CPU seconds and the combat worker used just 0.078 CPU seconds. It matched 7,247,087 ranges with zero mismatches during that session. The grid calculations account for a small part of total game work.

## What the workers actually did

The SHA-256 of the release JAR starts with `1bf0cd5a7750`. The two validation sessions below kept the engine's numeric results. The counters cover a whole JVM, including startup and menus. The performance comparisons use other sessions.

| Validation workload | Probes | Ready when requested | Matching inputs and results | Mismatches |
| --- | ---: | ---: | ---: | ---: |
| Campaign orbit directions | 75,868,122 | 99.96% | 75,539,713 (99.57%) | 0 |
| Campaign tactical distances | 175,958 | See below | 65,214 (37.06%) | 0 |
| Battle grid bounds | 9,999,076 | 93.25% | 7,140,336 (71.41%) | 0 |

[Worker counters](results/BatchWorkers.csv) · [Campaign audit](results/BalancedShadowAudit.csv) · [Battle audit](results/CombatShadowAudit.csv)

Completion alone cannot guarantee reuse. The combat worker finished before most queries but 2,184,009 probes had no matching geometry. Another 674,731 were late. Of the accepted ranges, 3,570,256 served queries and 3,570,080 served removals. The compact iterator also matched the order of all 6,109,887 candidate queries it checked. A probe is a request for cell bounds, not an independent projectile, target or collision.

The tactical scan can reject stale hints before it checks for completion. It had nine such rejections and 110,735 late results. Its usable share improved over the [earlier 19.65% measurement](FLEET.md), although this is a different session. It remains off in balanced.properties. Weather lookahead recorded 4,960 hits from 7,244 submissions. This separate algorithm may consume partial results over more than one frame.

The campaign validation also compared 7,600,164 demand-source lists, including 179 nonempty lists, 69,789 commodity lists containing 28,753,068 items and 15,691 weather updates. No reported check found a mismatch. The counts do not establish that the complete simulation or every mod is equivalent. Shadow checks increase frame time and can affect how often a worker is ready.

## CPU load

During a [101.05-second sample](results/BatchCPU.csv) of the campaign validation run, the JVM used 182.81 CPU seconds, equivalent to 1.81 logical CPUs. The main thread consumed 99.50 seconds, or 98.46% of a logical processor. The orbit, weather and tactical workers used about 1.22, 0.59 and 0.06 CPU seconds respectively. The JVM total includes rendering, compilation, garbage collection and other threads. The worker totals are small because they handle selected arithmetic. A high hit rate does not imply that most frame work ran in parallel.

The active bottleneck remains ordered simulation and callbacks on the main thread. For example, a single economy event scan in validation took 125 ms. Its callbacks can mutate markets. Moving it wholesale or spreading the updates across later frames could alter the simulation. The [previous CPU profile](FLEET.md) gives an independent phase breakdown.

## Campaign entities

On the tested RC10 build the campaign clock advances distant systems in sixty groups. A frame visits the active group and then advances the current location. A first prototype used the previous frame for every system. It matched just two of 53,132,245 probes in the initial shadow run. The new version indexes the distant history by the engine's own frame counter modulo 60. It keeps the local history separately.

After the engine converts the current step into days, Parallel Sector submits the last observed normalized angles and angular rates for the upcoming group. The worker predicts directions using the same float operations and Java trigonometric functions as the game. Each new group holds up to 16,384 numerical records. The combined job is also capped at 16,384. An idle batch may be skipped, and any overflow uses the game path. The worker uses 60 times the current days as an estimate for the distant step. Rounding can differ from converting 60 times the seconds. This is safe because the game still computes the actual angle and the exact float radians must match before either coordinate can be used.

The caller keeps the original vector allocation, mutable conversion factor, focus and entity callbacks, scaling, movement and angle normalization. Even two unrelated orbits with the same radians have the same direction. Shadow mode compares both raw float components and keeps the original vector contents. If any component differs, the module switches itself off for the session.

## Economy and memory

The recurring market scans in the 0.5.0 profile included substantial time in Parallel Sector's own demand-source adapter. The pinned superclass getter returns a private LinkedHashMap and allocates it lazily. With fastDemand enabled, a typed field handle reads the initialized map. An absent map still follows the original lazy initialization via the existing superclass method handle. The class, loader and map implementation restrictions remain in force. The shortcut applies only to empty input. Nonempty sources still use the original ordered snapshot. The validation path compares references with the original ordered list.

The scans also invoke live market, eligibility, price and event callbacks. Running them as independent tasks would expose mutable state and could change event ordering. They stay on the game thread. No market updates are delayed or dropped and no mod file is modified.

With campaignLoops enabled, the engine's Memory.getString uses one lookup on an exact LinkedHashMap. A private sentinel distinguishes an absent key from a present null, which still throws as in the engine. Custom maps retain containsKey followed by get. The engine's empty-memory update path is left intact. An earlier prototype added an extra return to Memory.advance and interfered with a downstream transformation. It was removed. HullVariantSpec.getAllMods sizes its fresh list from an exact LinkedHashSet when the size is small enough. All original specification lookups, ordering and missing-specification errors remain.

## Tactical worker

The earlier fleet search now tries to start immediately after its interval gate. A bounded table stores weak references to an observer and its previously seen ordinary fleet list. The main thread captures primitive coordinates before terrain and avoidance callbacks. At the actual repository lookup the list and observer must still match, or the ordinary submission path takes over. The range gate and the final position checks from [0.5.0](FLEET.md) still apply. The tactical option is independent of the orbital worker.

## Combat

The collision engine submits a batch after inserting objects into its temporary grid. Each record contains center position and rectangle dimensions for one object. A batch represents one set of grid offsets and cell size. During the projectile and ray pass the worker computes the four integer cell bounds and builds a bounded numeric lookup table. Its results can be used for subsequent removals and candidate queries, including projectiles and potential targets. Up to 8,192 rectangles are accepted per batch. Small jobs with fewer than 32 entries are skipped. Table collisions have a limit of twelve probes and a miss falls back to the engine.

The cell indices use the game's exact addition, subtraction, float division and integer truncation. Results require matching x, y, width, height, both grid offsets and cell size. Equal geometry can be reused across objects. New trajectories, a different sweep rectangle or a different grid can simply miss. The game still constructs its own iterators, runs flight and damage code, checks collisions, chooses targets and updates weapons. The separate compact grid iterator is selected only by profiles that request it. The worker never runs a ship AI callback, projectile script, renderer or random number generator.

## Publication and failure handling

An atomic slot publishes captured inputs to each worker. A volatile completion flag publishes the finished arrays back to the original producer. The producer does not reuse them until it observes completion. A second calling thread always takes the ordinary path. The worker never blocks a frame waiting for another job. Errors, late publication and stale operands fall back. The live path avoids recomputing a successful prediction. Validation mode performs both calculations and compares them. A zero validation count provides no evidence of correctness for that hook.

## Frame pacing

The optional preciseTimer path applies only to a request of one through four whole milliseconds from the already verified frame limiter. It requires framePacing, a 64-bit Windows JVM and native access for this agent. The game installation used for testing already enables native access. No change to system-wide timer resolution, affinity, priority, frame cap or simulation speed is made.

The helper uses the JDK foreign function API with the local Windows kernel32 library. It creates a high-resolution timer, requests a relative wait equal to the requested delay, waits with a timeout, and closes the handle in a finally block. A short final deadline check preserves the requested minimum. Interrupted calls still signal InterruptedException, though a native wait can delay observation of an interrupt. If support is unavailable, the previous adaptive wait path remains available. On fallback only the one-millisecond request is eligible for active waiting. All other delays retain the original sleep call. OS scheduling can still overshoot the requested interval.
