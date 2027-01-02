# Parallel Sector 0.7.0 measurements

[Explore the runs](results/AdaptiveFPS.html) · [CPU and stalls](THREADS.md) · [Worker design](SCHEDULING.md) · [Test instructions](../tools/live/README.md)

## What improved?

These measurements cover a single Windows 11 PC with a 24-core Intel Core Ultra 9 290HX Plus, 32 GB of RAM, Java 28 build 29 and Starsector 0.98.5a-RC10. The installed configuration had 330 enabled mods. Each trial used its own JVM and a physical copy of the game, at 1280 × 800 with VSync off and a 240 FPS limit. The controls ran the same launcher agents without Parallel Sector. The independent test harness measured intervals between successive game frames. Flight Recorder, the CPU probe and numerical validation were off during scored trials.

## Current Windows installation

Each cell with two values reads from control to Parallel Sector. Campaign trials used Adaptive. Combat used the narrower Sweep profile. Both have the moving projectile worker, compact collision lists and Windows timer enabled. The two-file player ZIP ships Adaptive. Sweep is available in the full distribution.

| Workload | Pairs | Mean FPS | Gain | 1% low FPS | Main thread ms/frame |
| --- | ---: | ---: | ---: | ---: | ---: |
| Normal campaign | 2 | 134.6 → **149.4** | +11.0% | 21.0 → 21.9 | 7.27 → 6.46 |
| 2× campaign | 1 | 81.3 → **92.9** | +14.2% | 13.6 → 15.4 | 12.13 → 10.65 |
| 96 extra fleets | 1 | 75.7 → **79.3** | +4.8% | 13.8 → 14.6 | 12.99 → 12.35 |
| Modded battle | 1 | 163.2 → **175.8** | +7.7% | 59.7 → 70.3 | 5.10 → 5.00 |

* **Normal campaign.** The game loaded the same copied save in control, Adaptive, Adaptive, control order. Scores include seconds 10–170 of 180. The two pairs improved from 133.8 to 157.8 FPS and from 135.3 to 141.0 FPS. Their 1% lows moved in opposite directions, from 20.7 to 24.9 and from 21.3 to 18.9 FPS. Mean CPU time per frame fell 11.2%. The longest Adaptive interval reached 1.246 seconds. [Frames](results/UpdatedNormalFPS.csv) · [Audit](results/UpdatedNormalAudit.csv)
* **Accelerated campaign.** The test used the configured 2× speed for both launches, scoring seconds 10–155 of 165. Clock progression differed by less than 0.1% between control and Adaptive. [Frames](results/UpdatedSpeedFPS.csv) · [Audit](results/UpdatedSpeedAudit.csv)
* **Dense campaign.** The fixture added 384 ships to the loaded system. The two runs peaked at 130 and 127 sampled fleets. Over seconds 10–190 of 200, the count of intervals longer than 50 ms dropped from 34 to 23. The longest interval grew from 1.125 to 1.285 seconds. [Frames](results/UpdatedDenseFPS.csv) · [Audit](results/UpdatedDenseAudit.csv)
* **Modded battle.** The automated mission scored seconds 10–70 of 75. Despite gains in average and 1% low FPS, the 0.1% low fell from 26.0 to 22.5 FPS. Sweep's result applies to the tested combat profile. The broader Adaptive configuration has additional hooks. [Frames](results/UpdatedCombatFPS.csv) · [Audit](results/UpdatedCombatAudit.csv)

The single pairs ran control first. Their results can include launch order and asset warmup effects. These samples do not establish a guaranteed uplift. No updated workload reached 200 FPS or a main-thread mean below 4.5 ms. The modded battle passed 50 FPS for the 1% low in both conditions.

## Earlier Windows installation

The [version manifest](results/PackVersions.csv) records the changes between series. GraphicsLib changed from 1.12.5 to 1.12.6, Sector Exchange from 1.3.2 to 1.3.3, and Tri-Tac Special Circumstances from 1.6.1 to 1.7.0. The earlier and updated series use separate controls. Comparing them directly cannot isolate the effect of any one component.

| Workload | Configuration | Mean FPS | 1% low | Main thread ms/frame |
| --- | --- | ---: | ---: | ---: |
| Normal campaign | No agent | 149.7 | 25.2 | 6.61 |
| Normal campaign | Adaptive | **165.0** | **29.5** | **5.98** |
| Modded battle | No agent | 116.8 | 37.6 | 7.93 |
| Modded battle | Sweep | **138.7** | **55.0** | **6.62** |

The two normal-speed pairs improved average FPS by 2.3% and 20.2%. Across the pairs, the mean increased by 10.2% and main-thread CPU time fell by 9.6%. The 1% low decreased by 0.9 FPS in the first pair and increased by 9.5 in the second. Adaptive still had a 1.105-second maximum interval. Expect occasional long stalls.

The two modded battle pairs improved average FPS by 20.9% and 16.4%. Together the mean increased by 18.7% and the 1% low by 46.4%. Main-thread time decreased by 16.5%. The live battles included up to 97 ships, 357 projectiles and 123 missiles at sampled instants. The combat profile also includes pacing and iterator changes. **These comparisons do not establish the separate benefit of the workers.** In earlier reduced battles the timer alone explained most of the large improvement near the cap.

The desired 200 FPS mean and sub-4.5 ms main-thread CPU time were missed. Only the modded battle reached a 50 FPS 1% low. The mod shifts a small fraction of the total CPU cost to background threads. The game remains limited primarily by ordered work on the main thread.

