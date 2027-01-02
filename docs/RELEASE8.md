# Parallel Sector 0.8.0 measurements

[Interactive FPS comparison](results/Release8FPS.html) · [Worker design](SCHEDULING.md) · [Compatibility](COMPATIBILITY.md) · [Reproduce the tests](../tools/live/README.md#windows-080-trials)

## Normal-speed campaign

Adaptive averaged **187.4 FPS** in three new JVMs. Two no-agent controls averaged **176.8 FPS**. Five 0.7.0 Adaptive launches averaged **168.4 FPS**. The game spent 5.22 ms of main-thread CPU time per frame with the current build, down 5.4% against no agent and 12.3% against 0.7.0.

| Configuration | Run averages in FPS | 1% low | 0.1% low | CPU ms/frame | P99 frame ms | Longest frame ms |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| No agent | 179.2, 174.4 | 30.7 | 7.2 | 5.51 | 15.79 | 890 |
| 0.7.0 Adaptive | 192.3, 156.5, 122.1, 179.3, 191.8 | 28.3 | 6.5 | 5.95 | 17.65 | 1,399 |
| 0.8.0 Adaptive | 183.4, 188.4, 190.5 | 33.4 | 7.7 | 5.22 | 14.01 | 841 |

**The comparison is sensitive to launch variability.** The observed 0.8.0 mean was 6.0% higher than no agent and 11.3% higher than 0.7.0. Removing just the slowest 0.7.0 control raises that baseline to 180.0 FPS, leaving a 4.1% difference. In the final adjacent pair 0.7.0 led by 1.3 FPS. The fastest 0.7.0 run beat all three new runs. Expect different results on other saves or machines.

The [frame summaries](results/R8NormalFPS.csv) and [build audit](results/R8NormalAudit.csv) include all matching direct controls, including two collected during development. The normal-speed trial order was A1, A2, A3, E1, E2, A4, no agent, A5, E3, no agent. A denotes 0.7.0, E denotes the selected 0.8.0 JAR. Other workloads and diagnostics intervened. The two closest opposite-order pairs averaged 185.6 FPS on 0.7.0 and 189.4 on 0.8.0. Counts of intervals over 50 ms averaged 21.6 on 0.7.0, 12.7 on 0.8.0 and 15.0 with no agent per 180-second window.

None of the three normal-speed runs reached the targets of 200 average FPS, a 50 FPS 1% low or main-thread CPU time below 4.5 ms. Long pauses during economy updates still depress the 1% low.

## Other workloads

Each entry gives average FPS, 1% low FPS and main-thread milliseconds per frame. Campaign conditions used Adaptive. The automated mission used the narrower Sweep profile. Sweep results do not establish the identical gain for every Adaptive battle.

| Workload | No agent | 0.7.0 | 0.8.0 | 0.8.0 mean vs 0.7.0 |
| --- | ---: | ---: | ---: | ---: |
| 2× campaign | Unmeasured | 100.4 / 16.3 / 9.81 | 101.6 / 16.6 / 9.73 | +1.2% |
| 96 additional fleets | 88.7 / 19.2 / 11.11 | 92.8 / 20.3 / 10.66 | 91.2 / 18.5 / 10.78 | −1.6% |
| Modded battle | 172.1 / 44.9 / 4.55 | 199.4 / 68.1 / 4.15 | 195.8 / 70.8 / 4.18 | −1.8% |

* The accelerated campaign used seconds 10–155 of 165, one launch per version. Simulated time advanced within 0.03% across these runs. [Frames](results/R8SpeedFPS.csv) · [Audit](results/R8SpeedAudit.csv)
* The dense scenario added 96 four-ship fleets, for 384 additional ships and up to 129 sampled fleets. The strongest available save was level 6. Generated fleet traffic does not reproduce a mature late-game economy. Both versions ran twice and no agent ran once. The current runs averaged 88.1 and 94.4 FPS over seconds 10–180 of 190. A higher proportion of fleet results arrived in time, but the average FPS and 1% low fell against 0.7.0. [Frames](results/R8DenseFPS.csv) · [Audit](results/R8DenseAudit.csv)
* Each version ran the mission twice, plus one no-agent control. Scores use seconds 10–85 of 95. The current runs averaged 179.2 and 212.3 FPS. The number and distribution of combat objects varied between battles. The mean was 13.7% above no agent, and the 1% low improved by 2.7 FPS over 0.7.0. [Frames](results/R8CombatFPS.csv) · [Audit](results/R8CombatAudit.csv)

The separate [seeded grid test](results/R8Grid.csv) used four pairs in alternating order. All 72 digests matched their respective scenarios. The new grid builder was slower in eight of the nine median comparisons and added about eight bytes per query in several cases. A second prototype reduced allocations, but its two battles averaged 191.0 FPS with a 57.6 FPS 1% low. It was excluded. The combat results measure the entire profile. The grid change alone has no demonstrated speed advantage.

## What did the workers deliver?

The [worker counters](results/R8Workers.csv) cover complete launches, including warmup. The FPS windows above exclude the first and last ten seconds. Where the game samples multiple candidates per task, each requested result counts individually.

* In the normal campaign the fleet worker supplied **613,801 of 767,305** distance requests, or **79.994%**. That just misses the 80% target. A further 80,911 arrived late and 72,593 failed the live coordinate check. The game recalculated those distances. The pooled 0.7.0 hit rate was 36.2%. The two dense runs reached 83.9% and 90.7%.
* Other tactical distance lookups rose from 44.0% usable to 72.3%. The orbit worker provided 393.5 million directions and 393.5 million angular speeds across the three current runs. Directions matched on 99.7% of eligible requests. The market worker finished 4,163 of 4,176 submitted reductions in time.
* Weather predictions supplied 30.2–34.3% of cells on the current build and 10.2–22.3% on 0.7.0. A separate probe found 4,800 of 4,951 paired requests asked for the next equal-width strip. Predicting that strip first reduced wasted work. One strip can cover multiple calls.
* Moving numerical work to other cores still leaves the game thread responsible for scripted behavior, state changes, combat resolution, rendering and input. A high hit rate alone does not measure CPU savings.

## Economy and stalls

Two [Flight Recorder sessions](results/R8Traces.csv) sampled seconds 10–210 of the same save with identical recorder settings. These are diagnostic runs. The count of main-thread samples in Economy.advance fell from 887 of 12,055 to 817 of 11,905. The location-index rebuild fell from 134 samples to 105. Sample-weighted allocation in that rebuild fell from 1.61 to 1.51 GB. Across the whole economy update the estimate **rose** from 4.19 to 4.79 GB, with more frames completed in the second run. The weights estimate allocation volume during the sample window.

The four longest intervals contained 167 of 200 main-thread samples in the economy path on 0.7.0 and 129 of 153 on 0.8.0. The worst interval fell from 1,072 ms to 923 ms in these recordings. The rebuild remains one component of the stall. Ordered market updates, scripts and entity iteration still consume substantial time. The recordings cannot isolate the causal effect of a single optimization.

## Validation and stability

The separate [normal](results/R8NormalShadowAudit.csv), [dense](results/R8DenseShadowAudit.csv) and [combat](results/R8CombatShadowAudit.csv) validation runs reported zero numerical mismatches. The normal and dense runs checked 107,790,783 orbital rates, 2,802,064 tactical distances and 14,190,473 market-list insertions. The battle checked 7,209,694 grid results including projectile sweeps. A validation run always keeps the engine result. The [91 automated checks](results/Verification8.csv) also ran on the release candidate.

The [duration audit](results/R8Duration.csv) counted **2 h 3 min 14 s** of advancing simulation across 14 launches of this exact build, including validation and stress runs. The [save audit](results/R8Roundtrip.csv) verified two consecutive saves and reloads in three fresh JVMs. The last JVM ran for 125 minutes and recorded 1,521,854 frames. Its campaign advanced for 91 min 41 s of sampled intervals. The audit excluded 1,969.6 seconds of paused or static observations and 27.0 seconds in sampling gaps. The campaign stayed paused near the end. The FPS comparison excludes this launch because its full-window average includes paused frames.

The two longest frames lasted 11.84 and 12.23 seconds. The [save log](results/R8Autosaves.csv) shows the game spending 10.88 and 11.57 seconds saving within those frames. The main thread used 11.64 and 12.13 seconds of CPU time in the same two frames. These stalls are distinct from the shorter economy stalls measured above. The agent leaves game saving and serialization on the game thread.

The first harness guarded explicit loads and saves. An automatic save in the longer test changed the shared Windows Continue preference to a lab slot. The original selection was restored against its pre-test hash. The updated test harness also checks for lab autosaves at campaign observations and on exit. This change affects test tooling only.

A [separate 44-minute test](results/R8GuardDuration.csv) ran the same agent and profile with the updated harness. The campaign advanced for 43 min 41 s of measured intervals. An autosave occupied 11.49 seconds of a 12.72-second frame. The harness automatically restored Continue, the campaign kept advancing and the original preference matched its pre-test hash after exit. The 166 monitored source files, including saves, launcher settings, active agent files and enabled mod list, matched their original hashes.

Across both test series, the release JAR recorded **2 h 46 min 55 s of active simulation over 15 launches**. No single campaign advanced continuously for two hours. The two long tests contributed 2 h 15 min 23 s together. The remaining coverage includes short comparison, validation, battle, stress and save tests. None of the 15 launches crashed or reported a numerical mismatch. The stability totals exclude controls and alternate builds.

## How to interpret these results

The isolated Windows 11 copy used an Intel Core Ultra 9 290HX Plus, 24 physical cores, 32 GB of RAM, Java 28 build 29 and Starsector 0.98.5a-RC10. The 330-mod configuration used the same launcher order, 1280 × 800, VSync off and a 240 FPS limit. The test copy disabled background idling so a paused save could start without focus. The active installation and source saves were separate.

The harness measured successive game frames in a fresh JVM per run. Each low is the reciprocal of the mean interval among the slowest 1% or 0.1% of that run. Tables take the arithmetic mean of run summaries and the maximum single interval for the worst frame. FPS runs excluded profiling and validation. A no-agent control removes Parallel Sector alone. The agent preserves the engine’s simulation frequency and callback order.
