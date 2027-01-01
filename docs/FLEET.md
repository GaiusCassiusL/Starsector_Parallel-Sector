# Tactical fleet search in Parallel Sector 0.5.0

## What keeps one core busy

The campaign advances through a sequence of operations that share mutable entities, markets, scripts and AI state. Another CPU can finish pure calculations early. The next campaign frame still depends on the caller completing that sequence. Sending the entire fleet iterator to a pool would expose callbacks to concurrent changes and could alter the order of targeting decisions and random draws.

I recorded the 0.4.0 paced configuration with instrumentation on the copied normal-speed campaign. In a 75.04-second Windows process sample, the JVM used 125.98 CPU seconds, equivalent to 1.68 logical CPUs. The main thread alone used 72.84 seconds, or 97.1% of a core. The existing Parallel Sector weather worker used 0.094 CPU seconds. The operating system can move these threads between cores.

| Instrumented 120-second window | Mean per interval |
| --- | ---: |
| Wall time | 8.672 ms |
| Main thread CPU | 8.395 ms |
| Campaign advance | 7.443 ms |
| Script callbacks | 2.370 ms |
| Location updates | 2.277 ms |
| Rendering | 1.032 ms |
| Economy | 0.481 ms |
| Fleet AI | 0.209 ms |
| Weather | 0.035 ms |

The measurements include nested calls. They cannot be added. The profiler observed 13,838 intervals and 263,496 tactical visibility calls, about 19 per interval. The 16 intervals over 50 ms averaged 128.55 ms, including 67.82 ms in economy work and 37.93 ms in scripts. A fleet-distance worker addresses a fraction of ordinary fleet AI work. It has little opportunity to address the longest stalls. The profiled run included millions of timed callback invocations. Its 115.32 FPS is a diagnostic result. The separate, lightly instrumented tests below are the FPS comparison.

## What the new worker does

1. At the original tactical fleet-list lookup the caller copies the observer's coordinates and up to 1,024 fleet positions. Lists smaller than fleetMin, unsupported objects, a second caller or an unfinished previous job take the original path.
2. PS-fleet-1 calculates each float center distance, predicts a clamped edge distance and predicts whether that distance exceeds the first detection threshold. Reusable numerical hints come from the last observed radius sum and range at each list position. They never establish identity or determine a live rule.
3. The game still iterates in its original order. The worker cannot access a game object. A result is eligible only when the actual position operands agree. A bounded forward search handles skipped entries. Duplicate positions have identical distance math. Moved fleets, changed ranges and missed deadlines can only reduce coverage.
4. In fleet-shadow.properties the engine supplies every distance. The agent checks the float bits and disables the module on the first disagreement. In fleet.properties a ready distance replaces the pure square-root calculation. In both modes the game still calculates the live radius, range and first comparison. Only an identical gate result counts. All subsequent visibility logic, callbacks and state changes stay on the caller.

### Reading the counters

The final Fleet search log line covers the entire JVM. Submitted counts batches, and pairs counts snapshot slots including the observer and fleets that may never reach the distance call. Hits counts matched distances available at the call site, late counts coordinate matches that were still in flight, and stale counts unusable operands or a missed slot. Checked counts comparisons with the engine in validation mode. Accepted counts independently verified first-gate predictions and excluded counts how many of those exceeded the live threshold. A distance can arrive too late for substitution and still be ready by the gate. WorkerNs is elapsed time inside the numerical kernel, excluding scheduling, snapshot and validation costs. It is neither saved main-thread time nor a CPU counter.

## Live comparison

The primary comparison uses two matched pairs in opposite order. Each test launched a fresh JVM on Windows with the same copied 330-mod Nexerelin save, unaccelerated campaign, 1280 × 800, VSync off and a 240 FPS limit. The test counts game loop intervals. It measures neither displayed frames nor GPU time. JFR and shadow checks were off. The control was the archived 0.4.0 paced JAR. The candidate used 0.5.0 with fleet.properties. Both use the 20 ms limiter budget. The [audit](results/FleetAudit.csv) records the JAR, profile, harness and frame file digests.

