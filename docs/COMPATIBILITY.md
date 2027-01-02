# Compatibility and validation

## Checks for 0.8.0 on Windows 11

The [91 integration and replay checks](results/Verification8.csv) use RC10, the bundled JDK 28 build 29, the Windows launcher agents and five grids extracted from copied campaigns. The launcher fixture, seven offline evidence tests and offline Continue checks are separate. See the [stability and save results](RELEASE8.md#validation-and-stability) for the long campaign and autosave coverage. See [the trial procedure](../tools/live/README.md#windows-080-trials) for the exact control and timing rules.

The tested order keeps AFAP 0.5.1 ahead of Parallel Sector and StarsectorPrepatcher 0.25.1 after it. The AFAP installation directory still uses an older version string. Its metadata reports 0.5.1. The existing PatchLib warning for ExpertAuxiliaries also appears in earlier controls. The test harness checks that the economy grouping, fleet selection, memory and encounter patches continue to apply. A proposed shortcut for empty memory was dropped when the fixture caught a conflict.

With automatic scheduling, four detected physical cores select one weather worker, a minimum of 32 fleets and 96 combat bodies. Eight physical cores with at least four in the highest performance class select one weather worker, 16 fleets and 32 bodies. Other dedicated workers sleep when idle. These are scheduling tests, including cases with and without simultaneous multithreading. Only the 24-core machine supplied live FPS measurements.

The new tests check orbit rates and changed inputs, early and delayed fleet work, localized system names, market-list ownership, reentrant candidate queries, generation wrap, interrupted predictions and late or stale weather strips. A control and validation run keep the original engine results for comparison. The live tests cover the observed mod configuration and sampled campaigns.

## Checks for 0.7.0 on Windows 11

Java 28-beta+29 built the same agent twice on the Windows 11 test machine. The direct game trials used the same JAR with Starsector 0.98.5a-RC10. The [measurements](RELEASE7.md) distinguish the original and updated installations. The [launcher manifest](results/PackVersions.csv) lists the three version changes. Linux and Steam Deck were outside the 0.7.0 test scope.

The first integration run passed 61 checks. The extended run added the optional mod and numerical benchmarks. All [91 named checks](results/Verification7.csv) passed, along with the launcher and evidence collection test. The test harness intentionally causes failures in the safety fixtures to check fallback behavior. Both runs used the same build. To repeat the extended run with the bundled JDK on PATH and the five grid files under work/grids, run

```powershell
python tools/verify.py D:\Starsector\Starsector --chain --pack --campaign-benchmark --lookup-benchmark --mod-benchmark --benchmark --steps 5000 --grids work/grids
```

* Weather validation compared 182,607,081 output cells across 3,105 cases, including five grid files extracted from local saves. The separate lifecycle fixtures completed 5,000 steps each.
* The grid oracle compared 1,579,947 ordered object references across 8,000 queries. The Adaptive batch fixture also compared projectile sweeps, circular orbits, fleet distance lookups, proximity indices and commodity totals. The launcher identified 24 physical cores and eight fast cores in two performance classes. The selected weather pool had two threads.
* The frame pacing fixtures exercised interruptions, negative arguments, elapsed-time arithmetic including timer wraparound, and a delayed failure of the native timing path. The batch fixtures required native timer initialization. There is no guarantee of uniform wakeup latency under load.
* The launcher chain checks kept 37 Prepatcher applications in the main fixture and 16 in the campaign fixture. The live launcher still logged a shader transformation rollback and missing weapon warnings with the agent absent. The numerical checks apply to the instrumented calculations. They cannot establish that every script in the mod set behaves identically in every campaign.
* Two linked save and reload cycles used the earlier configuration. The updated installation ran a normal and accelerated campaign, the generated dense system and a heavily modded battle. The [save checks](results/SaveContinuity.csv) cover clock continuation and the newly written slots. No late-game save was available. The generated encounter exercises large fleet counts without reproducing mature diplomacy and economics.

The player configuration is `adaptive.properties`. The shadow configurations are for correctness checks only. The [scheduling notes](SCHEDULING.md) describe the conditions for accepting each result and falling back to the game.

## Checks for 0.6.0

Java 28-beta+29 on the active Windows installation saw 24 logical processors. All 59 verification cases passed with the RC10 engine and the copied launcher chain. Two builds of the agent produced the same SHA-256. The test command was `python tools/verify.py D:\Starsector\Starsector --chain --pack --grids work/grids --campaign-benchmark --lookup-benchmark --steps 5000` with the game's JDK first on PATH.

* Each weather equivalence pass exercised 3,000 generated inputs plus 105 cases on five saved grids, comparing 182,607,081 output cells to the engine in an independent class loader. Saved grids also passed an encode and decode round trip. Two separate synthetic lifecycle tests ran 5,000 steps apiece.
* The new batch fixture exercised separate current and distant orbit histories, a return to a previous group, stale radians and changed grid geometry. Both modes matched 1,133 eligible directions and 1,260 cell ranges. It also exercised custom map and set behavior, missing keys, present null values and interrupted waits. The mod fixture tests direct demand-source access.
* The separate [campaign validation](results/BalancedShadowAudit.csv) and [combat validation](results/CombatShadowAudit.csv) used the same release JAR as the direct comparisons. See [worker counts](results/BatchWorkers.csv) for actual coverage. The campaign used the local mod pack and a copied save. The automated battle used the rendering agents without gameplay mods. Neither constitutes testing every modded battle or a long campaign.
* Native timer support was exercised on Windows with the launcher's existing native access setting. Linux and Steam Deck were not tested. The optional timer falls back when unavailable.

All 17 release comparison and validation sessions reached the end of their test state. Each of the eight campaign sessions logged the same Prepatcher rollback for `org/dark/shaders/util/TextureData`, including both controls with Parallel Sector absent. No other pipeline rollback appeared. No combat session logged a rollback. The existing shader warning remains unresolved. This work made no changes to the shader, other mods, or the original game installation.

The validation profiles keep original results for shadowed numeric and collection paths. Some settings, including memory specialization and frame waits, execute directly even during validation. Use a disposable copy for compatibility testing. Fingerprint checks cannot anticipate changes made to a class later by another transformer.

## 0.5.0 checks

On Windows with the installed Java 28 build and RC10 launcher chain, 55 checks passed with --chain --pack --grids work/grids --campaign-benchmark --lookup-benchmark --steps 2000. The five grids came from the available local campaigns. The existing engine and campaign fixtures still matched the sets of 37 and 16 Prepatcher applications respectively. The new fleet fixture runs separately. Two builds produced the same JAR.

FleetSearchTest submits batches of 512 real RC10 fleet instances allocated without constructors and initialized with position vectors. For each of 100 seeded rounds it compares 511 distances bit for bit with the engine method. The live and validation profiles each matched 51,100 distances. The test also covers equal positions, threshold equality, changed operands, bounds, a custom collection with an observable size method, nonfinite input, a second caller, an unfinished batch, and an injected discrepancy in a disposable JVM. Its explicit wait exists only in the test. The game thread never performs that wait.

Only exact ArrayList, CampaignFleet and Vector2f instances are eligible. A different loader, engine, class fingerprint, instruction pattern or a missing helper dependency can leave a path inactive. The system does not validate later third-party bytecode edits to the same math. Use the validation profile on a copy before enabling the tactical worker in a new installation. See [live results](FLEET.md) for coverage and limits.

## 0.4.0 checks

The Java 28 Windows suite ran with --chain, --pack, --lookup-benchmark, --campaign-benchmark, five extracted grids and 5,000 lifecycle steps. The original engine and six launch modes each produced the same 37 Prepatcher applications. A separate campaign fixture exercised the original, next-shadow and next profiles with the same 16 applications each. These counts refer to different class sets. The verifier compares the sorted patch identities in each set.

CampaignTest covers live relation removal, symmetric creation, nulls, key collisions, Unicode IDs, a custom map recording key identities, system renames and Turkish casing. It changes orbital targets, exercises overrides and checks a lighting sequence where the first and second getter calls return different objects. The tested agent never transforms BaseLocation. Discarded prototypes caused a Prepatcher rollback there. The orbit change instead targets the callee and retains the original interface fallback.

PacingTest verifies the pinned fr.jar method, both 20 and 60 requested milliseconds per second, budget exhaustion and renewal, timer recovery, a minimum one-millisecond active wait, thread interruption, and ordinary handling of negative and zero durations. Disabling framePacing restores the original Fast Rendering path on the next JVM launch. This feature applies wherever the renderer calls that limiter, which can include title screens and combat. Only normal-speed campaign play has measured FPS data for this release.

Use next-shadow.properties on a disposable save first. Check the log for both text comparisons, weather, system names, market lists, fleet selections, view identities and demand sources. A zero count means the workload did not exercise that path. The typed orbit change has functional coverage and a verified class transformation, without a live dual invocation. Other versions of the pack, long campaigns, combat performance, Linux and Steam Deck have no new validation in this release.

**Experimental build for 0.98.5a-RC10 only.** Both local game trees reported RC10. The user chose the active Windows installation. RC8, future hotfixes, other languages with changed bytecode, Steam Deck and Linux remain untested. The code uses JDK libraries without OS-specific affinity or native dependencies. The supplied Windows agent-chain fixture depends on specific installation paths and versions.

## What was exercised

**Development validation before final tuning.** Before the final comparison cache and weather backoff changes, the isolated Windows campaign with Nexerelin and the installed mod pack ran 90 seconds at the game's own 2× setting using mod-shadow. The following values are shutdown totals across that JVM, including load. The original calculations remained authoritative. No listed check reported a mismatch.

| Check | Count | Detail |
| --- | ---: | --- |
| Weather | 9,633 updates | 206,639,223 cells. 2,805 lookahead hits across 48,769,135 cells. |
| Market snapshots | 79,171 lists | 32,618,452 references compared by identity |
| AoTD demand sources | 10,718,180 | 10,717,874 empty maps and 306 ordered keys |
| Roider selection | 13,137 selections | 14,752,851 input lists |
| Roider views | 14,738,592 | 1,122 misses. No custom backing list admitted in the regression fixture. |
| Lowercase conversion | 91,627,802 | 91,570,731 cache hits |

The worker issued 3,429 strips and spent 348 ms in speculative calculations. 881 strips failed an input comparison and 106 calls encountered a busy worker. Those updates were computed immediately. No call fell back to the engine because of an invalid shape or failed worker. The last accepted strip was consumed 21 ms before shutdown. The synchronous worker path had zero calls in this session. Totals do not isolate startup time or imply an end-to-end FPS gain.

After the final isolated session the five original campaign.xml files, their five descriptors, and five engine or rendering JARs were byte-identical to the pre-test copies. The original Continue destination was also verified. Parallel Sector was never installed in the active copy. Logs from both the direct controls and candidates contain the previously observed GraphicsLib and AoTD warnings below.

The remaining matrix includes earlier build coverage. A result from a prior build only describes the behavior exercised at that time.

| Area | Evidence | Boundary |
| --- | --- | --- |
| Java and loader | Windows, Temurin 28-beta+29-ea, 24 JVM processors, Mikohime | The default system Java on this PC was too old. The requested 28-thread i7 was unavailable. |
| Fast Rendering 1.1.1 and FR Resource Cache 0.6.1 | Both loaded in the isolated game runs. The FR render thread appears in JFR. | The headless chain alone loads no textures. A successful transformer pass alone cannot validate rendering. |
| AFAP 0.5.1 and StarsectorPrepatcher 0.25.1 | Original, bare, explicit defaults, profile, validate, measured and optimized integration runs retained the same 37 Prepatcher applications on classes reached by the fixture. | Those counts cover a subset. Full game loads additional classes, scripts and patches. Keep the observed agent order. |
| Nexerelin 0.12.3d | Real ReinitScreenScript dispatch in the fixture. Live copy loaded the existing modded campaign, advanced the clock, invoked economy and strategic AI scripts, and processed fleet events. | No claim of a completed campaign or comprehensive behavior coverage. |
| Mod inventory | The local audit examined 272 JARs under 329 enabled mod folders. Diable ArmAonics-1.5.2/DiableArmaonics.jar also contains the Misc class. | Engine integrations require matching system-loader bytes. The two opt-in mod integrations explicitly check their mod loaders. Directory and class presence do not prove that every mod or feature executed. |
| Combat | A 30-ship mission with ten carriers, fighters, projectiles and missiles ran with gameplay mods disabled and with the full pack in shadow mode. | The two environments have different agents and JVM options. Compare modes within an environment only. |
| Campaign data | Five real RC10 save grids, 1642 × 1042, decoded and replayed using the game API. The full game loaded a copied level 6 campaign. | Characters in these slots are levels 1–6. No established late-game sample. |
| Gameplay-mod-free campaign | RC10 generated a new sector in the copy. A two-ship fleet traveled in hyperspace from (11500, −12000) to about (17000, −12000). Validation checked 1,775 weather updates, 550 name conversions, 13,454 grid queries and 1,771,537 bounded angles with zero discrepancies across the launch. | Logging, Fast Rendering and its cache remained active. A first-entry tutorial paused part of the 80-second run, so it is excluded from FPS comparisons. |
| Longer and accelerated operation | The lifecycle test advances the real automaton through small, zero and large time steps, rollover and serialization. The reloaded campaign used the existing 2× fast-forward setting. | No extended gameplay soak or controlled dense-sector sweep. The modded campaign started with 25 fleets in the local system. |

## Accuracy checks

The 0.3.0 Windows test run used JDK 28, five local grids, 5,000 lifecycle steps, --chain, --pack and --lookup-benchmark. Both lookahead modes passed 3,105 oracle comparisons covering 182,607,081 output cells each. These randomized windows seldom follow the next predicted column. The dedicated lifecycle run accepted 1,256 predicted updates, completed 54 buffer exchanges and validated 2,324 outputs with no fallback or mismatch. A blocked-worker test forced a late result. Mutations of the two halos and prior destination forced stale results. All three paths returned the current tick's correct output. The integrated validation fixture compared 273,092 system-name decisions with 222,549 cache hits and no discrepancies.

The market test runs in three fresh JVMs with original, shadow and compact behavior. It uses real Market bytecode and verifies empty, short and long snapshots, order, object identity and output mutability. A custom map clears the registry during the first commodity lookup. No lookup is skipped or replayed. The validation run compared 478 values across ten lists. The private list reuse assumes RC10's precise bytecode and standard ArrayList behavior. The public result can have different spare capacity.

The launcher fixtures cover an installed agent, renamed JARs, quoted paths, incompatible recording profiles, combined arguments and original agent order. These tests require PowerShell 7 on Windows. Only the launcher's known argument layout is supported.

* **Weather** — separate class loaders compare a stock engine instance with the transformed one. The comparison covers the input array, whole next array and cursor. The five-grid test includes 3,105 calls and 182,607,081 output cells including unchanged columns. The validation run checked 2,674 computed chunks, with 15 parallel submissions and 124 fallbacks. Tests include arbitrary integer states, dirty next buffers, non-finite increments, cursor overflow, tiny dimensions, boundaries and a subclass that changes neighbor counting.
* **System names** — the chain test calls the actual CampaignEngine method against 500 constructor-free fixture systems. It changes locale, IDs, names and order, and exercises duplicates, Greek and Turkish characters, hash collisions, null queries, long strings and misses. In 0.2.0 validation 668,912 comparisons included 661,640 hits with ordered slots, up from 512,342 previously. No sector or entity is held in this cache.
* **Mod adapters** — the local fixtures load Roider Union 2.3.2 and AoTD Theory of Toolbox Scheduler Fork 2.0.2-spp3 with Ashlib 2.3.1. They compare 8,000 fleet selections across 583,897 inputs and 10,000 ordered source maps with 90,466 keys. The actual repository test covers mutation, clearing, replacement and readResolve. Only these exact mod classes and versions were examined. Prefer the campaign profile for other packs. A separate wrapped-list fixture rejects any indexed getter and counts the one expected toArray call. The repository test also rejects a custom backing list on admission.
* **Grid** — 8,000 oracle queries compared 1,579,947 ordered references across mutations and nested queries. Validation checked 4,057 identity queries and delegated 3,943 queries with custom semantics. The tested RC10 Ship, Missile and BallisticProjectile classes use Object equality and hash codes.
* **Angles** — 42,423,030 bounded comparisons in the isolated math validation run. The surrounding test compares results with the two-remainder formula across ordinary values, random bit patterns and exceptional floats.
* **Failure handling** — the Safety fixture deliberately alters class bytes, aliases buffers, injects a wrong result, shuts down a worker pool and supplies unsupported dimensions or bounds. The intentional discrepancy must be logged and leave engine output intact. Other validation tests require zero discrepancies. A missing engine version skips startup.

The optimized live run wrote a fresh, separate slot using CampaignGameManager inside the workspace copy. A separate validation JVM loaded that slot with the same clock timestamp as the new descriptor, 30 fleets in the system and a working campaign clock. Normal launches advanced roughly 25.6 million clock units per three real seconds. The reload reached roughly 51 million per three seconds in steady fast-forward stretches. This exercises the normal speed multiplier. The production agent never changes this flag.

The 0.2.0 weather lifecycle run completed 50,000 advance calls, 518 buffer swaps, 125 serialization round trips and 25,080 validated computations. It processed 886,877,460 cells with 96 parallel batches, no fallback and zero mismatches. The engine's interval timing can vary between runs. Each of the seven launcher configurations also completed 50,000 steps. A warning about an unavailable Windows PDH index appeared in headless JFR runs. The thread CPU counters and frame events were available. External OS performance counters may be incomplete.

Shadow testing checks the selected outputs. It cannot establish deterministic equality of entire simulations, RNG streams across independent launches, thread safety of unrelated mods or absence of all rare errors.

## Observed conflicts and precautions

1. The first experimental timer on BaseLocation collided with a Prepatcher transformation. That timer was removed. The agent still times calls into locations from CampaignEngine. No location script timer is installed there.
2. A trial with different VM verification options failed during Janino loading of LightBallisticsIntegration. Restoring the original modded Mikohime launch settings allowed the game to load. The shipping agent neither changes those options nor requires adding verification-disabling flags. Keep the working launcher's settings. The agent also checks its own output with ClassFile.verify.
3. The pack logged a Prepatcher rollback for GraphicsLib TextureData and an AFAP PatchLib skip for ExpertAuxiliaries. Both also appear in pre-existing installation logs. These remain unresolved pack warnings. They are distinct from Parallel Sector rejecting an unknown class.
4. Unfamiliar class bytes or a different loader leave a hook out. Check the session log after entering the relevant game state. Do not add hashes merely to silence this guard. Another agent transforming a class later can invalidate any assumption made here.
5. Use disposable saves first. Validation runs extra calculations, the profiler collects local JFR data, and enabling both can increase CPU and allocation costs. The optimized profile disables JFR. Disable individual modules with their off value, restart, then remove the launch argument to eliminate the whole agent. If a problem appears, retain the RC build, settings, agent order, module modes and redacted logs.
6. The agent never changes save serialization. A campaign with Prepatcher-compressed saves still needs the relevant reader. Test tools, especially the timed live harness, are separate from the shipped agent. Its test-only JVM exits automatically and can be configured to write a new slot inside the disposable copy.
7. AoTDPostImmigrationTradeSnapshotTask logged an incomplete manual-step snapshot while loading the test save. The same warning occurred without Parallel Sector and with both campaign configurations. This remains an existing pack warning. The demand hook targets the later trade event scan, and does not handle snapshot publication.
8. The plain engine classpath rejected a method name in the obfuscated BaseCampaignEntity when the separate fleet benchmark ran outside the normal launcher. Run the replay through --chain to include the tested launcher agents. No VM verification setting change is needed for this fixture.
