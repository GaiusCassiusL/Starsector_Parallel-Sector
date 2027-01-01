# Controlled engine benchmarks

The [live measurements](BENCHMARKS.md) answer a different question. The tables below isolate individual methods on the local Windows machine with 24 JVM-visible processors, JDK 28-beta+29-ea and Shenandoah. Each mode runs in its own JVM. The control has no Parallel Sector agent. Single-module runs have no profiling. The runner rotates the order between samples and rejects differences in the output digests. Figures are medians of the individual run medians. Timing includes the transformations' runtime costs, such as gathering inputs and writing back. Each class is transformed once at load time, outside the timed loop.

## RC10 campaign calls in 0.4.0

The [per-process measurements](results/CampaignBench.csv) compare the unmodified engine with next.properties. Three separate launches per mode used the observed upstream and downstream agents. This table uses the median of the three process medians. For each operation, CampaignBench runs nine warmup batches and times 17 batches of 64 passes over 1,024 entries, or 256 passes for orbit dispatch. CPU thread allocation counters measure bytes per operation. Run the existing verifier with --chain --pack --campaign-benchmark to repeat the test.

| Operation | Original ns | 0.4.0 ns | Original bytes | 0.4.0 bytes |
| --- | ---: | ---: | ---: | ---: |
| Faction relation read | 35.820 | 19.879 | 67.625 | 3.664 |
| System ID conversion and hash | 28.281 | 12.682 | 56.000 | 29.594 |
| Orbit focus lookup | 3.033 | 1.566 | 0 | 0 |

All paired output digests matched. The faction fixture cycles through 181 IDs with three of four queries targeting the player and the rest varying. System names share a prefix and end in decimal digits. For orbit lookup, every seventh entry is an interface proxy. Other entries use the two engine implementations. A production save has different names, hit rates and class mixes. These are synthetic method costs. Multiplying them by estimated live counts will not reliably predict frame rates.

An earlier direct-mapped system ID cache allocated 61.57 bytes per operation on this input. The released implementation spreads numeric suffixes with multiplicative hashing and reuses fixed arrays for metadata. A freshly converted result still has ordinary String identity.

## Campaign weather

[Replay measurements](results/Replay.csv) cover the actual updateCells method, with buffers decoded by RC10 from five saved grids, each 1,642 × 1,042. Time is in microseconds per update. Only the last row reaches the worker threshold.

| Active columns | Original | Serial | Auto |
| ---: | ---: | ---: | ---: |
| 1 | 8.9 | 1.8 | 1.8 |
| 4 | 35.1 | 6.8 | 6.9 |
| 16 | 139.7 | 27.6 | 27.6 |
| 64 | 544.7 | 106.4 | 105.9 |
| 256 | 2179.3 | 451.9 | 445.0 |
| 1642 | 14044.2 | 3126.1 | 2475.5 |

A one-column update saved about 7 µs. A complete pass saved 11.57 ms, including 0.65 ms from using a helper over the new serial implementation. The largest gain came from changing the calculation on one thread. It would be incorrect to multiply campaign FPS by the full-grid speed ratio.

Replay fixes the input, uses the actual next array, resets the cursor to successive offsets with stride 79 and leaves previous output in place. Each size has max(40, floor(32000 / columns)) measured updates and half as many warm-ups with a minimum of 15. A separate oracle compares complete arrays with a fresh original implementation. Fixed buffers, JIT warm-up and same-process cache locality can favor a tight loop. The recorded grids and saves stay private.

In an earlier one-grid threshold sweep the [serial path](results/sweep-0.csv), [one helper](results/sweep-1.csv) and [two helpers](results/sweep-2.csv) took 438, 313 and 606 µs at 256 columns. At 1024 columns they took 1935, 1447 and 2051 µs. At 128 columns one helper reduced the median but raised p95 from 263 to 281 µs, and two raised it to 368 µs. Those runs forced eligibility at 131072 cells. Variability, the cost of waking a thread, and the importance of tail latency led to the more conservative 1048576-cell default. Recheck the crossover on other CPUs and power profiles.

### Saturated helper use