| Seconds 10–130 | 0.4.0 paced | 0.5.0 fleet |
| --- | ---: | ---: |
| First pair, FPS | 183.79 | 187.85 |
| Second pair, FPS | 186.01 | 178.08 |
| Average FPS | 184.90 | 182.97 |
| 1% low FPS | 33.47 | 33.94 |
| 0.1% low FPS | 9.24 | 8.97 |
| Mean interval, ms | 5.409 | 5.469 |
| Main thread CPU, ms per interval | 5.094 | 5.298 |
| 99th percentile, ms | 18.20 | 15.70 |

The primary mean fell by 1.04%. The [70–130 second window](results/FleetWarm.csv) instead averaged 187.72 versus 194.84 FPS. The [10–135 second window](results/FleetExtended.csv) averaged 185.87 versus 183.76 FPS. The direction changes with the window and the pairs disagree. The worker has no demonstrated FPS advantage here. Keep paced.properties for routine play. Large individual stalls still reached 871–1,034 ms. Lows here invert the mean interval of the slowest fraction of each run. Summary rows average the per-run figures with equal weight.

## Whole profile compared with no Parallel Sector

The last three runs were O1, B3, O2. The copied installation kept the rest of its agents and settings. O1 and O2 omitted Parallel Sector. The two controls averaged 163.57 FPS, with a 36.93 FPS 1% low. Between them B3 used 0.5.0 fleet and averaged 179.63 FPS (+9.81%), with a 30.84 FPS 1% low. Main-thread CPU time fell from 6.019 to 5.148 ms per interval. The longest frame in B3 lasted 1,055 ms. Changing the end of the measurement window from 130 to 135 seconds included a long stall in each control and reduced the 1% low difference to 31.08 versus 31.32 FPS.

The [interactive report](results/FleetFPS.html) and [raw aggregates](results/FleetFPS.csv) cover all seven runs. Across all three B trials, 0.5.0 averaged 181.85 FPS (+11.18% against O1 and O2) and the 1% low averaged 32.91 FPS. Those figures include the previous pack optimizations. The four-run comparison above is the direct check of what the worker adds. Samples were unpaused and the campaign clock advanced throughout the measured windows. One unrelated texture transformation rolled back at startup with and without Parallel Sector. No tactical or visibility transformation rolled back. The tested scenario and instrumentation differ from a user's regular session, so an observed 120 FPS in another environment is not the control.

## Worker coverage

In the separate 110-second shadow session all 28,403 available distances agreed bit for bit with the original. Of the coordinate matches, 105,964 arrived too late to substitute a distance. The worker also matched 792 complete gate predictions, 390 outside the range. The kernel spent 5.28 ms in total across 6,871 batches. In the two primary live runs the new path supplied 65,077 distances and 2,038 verified gates. Many small lists went directly to the engine. The two live runs spent 14.01 ms combined inside the worker kernel. This represents very little parallel work relative to the duration of play.

Across all three live trials the worker supplied 101,142 distances. A further 413,485 coordinate matches arrived late, for a 19.65% on-time share. The main thread always continued without waiting. The campaign usually has only a few dozen fleets in the local list. Moving the snapshot earlier would require inspecting more internal state for a very small numerical kernel.

The [shutdown totals](results/FleetWorker.csv) cover the full runs. Validation checks only hits. Parallel mode uses the verified formula without repeating the original distance call. Matching results do not establish equivalence for every save or mod combination. The updated worker has no new live combat, Linux, Steam Deck or long-duration testing.

See the [bytecode map](ENGINE.md), [safety details](ARCHITECTURE.md), [test coverage](COMPATIBILITY.md) and [benchmark directions](../tools/live/README.md).
