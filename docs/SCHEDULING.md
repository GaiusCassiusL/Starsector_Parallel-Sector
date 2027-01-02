# Scheduling and correctness in 0.8.0

These changes target the Windows 11 RC10 launcher chain. Each profile is read once at JVM startup. A feature that needs an unrecognized engine class stays on the game path. The approved class file hashes are listed in `rc10.tsv`. All changes are in memory for that launch.

## Which code runs on each thread?

| Work | Game thread | Worker | Reuse condition |
| --- | --- | --- | --- |
| Commodity reach | Build both original maps and ask every ordered pair of factions about hostility | Sum the first half of the completed rows while the second half is collected | This constructor's own rows and weights are complete before publication |
| Fleet visibility | Read locations, invoke abilities and sensors, run tactical decisions | Calculate distances and range comparisons, index distances by coordinates | Same live endpoints. Range comparisons additionally require the same radius, range and edge |
| Weather | Copy each requested strip and publish it at the normal tick | Evaluate a predicted strip | Every input, both halos and the previous destination match |
| Circular orbits | Read live orbital inputs, invoke the original callbacks and apply motion | Calculate angular speed and direction | Radius and period must agree for speed. The actual angle in radians must agree for direction |
| Moving projectiles | Read two endpoint fields on known rays, build the grid and issue real queries | Calculate midpoint, extent and four grid indices | Both center coordinates, both extents, both grid origins and cell size match |
| Collision bodies | Classify, query, remove, filter, iterate and resolve collisions | Compute four grid indices for each rectangle | Same seven grid operands, including for consecutive remove and query calls |

All new asynchronous jobs use preallocated primitive arrays. A missed deadline falls back locally without a wait. The synchronous large-weather path in the older code has its own bounded barrier. Background jobs neither run arbitrary scripts nor hold references to game entities. Rendering, OpenGL, mutations, ordered callbacks, saves and progression stay on the owning thread.

## Campaign

The commodity reach constructor starts with a fresh, ordered faction weight map. Only rows of 8 to 256 exact RC10 factions with integer weights are eligible. Each row records a bit per hostile column. Self is skipped in the original loop. A worker reads the immutable first half for batches of at least 24 factions. The suffix remains exclusively owned by the calling thread. On a late result, the caller can read the same immutable prefix independently. A new job cannot overwrite either buffer while a worker is using it. The result map keeps its original zero entries and receives one integer update per nonzero row. A nested or foreign-thread constructor uses the ordinary loop. Validation keeps the original updates and compares every finished row.

Adaptive learns the current observer, interval tracker and fleet list through weak references. On entry to CampaignFleet.advance it checks the elapsed time and duration of an exact engine tracker. When the next interval appears due, it snapshots coordinates before the AI runs. It can also try up to three later observers in the previously observed order. The prediction uses the campaign clock's days for that frame, scaled for distant systems. Only one forecast can be in flight. This only reads fields. It never advances the tracker, draws random numbers or calls AI methods. If the hint is unavailable, the original interval gate remains the second opportunity to submit. The real gate determines whether a scan happens. The visibility code still sees the actual list. An additional bounded hash index covers nine distance calls in the tactical method, in either operand order. The hash selects candidates only. Live coordinates establish validity. No second worker or quadratic distance matrix is needed. This leaves the existing encounter and snapshot changes in BaseLocation intact.

The fleet worker publishes the first eight distances, then each completed 32-item prefix and the final group before constructing the coordinate index. A visibility check can consume a finished group without waiting for the remaining predictions. A busy buffer stays unavailable for new work until the complete job finishes.

With `fleetBuffers=true`, one scratch list is local to each call to CampaignFleet.advance. Only the exact hull variant implementation can receive it, and only at the immediately following getAllMods allocation. The caller exhausts the previous iterator before the list can be used for the next ship. Nested fleet callbacks have separate local slots. All other callers still receive fresh lists. Every hull mod is looked up again for each ship.

The adaptive relation key table keeps up to 32,768 immutable text triples per participating thread. It does not cache the relationship value. A lookup still reads the engine's current relations map. The regular profile retains its previous 4,096 slots.

### Economy and orbit updates