[Thread CPU measurement](results/WorkerLoad.csv) uses the first grid, 100 warm-up passes and 800 complete measured passes. ThreadMXBean recorded 1.781 CPU seconds on the caller and 0.906 CPU seconds on PS-weather-1 over 1.844 wall seconds. That is about 96.6% and 49.2% of one logical CPU respectively. The caller captures and commits the data and does half the arithmetic. Total use was about 1.46 logical CPUs. The test was deliberately saturated. No such large update occurred in the live campaign validation.

## System-name lookup

### Ordered comparisons in 0.3.0

The [final 0.3.0 replay](results/SystemsTest030.csv) measured three original and three optimized JVMs with the same four requests and 500 systems described below. Every optimized median was lower than its corresponding control. The median of run medians was 12,014 ns without Parallel Sector and 1,788 ns with the new comparison cache. Median allocated bytes per lookup were 25,032 and 6.3. The six output digests matched. The correctness fixture checks directory eviction, identical hash codes, the slot limit, missing names and mutable system IDs. This benchmark ran while a game loaded and is sensitive to JIT decisions and machine load.

In the [earlier comparison cache](results/SystemsEarly.csv), the strings “missing” and “System 249” mapped to the same admission slot. Each request could evict the other before it became eligible. That version measured 6,225 ns against 10,876 ns for its control, with 12,000 and 25,032 allocated bytes per lookup. The new admission ring checks pending queries by full content. The change fixes the repeated misses even for identical string hashes. Timings in the two sets came from different processes. Use the control in each set.

### Ordered cache in 0.2.0

[Three more pairs](results/OrderedSystems.csv) used the same 500-system fixture. The median of the three per-process medians fell from 11,999.2 to 2,388.3 ns per lookup. Calling-thread allocation fell from 25,032 to 36 bytes per lookup. All six digests matched. The inputs cycle through three hit positions and a miss. That stable search order favors an array indexed by position. A campaign with frequent renaming or reordering may benefit less. The agent still calls every original getter and checks each string by value.

### Hash table in 0.1.0

The first live trace showed substantial allocation in CampaignEngine.getStarSystem. [Three fork pairs](results/SystemsTest.csv) tested just this new module with the other launcher agents present. The fixture populates a real CampaignEngine list with 500 synthetic names and cycles through hits at indices 499, 249 and 42 and a miss. It uses 40 warm-up and 60 timed batches of 256 lookups. The median of run medians fell from 10,280.1 to 7,524.2 ns per lookup. Allocated bytes went from 25,032 to 5,184 per lookup. Output digests agreed. Results depend on the spelling, locale and cache collision rate. These lookup and helper trials ran while an isolated game was loading, which can increase noise. The repeated test instrumentation and controlled method benchmarks are separate from the game measurement windows.

## Roider and AoTD mod integrations

### 0.3.0

The [current replay](results/ModBench030.csv) uses the same fixtures, three JVMs and rotating order. The Windows headless chain ran during a separate game startup. All output digests agreed within each fixture. Values are medians of the three per-process medians.

| Work per pass | Mode | Median µs | Allocated bytes |
| --- | --- | ---: | ---: |
| 1,122 locations and 482 members | Original copy | 13.84 | 26,200 |
| Same selection | Selection alone | 15.68 | 37,448 |
| Same selection | Selection plus verified live views | 7.66 | 0 |
| 40,000 source maps, one nonempty | Original lists | 641.70 | 1,600,248 |
| Same source scan | Skip empty, copy nonempty | 252.55 | 288 |

The custom-wrapper correction has a measurable cost when live views are unavailable. The selection-only fixture became slower and allocated more than copying. The optional profile pairs both hooks. Retained views in this synthetic loop can survive between calls. Changes to the repository or garbage collection can reduce their utility in play. The demand scanner now executes the original call on every nonempty map. The control allocation changed with JIT optimization of the revised benchmark loop. Compare modes within the same version.

### 0.2.0

ModBench replays the local selection and source-collection operations separately from mod scheduling. Run `python tools/verify.py <game-root> --chain --pack --mod-benchmark`. Each fork rotates order across 70 warm-up and 90 measured rounds. The table gives medians of three JVM medians on the [0.2.0 code](results/ModBenchEmpty.csv). Timing overlaps a separate game startup, which adds noise. Static class loading, fixture construction and result validation happen outside the samples. The methods use the launcher agents and actual engine repositories or AoTD superclass paths with synthetic contents. No other campaign callbacks run in this test.

