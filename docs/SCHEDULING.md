# Scheduling and correctness in 0.7.0

These changes target the Windows 11 RC10 launcher chain. Each profile is read once at JVM startup. A feature that needs an unrecognized engine class stays on the game path. The approved class file hashes are listed in `rc10.tsv`. All changes are in memory for that launch.

## Which code runs on each thread?

| Work | Game thread | Worker | Reuse condition |
| --- | --- | --- | --- |
| Commodity reach | Build both original maps and ask every ordered pair of factions about hostility | Sum the first half of the completed rows while the second half is collected | This constructor's own rows and weights are complete before publication |
| Fleet visibility | Read locations, invoke abilities and sensors, run tactical decisions | Calculate distances and range comparisons, index distances by coordinates | Same live endpoints. Range comparisons additionally require the same radius, range and edge |
| Weather | Copy each requested strip and publish it at the normal tick | Evaluate a predicted strip | Every input, both halos and the previous destination match |
| Circular orbits | Read live orbital inputs, invoke the original callbacks and apply motion | Compute predicted directions | Exact live trigonometric input |
| Moving projectiles | Read two endpoint fields on known rays, build the grid and issue real queries | Calculate midpoint, extent and four grid indices | Both center coordinates, both extents, both grid origins and cell size match |
| Collision bodies | Classify, query, remove, filter, iterate and resolve collisions | Compute four grid indices for each rectangle | Same seven grid operands, including for consecutive remove and query calls |

All new asynchronous jobs use preallocated primitive arrays. A missed deadline falls back locally without a wait. The synchronous large-weather path in the older code has its own bounded barrier. Background jobs neither run arbitrary scripts nor hold references to game entities. Rendering, OpenGL, mutations, ordered callbacks, saves and progression stay on the owning thread.

## Campaign

The commodity reach constructor starts with a fresh, ordered faction weight map. Only rows of 8 to 256 exact RC10 factions with integer weights are eligible. Each row records a bit per hostile column. Self is skipped in the original loop. A worker reads the immutable first half for batches of at least 24 factions. The suffix remains exclusively owned by the calling thread. On a late result, the caller can read the same immutable prefix independently. A new job cannot overwrite either buffer while a worker is using it. The result map keeps its original zero entries and receives one integer update per nonzero row. A nested or foreign-thread constructor uses the ordinary loop. Validation keeps the original updates and compares every finished row.

The adaptive fleet path learns the unmodified list on a first encounter. It schedules a subsequent prediction when the same observer passes the interval gate. Only weak references to the observer and list are retained in the hint table. The visibility code still sees the actual list. An additional bounded hash index covers nine distance calls in the tactical method, in either operand order. The hash selects candidates only. Live coordinates establish validity. No second worker or quadratic distance matrix is needed. This leaves the existing encounter and snapshot changes in BaseLocation intact.

The fleet worker publishes distances in completed groups of 32 before constructing the coordinate index. A visibility check can consume a finished group without waiting for the remaining predictions. A busy buffer stays unavailable for new work until the complete job finishes.

With `fleetBuffers=true`, one scratch list is local to each call to CampaignFleet.advance. Only the exact hull variant implementation can receive it, and only at the immediately following getAllMods allocation. The caller exhausts the previous iterator before the list can be used for the next ship. Nested fleet callbacks have separate local slots. All other callers still receive fresh lists. Every hull mod is looked up again for each ship.

The adaptive relation key table keeps up to 32,768 immutable text triples per participating thread. It does not cache the relationship value. A lookup still reads the engine's current relations map. The regular profile retains its previous 4,096 slots.

## Worker sizing and waits

With `adaptiveScheduling=true` and `workers=auto`, Windows CPU set records identify core groups, SMT siblings, efficiency classes and allocations to other processes. A missing or malformed response falls back to a conservative estimate from the JVM processor limit. There are no affinity, process priority, registry or power policy changes.

* Fewer than four logical processors or three usable cores disables numerical workers in auto mode.
* Larger processors with at least 12 cores and six cores in the highest efficiency class permit two weather threads. Other eligible processors use one.
* At least eight cores and four in the highest class select a 16-fleet threshold, 32-body combat threshold and two-strip lookahead. Smaller configurations use 32 fleets, 96 bodies and one strip. The weather heuristic also respects the minimum tile width and cell budget.
* An explicit worker count overrides automatic sizing. As in prior versions, the count controls weather parallelism. Each enabled asynchronous service has its own dedicated thread. Zero disables numerical workers.

The adaptive weather predictor reassesses each grid after 16 submissions. Fewer than eight accepted strips triggers a cooldown starting at 128 calls and doubling up to 4,096. A productive interval clears the penalty. Replacing a grid clears the previous grid's scheduling history. The normal serial kernel still runs on time when speculation is suppressed.

The high-resolution Windows delay uses a monotonic start time. If creating, arming, waiting on or closing the timer fails, the standard sleep covers only the remaining interval. An expired request incurs no further sleep. Interrupted callers still receive an interruption. A failed timer is retired for future calls.

## Combat

`projectileSweeps=true` requires `combatBatch=validate` or `combatBatch=parallel`. At least four supported rays must be available before the additional job is offered. Access to the local field names is derived from the pinned RC10 getters. The original getters still execute. The first body supplies the initial grid axes. On later frames the worker can start as soon as the game retrieves its list of rays. Previous axes are speculative and must exactly match the live grid. A square query uses the ordinary body path. Unsupported rays and misses retain normal grid math.

The collision scan already produces three private lists. Parallel Sector sizes the final list once from these three lengths and appends in the original shielded, other, projectile order. This removes three temporary arrays otherwise created by addAll. Duplicate objects and insertion order are preserved. The engine owns every list and collision response.

## Interpreting the counters

A submitted job can finish successfully after the caller has moved on. Compare ready and late counts at the consumption site. The ratio of matching inputs to attempts is a different measure. One weather job can supply multiple strips, and one collision job can answer many queries. A zero discrepancy count is meaningful only alongside a nonzero count of checks in a validation run. Timing comparisons use the live path with independent frame markers and profiling off.
