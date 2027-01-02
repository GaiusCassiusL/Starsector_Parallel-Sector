# Performance and validation results

## Campaign and combat in 0.6.0

[Workloads, worker utilization and outcomes](BATCHES.md) · [Normal-speed campaign](results/BalancedFPS.html) · [Automated battle](results/CombatFPS.html) · [Reproduction](../tools/live/README.md)

The current measurements use separate sessions for shadow checks and direct timing. The archive retains results from older JARs under their original release headings. Compare only trials within a series.

## Tactical worker in 0.5.0

[CPU review, worker validation and campaign comparison](FLEET.md) compares the optional tactical path against the 0.4.0 paced profile. Earlier results below use their own controls.

[Final campaign chart](results/FinalFPS.html) · [Window data](results/FinalFPS.csv) · [Build audit](results/FinalBuilds.csv) · [Frame stalls](results/FinalStalls.csv) · [CPU benchmarks](KERNELS.md) · [Test protocol](../tools/live/README.md) · [Compatibility](COMPATIBILITY.md)

## Normal-speed campaign with 0.4.0

### Recommended release profile

**The release JAR with paced.properties averaged 184.09 FPS versus 171.99 without Parallel Sector (+7.04%).** Both agent runs exceeded both controls. Main-thread CPU time fell from 5.717 to 5.290 ms per frame (7.47%). This measures the combined profile on one copied 330-mod campaign, with the other installed agents retained.

| Chronological run | FPS, 10–130 s | 1% low | p99 ms | Maximum ms | Last minute FPS | 10–135 s FPS |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| O7, no Parallel Sector | 169.77 | 39.90 | 15.26 | 592.10 | 183.27 | 168.27 |
| P3, paced | 187.86 | 34.50 | 16.19 | 820.21 | 200.54 | 188.93 |
| P4, paced | 180.33 | 37.46 | 14.22 | 767.52 | 193.78 | 181.04 |
| O8, no Parallel Sector | 174.21 | 34.58 | 15.22 | 834.05 | 188.05 | 174.81 |

The [last minute](results/FinalLate.csv) averaged 197.16 versus 185.66 FPS (+6.19%). In the [extended window](results/FinalExtended.csv), the means were 184.98 versus 171.54 (+7.84%). The primary 1% low declined from 37.24 to 35.98 FPS. Extending the window by five seconds captured an additional 865 ms control frame and reversed this comparison, to 35.64 versus 33.64. P99 averaged 15.21 versus 15.24 ms in the primary window. This evidence supports an average FPS gain with remaining severe hitches. It does not establish a consistent improvement in the slowest frames.

Both P runs used the packaged JAR (SHA-256 beginning 860dd42cc440) and the same profile bytes. Frame pacing reported 1,126 active waits in P3 and 97 in P4 across their JVM lifetimes. All ten transformations were verified. The first control entered the engine's inactive-window sleep after loading. It resumed after the window was foregrounded, before the first campaign timestamp. This changed pre-test idle time. All four timed windows showed normal clock advancement and zero paused samples. Two pairs are a small sample and the game is not a deterministic replay. The benchmark used a reduced window size and no sound. It cannot turn a past 120 FPS observation into a prediction for another session.

The rest of this report retains the earlier comparisons including the unsuccessful higher budget. The 20 ms profile was selected after the development tests and checked again with the exact distribution. All summary figures use equal weight for each run within a mode.

[Interactive comparison](results/ReleaseFPS.html) · [Per-run and ten-second measurements](results/ReleaseFPS.csv) · [Build and frame hashes](results/ReleaseBuilds.csv) · [Stalls](results/ReleaseStalls.csv) · [Last minute](results/ReleaseLate.csv) · [Extended window](results/ReleaseExtended.csv)

### Experimental 60 ms budget

[Interactive comparison](results/FastFPS.html) · [Measurements](results/FastFPS.csv) · [Build audit](results/FastBuilds.csv) · [Stalls](results/FastStalls.csv) · [Last minute](results/FastLate.csv) · [Extended window](results/FastExtended.csv)

Launch order was H1, O5, O6, H2. The two runs with fast.properties used the final JAR. H1 averaged 193.59 FPS and H2 averaged 137.45 FPS. The no-agent controls averaged 176.16 and 175.18 FPS. Including both H runs gives 165.52 versus 175.67 FPS, a decrease of 5.78%. The first result did not repeat. The fast profile remains experimental.

H1 recorded 3,527 active waits and 68 ordinary waits over six milliseconds. H2 recorded only seven active waits and three late ordinary waits. H2 consumed 7.097 ms of main CPU per frame, up from 5.047 in H1. Peak post-GC heap in the measured window increased from 9,565 to 12,734 MiB. The maximum reported GC pause was below 0.36 ms in both runs. The logs do not identify the cause of the slowdown. The two long frames in H2 straddled the primary cutoff. Extending to second 135 includes a 1,219 ms interval and lowers that run's average to 136.76 FPS. No run or long frame was silently excluded.

### Fast Rendering with a 20 ms wait budget