ReachEconomy rebuilds its location index in market order. For an exact ListMap, the agent combines finding and creating a bucket in a single computeIfAbsent call and starts with capacity for two markets. Every clear still detaches the previous lists. Code that retains one of those lists cannot change a subsequent rebuild. An unknown implementation uses the original add method.

During this rebuild the exact StarSystem getter can reuse immutable lowercase text as a private map key. The cache still checks the input and locale. Public getId calls outside the index retain the original reference behavior. Validation uses the original list insertion and checks each resulting size and final element. Tests also compare order, identity, locale changes, callback counts and retained lists.

The orbital worker takes ownership of the completed local and remote histories. The game thread records into two spare buffers. It never clears or writes a history still in use. The worker computes angular speed with the engine's three divisions in the same order, then predicts the sine and cosine. The two results have independent checks. A new period can invalidate the speed even when an angle still matches. Invalid or unfinished results fall back to the original arithmetic. The worker never sees a live orbit or a vector.

## Worker sizing and waits

With `adaptiveScheduling=true` and `workers=auto`, Windows CPU set records identify core groups, SMT siblings, efficiency classes and allocations to other processes. A missing or malformed response falls back to a conservative estimate from the JVM processor limit. There are no affinity, process priority, registry or power policy changes.

* Fewer than four logical processors or three usable cores disables numerical workers in auto mode.
* Larger processors with at least 12 cores and six cores in the highest efficiency class permit two weather threads. Other eligible processors use one.
* At least eight cores and four in the highest class select a 16-fleet threshold, 32-body combat threshold and four-strip lookahead. Smaller configurations use 32 fleets, 96 bodies and two strips. The weather heuristic also respects the minimum tile width and cell budget.
* An explicit worker count overrides automatic sizing. As in prior versions, the count controls weather parallelism. Each enabled asynchronous service has its own dedicated thread. Zero disables numerical workers.

For small grids the next job can start before the game thread computes a local miss. A new window initially predicts just one strip. The second consecutive request consumes it without launching another job. A third request enables the longer planning window. After a late result in a run of equal-width consecutive strips, the predictor can leave the next one or two strips to the game thread. It never skips the requested update. A width change, jump or generation wrap resets the lead. The 65,536-cell limit still applies to each prediction.

The adaptive weather predictor reassesses each grid after 16 submissions. Fewer than eight accepted strips triggers a cooldown starting at 128 calls and doubling up to 4,096. A productive interval clears the penalty. Replacing a grid clears the previous grid's scheduling history. The normal serial kernel still runs on time when speculation is suppressed.

The high-resolution Windows delay uses a monotonic start time. If creating, arming, waiting on or closing the timer fails, the standard sleep covers only the remaining interval. An expired request incurs no further sleep. Interrupted callers still receive an interruption. A failed timer is retired for future calls.

## Combat

`projectileSweeps=true` requires `combatBatch=validate` or `combatBatch=parallel`. At least four supported rays must be available before the additional job is offered. Access to the local field names is derived from the pinned RC10 getters. The original getters still execute. The first body supplies the initial grid axes. On later frames the worker can start as soon as the game retrieves its list of rays. Previous axes are speculative and must exactly match the live grid. A square query uses the ordinary body path. Unsupported rays and misses retain normal grid math.

The collision scan already produces three private lists. Parallel Sector sizes the final list once from these three lengths and appends in the original shielded, other, projectile order. This removes three temporary arrays otherwise created by addAll. Duplicate objects and insertion order are preserved. The engine owns every list and collision response.

The combat worker publishes the first 16 body bounds and each complete 64-body prefix before the hash table is ready. Removal and query calls check the previous and next bounds in insertion order, with the completed index as a fallback. The collision candidate builder tags its integer buckets by query generation. This avoids clearing a large table on every small query. Counter wrap clears the table. Nested queries use separate storage and each iterator keeps its own object sequence.

## Interpreting the counters

A submitted job can finish successfully after the caller has moved on. Compare ready and late counts at the consumption site. The ratio of matching inputs to attempts is a different measure. One weather job can supply multiple strips, and one collision job can answer many queries. A zero discrepancy count is meaningful only alongside a nonzero count of checks in a validation run. Timing comparisons use the live path with independent frame markers and profiling off.
