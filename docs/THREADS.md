# How much of the campaign runs on another core?

The [Windows CPU probe](results/WorkerCPU.csv) measured 125.001 seconds of a normal-speed campaign on the 24-core test machine. The 0.7.0 Adaptive profile ran with the installed gameplay mods, using the same copied save as the normal FPS tests. This probe and the stall recording below used the [earlier configuration](results/PackVersions.csv) with GraphicsLib 1.12.5.

| Thread | CPU seconds | Average share of one logical CPU |
| --- | ---: | ---: |
| Main game thread | 122.078 | 97.66% |
| Orbit worker | 1.203 | 0.96% |
| Two weather workers together | 0.344 | 0.28% |
| Fleet and proximity worker | 0.125 | 0.10% |
| Market worker | Below timer resolution | 0.00% |
| **Observed Parallel Sector workers** | **1.672** | **1.34%** |

The agent does run calculations on other threads. CPU time remains heavily concentrated on the game thread. At job entry the Windows processor number varied, including 21 distinct processor numbers for the orbit worker. This describes thread migration over the whole session. It cannot establish how many cores ran simultaneously. The OS is free to schedule the threads. This table excludes renderer workers, unrelated mods, compiler and garbage collector threads. The two combat workers had no active combat during this interval.

The test agent read the JVM thread CPU counters at the start and end of the simulated interval. It also sampled GetCurrentProcessorNumber at frame and job entry. This costs some time. The market worker ran 435 jobs but the CPU counter did not advance by a Windows timer tick. Job elapsed time in the normal agent logs can include time descheduled by the OS. It is a different measurement. No comparison of FPS uses this probe.

At 170 FPS even a reduction of a few tenths of a millisecond per frame can increase throughput without lowering the main thread's utilization. The game immediately starts another frame until the limiter intervenes. The informative quantities are CPU milliseconds per frame, the actual frame rate and the length of the slow frames.

## Recurring stalls

A separate 200-second run of the 0.6.0 Combined reference used Flight Recorder. The [stall sample table](results/StallSamples.csv) covers seconds 10 through 190. This trace locates work on the game thread. Its timings are excluded from uninstrumented comparisons.

| Frame end | Duration | Samples inside Economy.advance | Total main-thread samples |
| ---: | ---: | ---: | ---: |
| 91.934 s | 856 ms | 37 | 49 |
| 133.797 s | 1,334 ms | 62 | 74 |
| 144.983 s | 1,105 ms | 58 | 70 |
| 155.900 s | 767 ms | 36 | 48 |

The economy was present in 193 of the 241 main-thread execution samples in those four stalls. Commodity market construction appeared in the first two. Demand candidate selection and commodity specification lookup appeared prominently in the latter two. The four frames cost just over four seconds. Concurrent GC activity was present, but the longest logged stop-the-world pause in that measurement window was 0.324 ms.

Across the full window, 2,054 of 10,754 samples had HashMap.getNode as the top frame. Callers included campaign memory, faction relationships, object membership and commodity lookups. These serve different stateful systems. Replacing them with one shared, long-lived cache would be unsafe. In particular, updated faction relationships and replaced commodity specifications must be visible immediately. Ordered callbacks and mutations are still serial. No game tick or callback is delayed in an effort to distribute the stalls across frames.

The release batches independent faction-weight reductions, reuses immutable key text and reduces temporary fleet storage. The trace alone cannot attribute an improvement to those changes. The matched direct runs measure their net effect together with the rest of the profile.

The CSV lists inclusive counts among the highest-ranked sampled methods. Categories overlap. A blank means that method did not appear in the printed ranking. The Java tool aligns the JVM start-time event to the frame harness's uptime marker. Boundary assignments are approximate within a few milliseconds. See the [reproduction instructions](../tools/live/README.md) for both diagnostic modes.