[Interactive pacing chart](results/PacedFPS.html) · [Measurements](results/PacedFPS.csv) · [Build audit](results/PacedBuilds.csv) · [Stalls](results/PacedStalls.csv) · [Last minute](results/PacedLate.csv) · [Extended window](results/PacedExtended.csv)

The next series used the same direct harness, speed, slot and timing windows. Launch order was P1, N1, O3, O4, N2, P2. P and N used the same fixed-budget development JAR (3c29585e654a…). N enabled the pack optimizations. P added the optional Fast Rendering pacing guard with a 20 ms per-second ceiling. O omitted Parallel Sector. The final JAR exposes the wait budget as a property.

| Mode | Runs in FPS | Mean FPS | 1% low | p99 ms | Main CPU ms/frame | Last minute FPS |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| O | 174.79, 176.70 | 175.74 | 33.65 | 16.35 | 5.503 | 186.81 |
| N | 181.02, 172.04 | 176.53 | 33.26 | 19.03 | 5.046 | 176.33 |
| P | 182.28, 184.89 | 183.58 | 33.70 | 18.71 | 5.009 | 185.55 |

The 20 ms budget gained 4.46% over O and 3.99% over N on average. The final minute lagged O by 0.68%. P1 used 1,501 active waits and P2 used 1,645. Ordinary one-millisecond waits still ran more than five milliseconds late 568 and 634 times, respectively. These shutdown counters cover the whole JVM lifetime. The tests suggested checking a higher budget without changing the game's FPS limit.

### Direct results before investigating the frame limiter

| Mode | Two runs, FPS | Mean FPS | 1% low | p99 ms | Main CPU ms/frame | Last minute FPS | 10–135 s FPS |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| No Parallel Sector | 178.76, 169.21 | 173.98 | 35.34 | 15.02 | 5.637 | 187.65 | 174.42 |
| 0.3.0 campaign | 175.71, 177.54 | 176.63 | 34.86 | 16.37 | 5.431 | 187.27 | 177.27 |
| 0.4.0 pack candidate | 179.24, 177.87 | 178.55 | 34.22 | 18.49 | 5.221 | 184.73 | 179.39 |

The candidate's mean FPS was 2.63% higher than the no-agent control and 1.09% higher than 0.3.0. The difference between the two no-agent runs alone was 9.54 FPS. The candidate's final minute was slower than both controls, and its 1% low declined. Each run had two stalls over 500 ms. These measurements suggest a CPU saving with mixed frame pacing and substantial run-to-run variation. They do not establish that ordinary play will always run faster.

Each cell averages the two run statistics with equal weight. Launch order was A1, B1, O1, O2, B2, A2, with separate validation work between A1 and B1. The six successful runs matched on save time, initial fleet count, speed, effective arguments, harness hash and profile bytes within each mode. The first candidate JAR hash starts with 3817f2a8d152. The supplied 120 FPS reference comes from a different session and is not the denominator for these gains.

### Workload and controls

The pack now has 330 enabled mods. All direct trials used the same isolated RC10 campaign save, automatic unpause, normal speed, 1280×800, 240 FPS limit, VSync off, sound off, a fixed 16 GiB heap, Shenandoah and the installed Java 28 launcher chain, including Fast Rendering. Each trial started a new JVM. The harness timed consecutive game-loop markers at the same site for all profiles. The 120-second primary window uses interval ends from second 10 up to but excluding second 130. The final minute and a five-second extension check sensitivity to warmup and hitches. All stalls within each window count. A control from a different pack or an ordinary gameplay session is not interchangeable with these measurements.

* **O** omits Parallel Sector. It retains the timing harness and the existing agents.
* **A** uses the archived 0.3.0 campaign JAR and profile.
* **B** uses 0.4.0 with next.properties. The new text and orbit paths run alongside the prior campaign, Roider, market-list and AoTD optimizations.

The results describe this combination. They cannot assign a separate FPS gain to a single hook. Individual path timings use the separate [controlled benchmark](KERNELS.md). The test measures loop throughput, without measuring monitor presentation or input latency.

### Where the frame time went

An independent 0.3.0 measured-profile recording covered seconds 271.081 through 391.081 of its trace, starting ten seconds after the first campaign frame. It measured 158.09 loop FPS with a 6.325 ms mean interval and 6.242 ms on the main CPU thread. Inclusive campaign time averaged 5.348 ms and render submission 0.860 ms. Location and script work averaged 1.584 and 1.613 ms respectively inside campaign processing. Weather averaged 0.0235 ms. The inclusive times overlap and cannot all be added. Profiling changes performance, so this run is excluded from the direct comparison.

HotPaths.java groups JFR execution samples and sampled allocation weights by the first four application frames on the main thread. ObjectRepository.getList led application leaf samples at 388, including 226 from the Roider selector and 80 through the satellite checker. The sampled allocation weight for StarSystem.getId under ReachEconomy.updateLocationMap was about 378 MB. The two leading faction relationship paths together accounted for about 597 MB. These are sampling estimates over the whole window. They motivated the changes and do not measure bytes saved.

### Within-session comparison of the extra CPU optimizations