| Work per pass | Mode | Median µs | Allocated bytes |
| --- | --- | ---: | ---: |
| Visit 1,122 locations, select from 482 members | Ordered ArrayList copy | 16.24 | 26,200 |
| Same selection | Indexed selection | 9.73 | 17,952 |
| Same selection | Indexed selection and live views | 7.47 | 0 |
| Scan 40,000 source maps, one nonempty | Original source lists | 1,003.70 | 2,560,248 |
| Same source scan | Empty shortcut and key view | 402.35 | 264 |

Each fleet sample averages 32 selections with a rotating index and includes out-of-bounds wraparound. Object identifiers are synthetic integers. The warm live-view result depends on JIT escape analysis, retained wrappers and a stable location order. In a game, garbage collection or repository invalidation can force fresh lookups and allocations. The scanner constructs its output set each pass, reads actual flat modifier maps and consumes the ordered results. The one-in-40,000 ratio models the 200 nonempty results in 7,795,040 live calls. The [preceding version](results/ModBench.csv) simply returned the map key set even for empty maps. It took 554.85 µs and allocated 1,280,232 bytes per pass versus 771.90 µs and 2,560,248 bytes for that control. The empty shortcut removes almost all of the remaining iterator allocation. The two sets of control timings differ. Compare variants within each set. Every digest matched within its fixture.

These measurements exclude economy eligibility, market effects and the remaining script body. The results do not imply an equivalent reduction in total script time or whole-frame stalls.

## Combat grid

[Grid measurements](results/GridBench.csv) use RC10's collision grid with seeded synthetic entities with identity equality. Each JVM performs 25 warm-up and 45 measured batches of 1024 rectangular queries per size. A query includes iterating every candidate and consuming its ID. Allocated bytes come from the calling thread's allocation counter. Values are medians across three forks per mode.

| Objects | Query width and height | Original ns | Compact ns | Original bytes | Compact bytes |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 500 | 150 | 81.3 | 64.9 | 172.4 | 75.9 |
| 500 | 800 | 103.2 | 365.7 | 243.3 | 101.6 |
| 500 | 1600 | 222.3 | 271.6 | 348.2 | 120.0 |
| 5000 | 150 | 82.8 | 50.6 | 281.7 | 84.5 |
| 5000 | 800 | 627.4 | 496.0 | 735.3 | 228.0 |
| 5000 | 1600 | 2182.0 | 1511.8 | 1981.8 | 550.3 |
| 20000 | 150 | 255.0 | 164.2 | 530.1 | 165.2 |
| 20000 | 800 | 2502.8 | 1325.8 | 2708.4 | 649.4 |
| 20000 | 1600 | 7551.8 | 4382.2 | 7272.5 | 1976.0 |

The widest dense query used about 73% fewer bytes. **Two sparse workloads regressed** despite lower allocation. The 500-object, 800-unit case also varied markedly between JVMs. These results support keeping the grid substitution optional. Custom equality triggers the original data structure and adds checks. These synthetic populations do not predict a particular fleet size.

## Bounded angle math

[Angle measurements](results/AnglesTest.csv) use actual engine calls with synthetic inputs in [0,360), 65536 calls per batch, 80 warm-up and 128 measured batches per method. Three forks per mode. Times are amortized nanoseconds per invocation. Inlining and vectorization can change those numbers in another caller.

| Method | Original | Fast |
| --- | ---: | ---: |
| Misc.normalizeAngle | 5.133 | 0.586 |
| Misc.getAngleDiff | 12.502 | 4.146 |
| RangeBlockerUtil.getCurrMaxAt | 6.461 | 2.254 |

The accuracy tests additionally include random float bit patterns, negative values, wrap boundaries, subnormals, infinities and NaNs. Out-of-domain calls still use the original remainder logic.

For reproduction see [the integration runner](../tools/verify.py), [test sources](../test/) and [build instructions](../README.md). The CSV files contain the per-run p95 values and output checksums. The small number of forks does not support narrow confidence bounds.