### Earlier trial order and measurement definitions

* Normal campaign launches ran in the order control, archived 0.6.0 Combined, Adaptive, Adaptive, archived Combined, control. All six used the same copied save. The score includes seconds 10 through 170 of each 180-second run, including the recurring late-window stalls. [Trials and ten-second windows](results/AdaptiveNormalFPS.csv) · [Audit](results/AdaptiveNormalAudit.csv)
* The archived version scored 104.8 and 160.8 FPS. The first run was particularly slow at startup. A Windows counter check during that run showed about 1.1 GB available physical memory. That observation alone cannot establish causation. Both trials remain in the report. The second archived run slightly outscored its paired Adaptive run. There is insufficient evidence for a consistent gain over 0.6.0.
* Modded battles ran in control, Sweep, Sweep, control order. Each used the same automated mission with deployed ships, fighters and missiles, scored from seconds 10 through 70 of 75. One game waited for focus before its first combat frame. The timer starts at that frame. [Trials and ten-second windows](results/AdaptiveCombatFPS.csv) · [Audit](results/AdaptiveCombatAudit.csv)
* Each FPS value is a frame count divided by interval time. The 1% low is the reciprocal of the mean of the slowest 1% of frame intervals. The table gives arithmetic means of the run summaries. Repeated game launches differ in simulation events, asset loading and scheduling. Two pairs show the observed range and are too few for a reliable confidence interval.
* Direct comparisons have matching launch arguments after excluding the tested agent and per-trial output names. The audit records SHA-256 values for the agent, configuration, harness and raw frame stream. Local saves, profiles of the running game, JFR files and original game files are excluded from distribution.

## Agreement and compatibility

The generated stress fixture added 96 fleets with four ships each to the copied campaign, reaching 127 fleets in the active system. It exercises dense tactical scans, with the economy and gameplay scripts of the original early-game save. There was no actual late-game save available. These are separate validation trials and do not contribute to the table above.

| Checked path | Earlier comparisons | Updated comparisons | Disagreements across both |
| --- | ---: | ---: | ---: |
| Circular orbit predictions | 32,978,585 | 21,052,602 | 0 |
| Tactical fleet distances | 2,008,207 | 1,472,616 | 0 |
| Additional proximity lookups | 1,362,148 | 971,894 | 0 |
| Commodity reach totals | 97,875 | 84,825 | 0 |
| Battle grid bounds including projectile sweeps | 4,041,719 | 4,246,631 | 0 |

[Updated campaign validation](results/UpdatedValidation.csv) · [Updated battle validation](results/UpdatedBattleValidation.csv)

In the updated dense performance run, 89.5% of additional proximity probes were ready in time and 77.7% of fleet distance probes produced a usable match. The normal campaign had much smaller batches. The fleet path served 40.2% and 44.2% of probes, while orbit probes exceeded 99% and market readiness exceeded 98% in both launches. The game computed misses locally. In the updated battle test, 99.2% of projectile sweep probes were timely, with 85.8% usable after checking for input changes.

[Campaign validation](results/AdaptiveValidation.csv) · [Battle validation](results/SweepValidation.csv)

In the earlier configuration, market reductions were ready for 1,303 of 1,305 batches. In the dense trial, 99.99% of orbit probes and 87.83% of proximity probes had timely results. The ordered fleet visibility path used 79.0% of its matched probes. In the two normal campaign trials it used only about 39–41%. Live inputs that differed from the snapshot and jobs still in progress fell back to the original computation. The 80% worker goal was not reached across all paths. Weather jobs can serve several strips, so dividing hits by job count does not measure readiness.

The installed Prepatcher kept all seven observed BaseLocation changes, including encounter geometry. A shader texture transformation rollback and missing weapon warnings were also present without Parallel Sector. Their presence is a limitation of this test environment. The results do not imply that all mods or saves are free of errors.

Three separate launches completed [two linked save and reload cycles](results/SaveContinuity.csv). The readback checks matched the previous newly created slot, found a descriptor and campaign file for each save, and verified that the advancing clock continued across launches. The test used independent save directories. The Windows Continue preference matched its original hash afterward.

## Stability coverage

Twenty completed 0.7.0 launches recorded **54 minutes 35 seconds of advancing gameplay** across both installations. This includes campaign, combat, diagnostic and validation trials. The [coverage log](results/Progression.csv) excludes load time, paused or static clocks, gaps over five seconds, transitions and controls. Distinct frame streams and the tested JAR, profile and harness are identified by SHA-256. The [worker counters](results/AdaptiveWorkers.csv) distinguish checked results from results used in live mode.

* The longest completed campaign ran for 20 minutes and recorded 200,733 frames. Over seconds 10–1,190 it averaged 168.3 FPS with a 30.7 FPS 1% low. Its longest frame took 1.94 seconds. This run had no paired control and is excluded from all speedup estimates. [Minute-by-minute results](results/EnduranceFPS.csv)
* The generated hyperspace campaign used a two-ship fleet without gameplay mods. A first-entry tutorial paused the first run after about three seconds of travel. The repeat recorded 162 seconds of active hyperspace observations, moving from x = 11,500 to about 16,940 along the route. Paused intervals are excluded.
* **Multi-hour stability remains unverified.** A longer session was stopped on request after about 24 minutes, before the harness exported its final frame stream. Its partial observations are excluded from the totals. The test copy's temporary background-idle setting was restored.