[All 20 windows](results/ReleaseCrossover.csv) come from a separate 230-second candidate run. After 25 seconds the harness alternated ten-second blocks in off/on/on/off order five times. Each sample uses the middle eight seconds. Weather, system names and compact commodity lists stayed enabled. The two new text caches, orbit dispatch, fleet selector and views, and AoTD demand-source helper switched together. Fallback periods still run the hooks. With those paths active the mean of window averages was 187.17 FPS versus 177.14 in fallback (+5.66%). Seven of ten paired differences were positive. The median paired change was +6.32%. Mean main-thread time was 5.264 versus 5.638 ms. Game clock progression was 8.476 versus 8.428 million units per second.

The first observer attempted to time the second Thread.sleep call in BaseGameState. Fast Rendering replaces both such calls, so the harness failed to attach its frame marker. That launch stayed at the title screen and produced no results. The corrected observer timed the original sleep in Fast Rendering's Sync.sync instead. Across the full ten active blocks, 97 one-millisecond requests took 844.72 ms in total. Of these, 64 finished more than five milliseconds late. Across ten fallback blocks, 23 such requests took 188.10 ms and 13 finished more than five milliseconds late. Zero-duration calls never exceeded five milliseconds. These measurements establish oversleep in this session. They do not identify the cause of every slow frame in another run.

### Validation on the 330-mod pack

A 155-second normal-speed run using next-shadow.properties (24,859 frames) verified all nine target transformations. Zero mismatches were reported for the following comparisons.

| Path | Checks | Detail |
| --- | ---: | --- |
| Faction keys | 21,241,749 | 14,694,907 hits |
| System IDs | 12,553,574 | Repeated conversion on hits |
| System names | 85,121,658 | 85,106,033 hits |
| Weather | 18,342 | 187,227,156 cells, zero fallback |
| Market lists | 68,124 | 28,067,088 items |
| Roider selection | 24,858 | 27,915,534 source lists |
| Live fleet views | 27,889,554 | 1,122 misses, 1,132 repository invalidations |
| AoTD demand sources | 7,795,040 | 7,794,840 empty, 200 keys, zero fallback |

The validation profile observed 40 AoTD colony demand shock scans totaling 1.499 seconds. This includes validation and original list construction. It cannot predict their cost in the direct run. Orbit calls are checked separately with stateful test doubles. An earlier 92-second validation run missed the demand event entirely, which is why this check lasted longer.

## Normal-speed campaign with 0.3.0

[0.3.0 campaign chart](results/NormalFPS.html) · [Window data](results/NormalFPS.csv) · [Build audit](results/NormalBuilds.csv) · [Frame stalls](results/NormalStalls.csv)

**The final campaign profile averaged 178.38 FPS against 170.77 without Parallel Sector, a 4.46% increase.** Both adjacent comparisons favored the agent. The gain was smaller once the JVM had warmed up. The 1% lows depended on whether a long economy frame fell inside the measurement window. These tests support a modest gain in average throughput for this save. They do not establish a consistent reduction in stutter.

| Launch order | FPS | 1% low | 0.1% low | Mean ms | p95 ms | p99 ms | Main CPU ms | Frames >16.67 ms | Frames >50 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| A2 · Control | 176.40 | 33.77 | 9.55 | 5.669 | 9.54 | 16.47 | 5.495 | 201 | 7 |
| C1 · Campaign | 180.56 | 36.84 | 10.02 | 5.538 | 8.67 | 15.06 | 5.405 | 146 | 5 |
| C2 · Campaign | 176.21 | 33.88 | 9.63 | 5.675 | 11.34 | 18.98 | 5.119 | 460 | 5 |
| A3 · Control | 165.15 | 40.89 | 14.75 | 6.055 | 9.25 | 15.05 | 5.932 | 130 | 4 |
| Control mean | 170.77 | 37.33 | 12.15 | 5.862 | 9.40 | 15.76 | 5.714 | 165.5 | 5.5 |
| Campaign mean | 178.38 | 35.36 | 9.82 | 5.607 | 10.01 | 17.02 | 5.262 | 303 | 5 |

Each run started a fresh JVM with the same level 6 save, 25 initial fleets, Nexerelin and 329 enabled mods. The copied RC10 installation ran in a 1280×800 window at normal campaign speed with sound and VSync off, a 240 FPS ceiling and a 16 GiB initial and maximum heap. The Mikohime launcher's initial heap had changed from 4 GiB between the accelerated and normal-speed series. No trial changed it. The direct harness measured CPU-side loop intervals at render entry. All four runs kept logging, FR Resource Cache, Fast Rendering, AFAP and StarsectorPrepatcher. Only C1 and C2 added the release JAR, with campaign.properties, no recording and no mod or combat optimization. The game clock advanced 8.53–8.65 million units per real second with no sampled pauses. The profiles and harness fingerprints matched across repeated trials.

The planned window covers intervals ending between seconds 10 and 130 of each 140-second run. Loading is excluded. Values in the mean rows are arithmetic means of per-run statistics. The adjacent changes were +2.36% and +6.70%. The controls differed by 11.25 FPS, larger than the mean gain of 7.61 FPS. The main thread averaged 7.90% less CPU time per interval. The second candidate spent less CPU time but had substantially more frames over 16.67 ms. The largest logged GC pause across all four runs was 0.492 ms. The peak sampled pre-collection heap was 13,410 MiB. The two controls finished 9 and 6 GC cycles, and the candidates finished 7 and 8.

