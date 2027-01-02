# Changelog

## 0.8.0 · Earlier fleet scans and orbit calculations

* Adaptive learns the order of fleet scans, uses campaign days to anticipate upcoming intervals and publishes the first eight distances early. AI, sensors and callbacks still execute in game order.
* The orbit worker calculates angular speed and direction from private histories. Swapping buffers removes the previous frame's bulk copies. Live operands and the engine's original rounding order guard each result.
* The economy rebuild uses a single lookup to create small location buckets and can reuse lowercase text for private keys. Public lists remain independent across rebuilds.
* Weather prediction targets the common pair of equal-width updates first. Longer sequences can use a wider window and extra lead after a late result.
* Combat can consume completed prefixes before the full grid index is ready. Generation tags avoid repeatedly clearing the candidate lookup table.
* The Windows harness checks the archived 0.7.0 control, records additional worker statistics and separates CPU and allocation samples inside economy updates. Campaign tests also check the shared Continue preference after automatic saves.

## 0.7.0 · Windows scheduling and campaign batches

* Added an optional numerical reduction of commodity reach totals. The engine still performs every hostility test in order.
* Published completed tactical distance groups earlier and reused the same distances for nine more tactical lookups. Kept the encounter changes in the installed launcher chain intact.
* Added hardware-aware thresholds, a weather cooldown for unproductive grids and a larger immutable relation-key cache in Adaptive.
* Reused a local hull-mod snapshot buffer between ships in the pinned campaign loop. Each nested call owns separate storage.
* Projected moving ray bounds during grid construction. Rechecked all seven live inputs before use. Reduced duplicate grid probes and temporary collision-list allocations.
* Fixed the high-resolution timer failure path to sleep only for the time still owed. Required successful native timer initialization in Windows validation.
* Extended the isolated Windows harness with independent save slots, generated fleets, long-run measurements and per-stall JFR attribution.
* Split the two-file player archive from the full developer distribution.
* Measured 149.4 versus 134.6 FPS across two normal campaign pairs on the updated 330-mod installation. See the [matched comparisons](docs/RELEASE7.md) for variability, slow frames, accelerated play and combat. The ordered economy still causes long stalls.

## 0.6.0 · 2027-01-01 · Campaign and combat batches

* Added bounded numerical workers for circular orbit directions and projectile, collision and target grid bounds. Kept movement, decisions, mod callbacks and damage on the game thread.
* Added separate histories for the current location and the sixty distant campaign groups. The optional tactical scan now issues work earlier and verifies the observer and list again on use.
* Reduced repeated demand-source, memory and hull modification lookups in the pinned RC10 paths.
* Added an optional high-resolution wait for the Fast Rendering limiter on 64-bit Windows, with the existing adaptive path as fallback.
* Added balanced and combat configurations with matching validation profiles, engine fixtures and [measurement details](docs/BATCHES.md). The default properties remain unchanged.

## 0.5.0 · 2027-01-01 · Tactical fleet worker

* Added opt-in fleet.properties and fleet-shadow.properties for the RC10 tactical proximity scan. The previous profiles retain their existing settings.
* Added a single nonblocking campaign worker, reusable numerical buffers, exact position checks, guarded range predictions, validation counters and a fail-closed path.
* Pinned the distance helper in both observed forms. Added tests against the actual engine math, late and stale results, alternate callers and deliberate mismatches.
* Added archived paced controls, whole-run worker reports and a [matched comparison](docs/FLEET.md).

## 0.4.0 · 2027-01-01 · Normal-speed pack performance

* Added bounded text caches for faction relation keys and locale-sensitive star system IDs. Live relation values and market membership are still read by the engine.
* Added typed orbit dispatch inside BaseCampaignEntity with the original interface fallback. The release leaves Prepatcher's BaseLocation loop alone.
* Added an optional one-millisecond wait guard for the tested Fast Rendering Sync.sync class. It starts after repeated late sleeps and periodically retests ordinary waiting. The frame cap stays in place. Active waits have a configurable budget and can cost more power.
* Added fast, paced, next and next-shadow settings. The default with no explicit profile still enables the original campaign name and weather optimizations only.
* Added integration tests, CPU and allocation replays, JFR hot-path analysis and direct FPS comparisons. The live harness now checks the archived release separately and can observe Fast Rendering wait times during a within-session crossover.
* The [benchmark report](docs/BENCHMARKS.md) includes the 330-mod results, timing variation and persistent long frames.

## 0.3.0 · 2027-01-01 · Campaign and benchmark corrections

* Added bounded asynchronous preparation of upcoming weather columns. A full input check guards reuse. Late and stale results never delay advancement. A cooldown limits wasted work when too few results arrive. The default enables this path and keeps the old synchronous threshold for large batches.
* Reused the outcome of string comparisons for recurring campaign queries, checking the live ID or name for every visited system. Added tests for directory eviction, large systems lists and missing names.
* Added optional market snapshot reuse, an empty-map shortcut that preserves all nonempty AoTD snapshots, and demand scan timing in validation.
* Removed extra indexed reads from untrusted fleet wrappers. Verified repository backing lists before allowing indexed access.
* Kept angle and collision modules in individual experiments. The optimized and measured profiles now leave both off.
* Hardened launch isolation, profile checks and build attribution. Added regression cases, individual combat measurements and accelerated campaign results.

## 0.2.0 · 2027-01-01 · Campaign FPS

* Changed the bare launch and ParallelSector.properties to enable the campaign weather and system-name optimizations. JFR and all combat and mod integrations are off by default. Replace old properties files when upgrading. The previous baseline is available as profile.properties.
* Changed the thread-local lowercase cache to follow system scan order. A full input comparison and a locale check are still required for reuse.
* Added optional, fingerprinted Roider fleet selection, weak live fleet views with repository invalidation, and AoTD additional-demand key iteration. Added mod-shadow.properties for comparison and mod-experiment.properties for speed tests.
* Added an independent frame logger to the disposable test harness for controls with Parallel Sector absent, a fresh-sector hyperspace test, isolated copy and argument preparation scripts, and FPS and GC summaries.
* Expanded differential tests, repeated the launcher compatibility checks, and documented the live campaign results, limitations and measured slow paths.

## 0.1.0 · 2027-01-01 · RC10 experimental

* Added a standalone instrumentation agent, a deterministic JDK build and an offline JFR reporter with selectable windows.
* Mapped RC10 campaign, combat, loading, script and rendering paths. Added default-off optimizations and per-class fingerprint checks for stock and observed transformed inputs.
* Added a hyperspace weather calculation with private buffers, ordered writeback, serial execution, optional persistent workers and failure fallback. Raised the default minimum to 1,048,576 active cells after threshold testing.
* Added a bounded system-name lowercase cache after detecting allocation in a live campaign. Existing getters and the original search still run.
* Added a bounded float angle fast path and a compact ordered combat candidate builder with fallback for custom equality.
* Added module validation, startup and shutdown logs, script attribution, tactical pair counters, allocation and thread reporting. Removed the direct BaseLocation timer after a conflict with Prepatcher.
* Added differential tests, failure injection, integration and live fixtures, measured results, safety limits and removal instructions.

The bare agent in 0.1.0 enabled profiling. See [compatibility](docs/COMPATIBILITY.md) and [benchmarks](docs/BENCHMARKS.md) before selecting a mode.