### Sensitivity to timing

* In the [last 60 seconds](results/NormalLate.csv) the controls averaged 184.70 FPS and the candidates 186.97 FPS (+1.23%). Both pairs remained positive. Two pairs do not quantify uncertainty across different saves, hardware or display settings.
* The control A3 had an 830.40 ms interval ending at 130.511 seconds, just outside the primary window. The other three had an interval of 809–834 ms inside it. A [post hoc extension to 135 seconds](results/NormalExtended.csv) put a similar hitch inside every window. Averages were 170.95 versus 179.15 FPS (+4.80%). Mean 1% lows were 34.75 versus 35.80. Mean p99 still rose from 15.72 to 16.95 ms. The throughput gain survives this check. The lows are too sensitive to the timing of infrequent stalls for a smoothness claim.

### Within-session comparison

The [twenty-block crossover](results/Crossover.csv) tested whether the direction of the FPS change held in a single JVM. After a 25-second warmup the harness alternated fallback, enabled, enabled and fallback in ten-second blocks, repeating five times. It discarded the first and last second of each block and paired adjacent blocks. The harness changed only the two campaign optimization flags. The game continued at normal speed throughout. Both sides still incurred the hook overhead. This comparison supplements the independent JVM controls.

| Mean of ten eight-second windows per mode | FPS | Main CPU ms | 1% low | p99 ms |
| --- | ---: | ---: | ---: | ---: |
| Fallback | 177.09 | 5.616 | 42.06 | 14.01 |
| Enabled | 186.67 | 5.245 | 44.03 | 14.36 |

The enabled mode was faster in **7 of 10 pairs**. The median within-pair change was **+4.29%**. The ratio of the two arithmetic means was +5.41%. These are different summaries. The paired blocks cover neighboring points in one evolving campaign, with different event and loading costs, so they are correlated and cannot predict an exact speedup for another player.

### Parallel work

The two campaign runs used 55 and 51 precomputed updates from 1,792 issued strips apiece. Those hits covered 499,285 and 442,085 output cells respectively. The worker spent 138 and 139 ms computing strips over the respective JVM lifetimes. The main thread encountered the busy worker on 1,611 and 1,587 calls and continued immediately. No input comparisons failed. No full-size synchronous batch ran. These are shutdown totals, including startup. Less than 0.4% of updates consumed a worker result. The increase in FPS cannot be attributed to multithreading alone. The much larger opportunity in the measured workload was the repeated system-name comparison.

### Earlier measurements

[Older campaign chart](results/CampaignFPS.html) · [Older campaign CSV](results/CampaignFPS.csv) · [Profiling measurements](results/Live.csv) · [Script breakdown](results/Scripts.csv) · [Controlled CPU benchmarks](KERNELS.md) · [Live protocol](../tools/live/README.md) · [Accuracy and limitations](COMPATIBILITY.md)

## Earlier normal-speed candidate

[Intervals](results/EarlyNormalFPS.csv) · [Late window](results/EarlyNormalLate.csv) · [Stalls](results/EarlyNormalStalls.csv) · [Build audit](results/EarlyNormalBuilds.csv)

The first normal-speed test of the comparison cache and worker cooldown recorded A1 at 174.87, B1 at 173.76, B2 at 181.80 and A2 at 176.40 FPS. The two means were 175.63 FPS without Parallel Sector and 177.78 FPS with it (+1.22%). Only the reverse pair improved. Mean 1% lows were 33.34 versus 35.37. The candidate accepted 48 and 47 updates prepared by its worker. This build used one speculative buffer per thread. Its name directory could also block two recurring queries with the same admission slot. The final campaign tests use separate predictions for different grids and a collision-safe query admission ring. A2 is the shared control at the boundary between these series. No earlier candidate contributes to the final comparison.

## Rejected 2× development configuration

[Plot](results/AcceleratedFPS.html) · [Full window](results/AcceleratedFPS.csv) · [Late window](results/AcceleratedLate.csv) · [Stalls](results/AcceleratedStalls.csv) · [JAR hashes](results/AcceleratedBuilds.csv)

The first development candidate used the original conversion cache with continuous weather lookahead, market snapshot reuse, Roider and AoTD. All three launches used the same copied save and 2× speed, a 4 GiB starting heap and a 16 GiB maximum. The window was seconds 10–165 of 175. The first control ran before the development validation and combat tests. **Both development runs failed the FPS requirement.** A second control was never run for this speed after the workload was clarified. These data cannot establish the cost of any individual hook.

| Trial | FPS | FPS at 88–165 s | 1% low | 0.1% low | p99 ms | Max ms | Intervals over 500 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| No Parallel Sector | 90.07 | 95.04 | 15.70 | 3.29 | 30.07 | 888 | 4 |
| Earlier mod profile B1 | 78.65 | 75.94 | 12.11 | 2.47 | 35.99 | 1,232 | 4 |
| Earlier mod profile B2 | 64.37 | 69.70 | 9.18 | 1.70 | 43.65 | 1,180 | 7 |

Weather delivered 114 accepted updates for 6,821 issued strips in B1 and 39 for 4,755 in B2. The worker was late on 5,707 and 4,052 updates. The maximum logged GC pauses in the two candidates were 0.26 ms and 0.18 ms. During B2, a system snapshot showed less than 1 GiB free physical memory. Loading and application speed varied markedly across these launches. None of this isolates a causal explanation for the slowdown. The release adds a cooldown when acceptance is low and changes the name cache. The optional mod profile remains experimental. Do not use these runs to predict normal-speed FPS.

In a separate 90-second shadow run, 48 colony shock candidate scans took 1,534 ms in total, six base trade scans took 373 ms and one contraband scan took 40 ms. These times include validation. They establish repetition and help identify which events to investigate. The hooks retain every market lookup and evaluation. They cannot eliminate the other scheduled work or guarantee removal of economy stalls.

## Historical normal-speed campaign trials through 0.2.0

**The two pre-lookahead builds averaged 181.24 FPS, up from 176.54 without Parallel Sector (+2.66%).** Both pairs favored the campaign default. The 1% low barely moved. The p99 interval increased by 0.65 ms, and more frames took over 16.67 ms. Long economy stalls remain. The observed increase falls within the range between the two controls. This test does not establish consistently smoother frames.

| Configuration | Avg FPS | 1% low | 0.1% low | Mean ms | p95 ms | p99 ms | Main CPU ms | Frames >16.67 ms | Frames >50 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| A · Existing agents only | 176.54 | 34.34 | 9.41 | 5.667 | 9.18 | 16.25 | 5.497 | 195 | 8 |
| B · Campaign default | 181.24 | 34.70 | 9.75 | 5.518 | 9.48 | 16.89 | 5.266 | 227 | 7.5 |
| C · First mod integration | 181.18 | 34.74 | 9.55 | 5.520 | 9.56 | 16.61 | 5.291 | 218.5 | 7.5 |

These are arithmetic means of the two per-run statistics in each configuration, including the counts and percentiles. The runs proceeded in the order A1, B1, C1, C2, B2, A2. A1 → B1 went from 173.10 to 178.94 FPS (+3.38%). In reverse order B2 reached 183.54 and A2 reached 179.98 (+1.98% for B). The two controls differ by 6.88 FPS, more than the 4.70 FPS mean gain. Two pairs on one machine establish an observation with meaningful variability. They cannot provide a precise estimate for other sessions.

Average main-thread CPU time fell by 0.232 ms per loop (4.2%) in B. The sampled game clocks advanced at 8.55–8.61 million units per second with no sampled pauses in the windows. Each run reached 31 local fleets at the sampling points. Neither campaign optimization activated a worker in these trials. The two A runs recorded 10 and 8 completed GC cycles and peak pre-collection heaps of 13,289 and 12,763 MiB. B recorded 8 and 8 cycles with 13,498 and 13,417 MiB. The longest logged GC stops in A were 5.70 and 0.33 ms. B recorded 0.24 and 0.20 ms. Longest frames in these four runs were 814–862 ms. GC stops alone do not account for them. Only the separate JFR runs below identify stack locations.

The [offline chart](results/CampaignFPS.html) switches among average FPS, lows, frame-time percentiles, longest frames and CPU time. The [data](results/CampaignFPS.csv) include both 120-second windows and ten-second segments. Every window uses seconds 10–130 of a 140-second campaign run. The control omits Parallel Sector. A separate, identical benchmark harness samples the time and main-thread CPU clock once at render entry in all three configurations. This measures game-loop throughput. Display scanout and GPU completion are outside its scope.

* **A** keeps the existing Mikohime, FR Resource Cache, Fast Rendering, AFAP and StarsectorPrepatcher agents.
* **B** adds only campaign weather and ordered name reuse. B1 used the development build before the optional mod hooks were added. B2 used the 0.2.0 build. Both enabled the same two transformations.
* **C** adds Roider selection and fleet views plus AoTD demand source iteration to B. Both are version-specific integrations. The first two C runs predate the empty-map shortcut. They differ from B by less than 0.1 FPS on average. These runs cannot isolate either mod's contribution. [Call-site replays](KERNELS.md) isolate the two operations on synthetic input.

Each run starts a separate game JVM from the same physical workspace copy. The level 6 save begins at the same clock reading in the same system with 25 fleets. It is unpaused on frame 15. There are no steering, camera or speed inputs. The game continues on its own. The first load starts with colder caches, and scripted events, JIT compilation and OS scheduling vary between runs. Loading time is excluded. The trial's campaign clock and fleet count samples provide checks on activity. The FPS figures should be compared within this series. The earlier 60-second profiler runs below have considerably higher instrumentation overhead.

### 0.2.0 mod profile

The separate **C3** trial used the 0.2.0 mod-experiment.properties and JAR with the empty-map shortcut. It reached 180.44 FPS, a 34.63 FPS 1% low and a 9.81 FPS 0.1% low. Mean, p95 and p99 times were 5.542, 10.77 and 18.54 ms. The main thread averaged 5.10 CPU ms per frame. There were 347 intervals over 16.67 ms, seven over 50 ms and a longest frame of 837 ms. The system reached 32 sampled fleets. C3 had the lowest average CPU time but the most frames over 16.67 ms in the campaign series. The extra hooks remain opt-in. This one run cannot isolate the effect of the empty-map shortcut from ordinary variation.

## Historical 0.2.0 integration checks

In a separate 90-second campaign with 2× speed requested, mod-shadow checked 12,555 fleet selections across 14,099,265 input lists. It compared 14,085,588 live fleet views with fresh lists and counted 1,122 misses and 1,132 repository invalidations. It checked 7,795,040 AoTD source lists including 7,794,840 empty lists and 200 keys. No unsupported source receiver fell back. Of 87,719,268 candidate and query conversions 87,664,514 hit ordered slots. Weather checked 9,235 updates across 208,117,982 cells, all on the caller. All five comparisons reported zero mismatches. This checks individual outputs within a run. It does not establish equality of whole game states across independent launches.

After adding the empty-map shortcut, another 90-second accelerated run covered the same 7,795,040 source lists with zero mismatches or fallbacks. It also checked 14,939 selections, 16,760,436 live fleet views, 103,798,060 name conversions and 11,023 weather updates, all with zero discrepancies. [Validation totals](results/Validation.csv) include both runs and the earlier campaign, reload, battle and hyperspace checks. Blank fields indicate unavailable or inapplicable counters. These totals include the entire game process. Validation runs are excluded from the speed comparison.

## Earlier profiled campaign comparison

Windows, Intel Core Ultra 9 290HX Plus as reported by the host, 24 logical processors visible to Java, Temurin 28-beta+29-ea, Shenandoah, 4–16 GiB heap. The active installation reported 0.98.5a-RC10. Included Mikohime logging, FR Resource Cache, Fast Rendering, AFAP, Parallel Sector and StarsectorPrepatcher. The game ran windowed at 1280 × 800 with the 240 FPS setting, vsync off and sound off. Test automation used a separate frame callback in the copied JVM. This is a CPU-side game-loop measurement.

Both launches used the same copied level 6 save, game timestamp, 25 starting fleets in the current system, unpause action and 74-second observation period. No steering or manual camera changes. The sample spans seconds 10–70 after the first recorded campaign interval in each trace. Both had identical profiling probes. This 0.1.0 comparison uses the original hash-based name cache and the profile baseline and a historical measured configuration including both combat changes. All four engine optimizations were active in the latter run. Saving happened after the measured interval.

| Campaign metric | Profile baseline | Optimized with profiling |
| --- | ---: | ---: |
| Intervals in 60 seconds | 8680 | 9212 |
| Average loop FPS | 144.66 | 153.53 |
| 1% low FPS | 38.69 | 39.38 |
| 0.1% low FPS | 19.16 | 18.28 |
| Mean interval, ms | 6.913 | 6.514 |
| p95 / p99 interval, ms | 10.846 / 17.611 | 10.236 / 16.723 |
| Main thread CPU, ms per interval | 6.822 | 6.388 |
| Main thread, fraction of one logical CPU | 98.7% | 98.1% |
| Campaign advance, ms | 6.0201 | 5.6136 |
| Render call, ms | 0.7542 | 0.7609 |
| Location / economy, ms | 1.7278 / 0.3425 | 1.6345 / 0.3244 |
| Fleet AI / timed scripts, ms | 0.1428 / 2.0842 | 0.1390 / 1.8946 |
| Weather update, ms per interval | 0.0768 | 0.0193 |
| Estimated allocation, MiB/s | 191.1 | 172.1 |
| Maximum heap used at sampled GC events, MiB | 11761 | 12502 |
| GC cycles starting in window | 3 | 4 |
| Logged pause events / sum / max, ms | 15 / 1.408 / 0.294 | 16 / 1.163 / 0.225 |

### Where time and memory went

* The main thread was close to saturating one CPU in both runs. The average CPU difference was 0.434 ms per interval. Weather alone explains at most a small part of that difference. The baseline measured 6,366 weather calls and 135,633 columns in the window. The optimized trace measured 6,879 calls and 137,985 columns. Across the entire optimized launch, 7,854 computed calls covered 89,058,656 cells. **Zero** crossed the 1,048,576-cell worker threshold. Reducing it just to keep the thread occupied could slow down the game.
* JFR attributed about 2.43 GB of weighted allocations to CampaignEngine.getStarSystem as the nearest engine caller in the baseline window. The new SystemNames.lower helper accounted for 0.73 GB in the optimized run, where the singular getStarSystem method dropped out of the 20 highest allocation callers. StringLatin1.toLowerCase across all callers fell from 2.62 GB to 1.03 GB. Attribution changes when a helper is added. The process-wide estimate fell by 9.9%. Live heap high-water samples and cycle count rose. Allocation reduction does not establish a lower memory requirement.
* In the baseline, HashMap.getNode led sampled leaf methods at 787 samples. Among the nearest engine callers, CampaignEngine.advance had 384, ObjectRepository.getList 186, CampaignEngine.getStarSystem 173 and BaseCampaignEntity.getOrbitFocus 170. The first two still had 352 and 181 in the optimized window. FleetData.getMembersListCopy accounted for about 650 MB in the baseline. Caching those mutable copies risks mod-visible changes.
* Baseline tactical probes counted 133,340 visibility calls, nine range calls, no hits at the instrumented distance site and 15 consecutive repeated ordered pairs. The optimized counts were 136,623, 21, zero and 42. Wider reuse needs a demonstrated invalidation model. These counts do not justify a cross-frame sensor cache.
* The JFR monitor and park summaries in this pair were dominated by ThreadPark at Unsafe.park. Idle worker waits can add up to more than wall time. No evidence here establishes a lock bottleneck. The JVM GC log provided individual pauses. Concurrent cycles overlapped simulation and were much longer than the stops.

### Script costs to investigate

The table sums inclusive milliseconds for all batches completed during the 60-second sample. Each batch covers up to 60 frame markers. Class attribution includes calls made inside a callback. Loading, event listeners, uninstrumented location dispatch and background work can be elsewhere.

| Campaign callback | Baseline total ms | Optimized total ms |
| --- | ---: | ---: |
| Vanilla CoreScript | 3186.7 | 2694.1 |
| Roider Union PhasenetTowScriptAdder | 2162.6 | 2291.0 |
| KadurBlueprintStocker | 1103.1 | 968.4 |
| Lost.Sector QuestStageManager | 1004.4 | 678.2 |
| Slay the Sector RunWatchScript | 756.8 | 469.6 |
| What we left behind satellite fleet proximity checker | 521.2 | 635.3 |
| Nexerelin DiplomacyManager | 281.1 | 296.8 |
| Nexerelin StrategicAI | 235.9 | 280.4 |

In the baseline, the proximity checker ran 1,244,160 times. That makes dispatch count worth investigating even though many individual calls were very small. The KMU PoliticalMapSectorWatcher reached 29.119 ms for a single observed callback. Such outliers can include scheduling or GC. No mod callback was moved, skipped or throttled.

## Validation after saving and loading

The optimized run saved into a new workspace slot in about 14 seconds. A separate JVM loaded it, then requested 2× campaign time with all four modules in shadow mode. Across that launch, 65,967,224 system-name conversions included 51,230,353 hits. Validation also checked 7,911,703 angles, 21,927 grid queries and 6,995 weather computations covering 170,771,571 cells. No discrepancies were reported. There were no parallel weather batches on this run either.

The inner minute of the reload had 4,088 intervals, 68.13 loop FPS, p95 23.056 ms, p99 39.914 ms and a 0.1% low of 1.43 FPS. It was a different save timestamp with extra validation work and faster simulation. This was a stress test. It does not measure the speedup from the optimizations.

The [ten slowest intervals](results/FastForwardTail.csv) identify a more important next target. In the five longest intervals, the inclusive Economy.advance scope consumed 1133, 844, 548, 513 and 348 ms respectively. The longest interval was 1154 ms overall, with under 1 ms at the render call and no weather work. This localizes the stall to economy advancement, including any nested mod or listener callbacks. It does not establish which individual algorithm can safely run on a worker. Splitting out read-only work would require profiling those callbacks and preserving the engine's market, batch and listener order.

In the longest interval (JFR seconds 176.084–177.238), 70 execution samples contained Economy.advance. All 70 included AoTDEconomyReachStepper.nextFrame. Of those, 65 included AoTDTradeDemandEvent.getCandidates, 42 canEvenFireEvent and 36 AoTDAdditionalProdData.getSources. There were 32 samples each in LinkedHashMap.keysToArray and ArrayList construction. The counts overlap. This motivated the optional source-view integration. It avoids temporary source copies in this call site. The actual event eligibility checks and the full market sweep still run.

Reproduce the stack breakdown with [Callers.java](../tools/Callers.java), parent method `com.fs.starfarer.campaign.econ.Economy.advance`, and the time window above on the retained local reload recording.

## Combat

### Separate module checks during 0.3.0 development

[Combat intervals and GC](results/CombatModules.csv) · [Build and configuration hashes](results/CombatBuilds.csv)

The same gameplay-mod-free encounter ran with Fast Rendering and a direct timing harness, 65 seconds per launch. The window spans seconds 10–60. Each experimental module was tested once with the same intermediate 0.3.0 JAR. Subsequent changes were confined to campaign modules and configuration. Each control omits Parallel Sector. Mission state and weapon activity can diverge across runs.

| Launch order | FPS | 1% low | 0.1% low | p95 ms | p99 ms | Max ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Control 1 | 133.30 | 56.11 | 27.66 | 13.82 | 14.37 | 61.20 |
| Grid alone | 134.16 | 53.54 | 29.15 | 13.97 | 14.62 | 58.63 |
| Angles alone | 130.22 | 63.89 | 40.32 | 13.79 | 14.31 | 55.07 |
| Control 2 | 130.82 | 61.87 | 36.89 | 13.48 | 13.95 | 46.20 |

The grid had the highest average and worst p99. Angles had the lowest average and best 1% low. Single module trials do not establish a reliable gain. Both modules stay off in the default, optimized, measured and mod profiles. Their separate profiles are for experiments. The earlier combined measurements follow.

### Direct comparison with profiling off

The [direct battle measurements](results/CombatFPS.csv) cover seconds 10–60 in two 65-second gameplay-mod-free runs. Both used Fast Rendering and its resource cache. The control omitted Parallel Sector. The other run used the old optimized.properties, which enabled both combat changes. No weather update ran in that encounter.

| Metric | Control | Experimental combat |
| --- | ---: | ---: |
| Average loop FPS | 135.48 | 133.23 |
| 1% / 0.1% low FPS | 50.20 / 24.84 | 53.60 / 27.93 |
| Mean / p95 / p99 frame time, ms | 7.381 / 13.980 / 14.611 | 7.506 / 13.930 / 14.551 |
| Longest frame, ms | 66.17 | 54.39 |
| Main-thread CPU, ms per frame | 3.119 | 3.086 |
| Frames over 16.67 / 50 ms | 47 / 2 | 35 / 1 |

Average FPS fell 1.66%. Both runs reached 90 active ships including fighters. Over the full runs the three-second probes observed up to 424 versus 555 projectiles and 223 versus 248 missiles. These are engine object counts. The camera may show fewer. Different autopilot trajectories and weapon activity limit causal interpretation. The direct pair and both profiled pairs had lower average FPS with the experimental changes. This is why the normal campaign profile keeps them disabled.

### First profiled pair

The same original 30-ship mission ran with gameplay mods disabled and FR plus its cache active. Each side used five cruisers, five carriers and five destroyers. The first two sessions used the same combat transformations as the release. The system-name module was added later for campaign lookups. The sample covers recorded seconds 12–54 of each launch. The engagement diverged under autopilot. At three-second sampling points the two runs reached 90 ships including fighters, with peaks of 410 versus 353 projectiles and 201 versus 158 missiles.

| Combat metric | Baseline | Optimized |
| --- | ---: | ---: |
| Intervals | 5585 | 5494 |
| Average loop FPS | 132.95 | 130.81 |
| 1% / 0.1% low FPS | 50.45 / 25.66 | 62.34 / 35.14 |
| Mean / p95 / p99, ms | 7.522 / 13.668 / 14.658 | 7.645 / 13.312 / 13.916 |
| Main thread CPU, ms | 2.711 | 1.965 |
| Combat advance, ms | 1.8044 | 1.7430 |
| Collision / render, ms | 0.2311 / 0.4800 | 0.2050 / 0.4574 |
| Estimated allocation, MiB/s | 120.3 | 93.8 |
| GC cycles | 2 | 1 |

The aggregate allocation estimate was lower. The two GC heap high samples were 4072.5 and 914.8 MiB at different points in the collection cycle. The individual pause logs from this pair had rotated out. The 1.6% decline in average FPS and the changes in object counts preclude a clear combat speedup claim.

### Reverse-order combat repeat

The 0.1.0 JAR ran the optimized encounter first and baseline second, with the same settings and 42-second inner windows.

| Combat metric | Baseline repeat | Optimized repeat |
| --- | ---: | ---: |
| Intervals | 5769 | 5575 |
| Average loop FPS | 137.38 | 132.74 |
| 1% / 0.1% low FPS | 51.85 / 28.79 | 52.10 / 33.45 |
| Mean / p95 / p99, ms | 7.279 / 13.581 / 14.518 | 7.533 / 13.061 / 14.415 |
| Main thread CPU, ms | 2.801 | 3.534 |
| Collision, ms | 0.2898 | 0.2518 |
| Estimated allocation, MiB/s | 126.7 | 94.3 |
| Logged pause events / sum / max, ms | 8 / 0.416 / 0.131 | 4 / 0.246 / 0.112 |

Both combat pairs showed lower allocation and lower average loop FPS with the combined optimizations. Thread CPU time changed direction on repetition. The campaign default keeps combat grid and angle changes off.

### Separate modded shadow run

The full pack ran the same encounter for 100 seconds with validation. The grid checked 5,639,390 ordered queries and the angle module checked 9,534,907 bounded results, both with zero mismatches. The 80-second inner window measured 173.72 loop FPS and 0.6295 ms per interval at the timed script sites. Better Combat's ZfbPlugin and Realistic Combat's Modification accounted for 1864 and 1408 ms respectively. The latter peaked at 51.12 ms. This run used different gameplay, a different VM profile and shadow checking. Do not compare its FPS directly with the gameplay-mod-free pair.

## Interpreting the numbers

The sequence was exploratory. The campaign validation trace exposed the name-conversion hotspot. A separate baseline measured it again before the fully optimized run. Validation is a correctness tool and has overhead. The profiler and test callback ran in both measured modes. Neither pair is a benchmark of the game with all instrumentation removed. Underlying AI choices, compiled code, caches, GC cadence and scheduled events differed. The game RNG was left alone. Results are point observations. They cannot isolate every module's causal impact or predict a different CPU, late-game save or mod loadout.

See [architecture](ARCHITECTURE.md) for interval definitions and percentile math. Timing categories overlap. A 0.1% low in the campaign pair is based on only nine or ten intervals. Allocation weights are statistical and heap values do not include native or GPU memory. The method replays measure larger, more repeatable differences than a whole frame.
