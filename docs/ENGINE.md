# RC10 engine map

## Additional 0.6.0 call sites

| Site in the verified classes | Use |
| --- | --- |
| CampaignEngine.advance, CampaignClock.convertToDays and the current location timing marker | Start one job per eligible step and separate local from distant history. |
| CircularOrbit.advance(float), rate in local slot 4, currAngle write | Arm one direction lookup and remember the normalized angle for the next visit. |
| prototype.Utils.o00000(float) returning Vector2f | Verify the float radian operand in slot 2 before replacing the Math.cos and Math.sin components. |
| campaign.rules.Memory.getString and loading.specs.HullVariantSpec.getAllMods | Specialize ordinary LinkedHashMap and LinkedHashSet access on the caller. |
| combat.E.A and combat.E.G | Capture the collision grid population, submit before the ray pass and query predicted integer bounds at removeObject and getCheckIterator. The compact iterator remains a separate G$o change. |
| TacticalModule and IntervalTracker.intervalElapsed | Start a speculative distance calculation using weak hints from the previous eligible call. Verify list identity before consumption. |

See [working sets and fallbacks](BATCHES.md). Each transformation is limited to pinned class bytes and checks the shape of the call site.

## Tactical fleet visibility in 0.5.0

| RC10 site | How Parallel Sector uses it |
| --- | --- |
| TacticalModule.advance(float), original offsets 852–862 | After the engine obtains the CampaignFleet list, copy the current observer and fleet positions into reusable float arrays. The original iterator, fleet-point test and self check still run. |
| Same method, offset 1099 | Arm one prediction for the concrete fleet visibility call. Disarm on return. The later interface call is untouched. |
| BaseCampaignEntity.getVisibilityLevelTo, offsets 114–127 | Check the vectors returned by the original location getters. A validated prediction can supply the center distance calculated by prototype.Utils.return(Vector2f, Vector2f). |
| Same method, offsets 132–184 | Observe the radius sum and compare the first range decision with the worker's prediction. Keep every radius, location, sensor and settings call in its original order. The subsequent visibility policy and tactical actions are unchanged. |

The bytecode offsets identify the inspected method bodies before instrumentation. Transformation uses pinned class hashes, method descriptors, owners and instruction shapes. A qualifying result applies only to the two positions that produced it. A worker never returns an enemy, a target, a visibility level or an AI decision.

## Normal-speed follow-up for RC10

| Method | Observed code and decision |
| --- | --- |
| BaseLocation.advanceEvenIfPaused | The first entity pass updates indicators. The second sets the location, reads two lighting overrides, follows orbit parents and assigns a light before advancing each entity. The DistantPointUpdates transformer in the installed Prepatcher also analyzes this loop. A prototype rewriting its calls caused a structural rollback and was discarded. |
| BaseCampaignEntity.getOrbitFocus | Offsets 0–8 handle a null orbit. Offset 13 calls OrbitAPI.getFocus. The typed dispatch is confined to that call. Both built-in circular orbits read a field. Modded implementations can mutate state on each read. |
| FactionManager.getRelation | The first builder at offsets 10–30 creates a string key for the map read. On a miss, two more builders create insertion keys. Only the read key is eligible. ReputationChangeTracker.advance still examines every faction. |
| ReachEconomy.updateLocationMap | Loop offsets 116–185 visit markets in order. Offset 141 obtains a location ID. StarSystem.getId lowercases the current base name. Caching the conversion keeps repeated market and location callbacks intact. |
| Memory.advance | The installed Prepatcher already applies an empty-memory fast path. No competing early return is inserted. |
| Fast Rendering Sync.sync | The renderer replaces both calls to Thread.sleep in BaseGameState.traverse with Sync.sleep. Short frame waits are handled inside Sync.sync instead. It reads the FPS target, computes the remaining whole milliseconds and calls Thread.sleep once. Only that call is eligible for framePacing. |
| Fleet and visibility work | Roider enumerates all locations to select one fleet. Its existing pack-specific view and selector can be used here. The tactical probe saw only 31 consecutive repeated pairs across 286,202 visibility calls. A second spatial index or speculative replay was left out. |

The target here is the installation at D:\Starsector\Starsector. Its Version.versionOnly constant and launcher log both say 0.98.5a-RC10. The second nested installation contains the same release. The installed Java 28 is Temurin 28-beta+29-ea. These findings are build specific.

## What ran on which thread

The static map below comes from JDK 28 javap -c -p -s, a Class-File API scan of calls and monitor instructions, and cross-checks against the game's bundled API source. Bytecode offsets refer to the unmodified Windows JARs. Package names below omit com.fs.starfarer unless specified. Obfuscated identifiers are literal, including class names that coincide with Java keywords. The exact per-class hashes accepted by the transformer are in [rc10.tsv](../rc10.tsv). An extra hash in a row is an observed variant in the FR agent chain. A class without a probe can still appear in the inventory.

| Region | Verified method or instruction | What it establishes |
| --- | --- | --- |
| State machine | com.fs.state.AppDriver.begin in fs.common_obf.jar, calls AppState.init at 30 and AppState.traverse at 76 and 100 | The driver selects a state. One traverse can cover many frames. |
| Campaign and title | BaseGameState.traverse, virtual render(float) at 302, advance at 458, Display.update(boolean) at 496, loop back to 93 | Render and simulation run serially here. The concrete state name distinguishes title from campaign. Background combat during the title can also hit combat probes. |
| Campaign state | campaign.CampaignState.advance calls CampaignEngine.advance at 1465. CampaignState.render calls CampaignEngine.render at 249 or 300 | Time around the outer state includes input, UI and other state work. The two render sites are alternative branches. |
| Ticks | campaign.CampaignEngine.advance, Economy.advance at 189, Hyperspace.advance at 373 and 617, BaseLocation.advance at 419, 728 and 783 | Different paths can step locations and the economy within the same enclosing advance. These are virtual calls, not independent jobs. |
| System lookup | CampaignEngine.getStarSystem(String) iterates starSystems, reads getOptionalUniqueId at 24, uses getBaseName at 35 for a null ID, and lowercases at offsets 38, 48 and 58 before String.equals at 63. | One candidate string and the same non-null query are lowercased on each iteration. The release caches a comparison only for the same query content, locale and current candidate string reference. Every visited system still supplies its current ID or name. |
| Entities | campaign.BaseLocation.advance calls CampaignEntity.advance at 403 and also advances orbits, spawn plugins, memory, background and particles | BaseLocation.getFleets obtains ObjectRepository.getList(CampaignFleetAPI.class), then wraps the live list with Collections.unmodifiableList. A read-only view does not freeze entities or isolate concurrent iteration. |
| Mod scripts | CampaignEngine.advance at 883 and 1005, BaseCampaignEntity.runScripts at 77, BaseLocation.advanceEvenIfPaused at 473, fleet.FleetStub.runScripts | Calls EveryFrameScript.advance(float). Entity dispatch checks isDone, runWhilePaused, pause state and removal. Only the first three call sites are directly timed. The location timer was removed after an observed Prepatcher rollback. |
| Fleet AI | campaign.fleet.CampaignFleet.advance at 228, CampaignFleetAIAPI.advance, campaign.ai.ModularFleetAI.advance | The modular AI calls assignment, tactical, strategic, navigation and ability plugins. None has an implicit thread safety guarantee. |
| Sensing | campaign.ai.TacticalModule.advance calls ObjectRepository.getList, two getVisibilityLevelTo sites, Misc.getDistance and CampaignFleet.getMaxSensorRangeToDetect | The last four sites count ordered receiver/argument pairs when query probes are enabled. The same pair can yield different answers after a mutation. |
| Sensor calculation | campaign.BaseCampaignEntity.getMaxSensorRangeToDetect(SectorEntityToken,SectorEntityToken) | Reads sensor strength and profile, location, transponder flags, extended detection range, flat, percent and multiplicative bonuses and fleet dynamic stats. Squared distance alone cannot replace visibility. |
| Navigation | campaign.ai.NavigationModule.advance reads AvoidData, location, ability and memory. PursuitAndEvasionModule.computeJumpPlanTo queries location entities, jump destinations, fuel, positions and hyperspace. StrategicModule.updateJumpPlanTo reads terrain copies. | The call graph supports local avoidance and jump planning. It does not prove a specific global shortest path algorithm. Splitting read and write phases would require capturing the mutable inputs and plugin contracts first. |
| Economy | campaign.econ.Economy.advance and nextStep, reach.ReachEconomyStepper.nextFrame, contract.iter.MultiFrameTask.advance, reach.ReachEconomy.nextStep and MultiFrameTask.doNextBatch | Multi-frame tasks spread work across updates. The direct calls do not imply a background executor. Immigration plugins, governed effects and market listeners are observable. |
| Weather | api.impl.campaign.terrain.HyperspaceTerrainPlugin.advance converts to days and calls HyperspaceAutomaton.advance(float). updateCells at 0–186 uses local 3 for the upper column bound at 47, getLiveCountAround at 85 and currentColumn at 183. | Only this neighborhood calculation is offloaded. Interval advancement, setLive, the two buffers, serialization and elapsed days stay engine-owned. |
| Angles | api.util.Misc.normalizeAngle(float) uses two float remainder instructions, with a rounded float addition between them. getAngleDiff, RangeBlockerUtil.getCurrMaxAt and getIndexForAngle call it. | The fast path preserves the addition and both wrap edges. Misc.getDistance(Vector2f,Vector2f) already operates on primitive fields. getDistanceLY instead uses a shared static temp3 vector and global units. Never call that helper concurrently on live entities. |
| Combat | combat.CombatState.traverse calls CombatEngine.advance at 1425 and 5699, render(boolean) at 3287 and Display.update(boolean) at 8103. CombatEngine.advance calls advanceInner at 280. | State traversal, render submissions and simulation substeps have different frequencies. The timed render call excludes HUD and presentation outside it. |
| Grid | combat.E.G implements CollisionGridAPI. addObject/removeObject update lists in a 2D array. getCheckIterator converts the AABB into cell coordinates. The cache flag is constant false at 88. | G$o constructor clamps the bounds, walks X then Y, creates LinkedHashSet at 15, calls Set.addAll at 114, then iterator at 144. G$o.remove throws. The set is a snapshot. Returning a live list or sharing one iterator would break order or nesting. |
| Collision | CombatEngine.advanceInner at 1986 calls combat.E.A.o00000(ObjectRepository,float). E.A also calls E.G.getCheckIterator. | The timed region includes collision work. Separating physics resolution or changing candidate order would require additional validation. |
| Ship AI | combat.ai.BasicShipAI.advance calls avoidShipCollisions, avoidAsteroidCollisions and EngineAI.advance and sets targets. BasicShipAI.avoidMissiles, FighterAI.avoidMissiles, FlareAI.advance and other controllers query E.G. | The compact iterator benefits multiple consumers without calling weapons, changing RNG or moving AI to workers. |
| Combat mods | title.C.for$Oo.super(float,input) copies events into an unmodifiable list and dispatches EveryFrameCombatPlugin.advance(float,List) at 59 | The timer surrounds the actual callback, preserving the exact list and amount. Combat plugins execute on the game thread. |
| Existing concurrency | loading.ResourceLoaderState.init calls Executors.newFixedThreadPool. loading.scripts.ScriptStore starts a thread. CampaignGameManager.o00000 contains Thread.join calls. | Loading, script compilation and save synchronization are distinct from the main simulation. No claim that an absence of direct executor calls rules out other concurrency. |
| Synchronization | Monitor instructions in loading.oOOO.run, ScriptStore$3.run, StarfarerSettings$1.loadCSV/loadJSON/loadText/writeJSONToCommon | Settings or asset callbacks can block and take locks. Do not hold worker coordination locks across those calls. |
| Fast Rendering | com.genir.renderer.agent.Agent.premain sets up embedded ASM loaders. bridge.context.Executor uses a single-thread executor, swapFrames, swapFramesAndSync and waitForFrame calling Future.get. Display and some GL readbacks wait. | The FR render thread is visible in game logs and JFR. Caller-side render duration is neither GPU duration nor a presentation timestamp. FR stays in charge of rendering. |

## Cost and optimization priorities

* The replay profile of the unmodified weather update contained 242 execution samples in getLiveCountAround and 34 in updateCells. This measures a repeated grid workload. It does not establish the percentage of time spent on weather in a typical campaign.
* The API JAR contains several tempting sources of copying. Economy.getMarketsCopy creates a new ArrayList from getMarkets. The installed ExerelinCore.jar has 90 static call sites for EconomyAPI.getMarketsCopy, 21 for LocationAPI.getFleets, 29 for Misc.getDistance and 15 for Misc.getDistanceLY. Static call counts are not run frequencies. Sharing a mutable copy across scripts would change observable behavior. Example callers include MilitaryInfoHelper.collectMilitaryData, OffensiveFleetAction.getPotentialTargets and NexFleetInteractionDialogPluginImpl.pullInNearbyFleets.
* BaseCampaignEntity.runScripts copies its list in vanilla. Prepatcher already changes this path and many other snapshot, sensor, scheduler, jump point, market and fast-forward paths. The engine cannot safely be treated as unmodified after startup.
* Pursue spatial indexing of immutable proximity candidates only if a trace demonstrates high query counts and costly scans. Capture stable IDs and primitive coordinates on the caller, partition by location, preserve repository order and recheck any changed candidate before mutation. There is no global fleet index or AI worker in this release.
* Worker scheduling, data capture and ordered writeback have real costs. The weather crossover was much larger than one ordinary update. A broad pool using every logical processor was unjustified. End-to-end speedup is bounded by how much of a frame is actually spent inside a replaceable calculation, and by presentation waits.

## Campaign hot paths in the installed mod pack

* In a 60-second JFR baseline, 133 execution samples contained Roider Union 2.3.2's PhasenetTowScriptAdder.advance. Of those, 117 went through ObjectRepository.getList. At bytecode offsets 48–58 advance creates a list. At 127–141 it calls LocationAPI.getFleets and appends all members for each location. It eventually reads just one entry, with wraparound. BaseLocation.getFleets obtains the repository list under CampaignFleetAPI.class and returns a Collections.unmodifiableList wrapper. ObjectRepository.getList creates the backing ArrayList only when missing. Repository clear and readResolve are the two invalidation hooks. The optional Roider optimization retains iteration order and reads live membership.
* In the accelerated reload the longest stall involved AoTDEconomyReachStepper.nextFrame and AoTDTradeDemandEvent.getCandidates(int). In the installed scheduler fork, offsets 116–130 collect additional-demand sources into a new LinkedHashSet, before hidden-market filtering. AoTDAdditionalProdData.getSources copies its superclass flat modifier keys into an ArrayList. The optional empty-source hook changes only this consumer. Callers of the public getter elsewhere still receive an independent mutable copy. Global eligibility, mutable settings, market order, listener notifications and event selection stay in place.
* In RC10 Market.getAllCommodities, offsets 0–15 snapshot the commodity keys into a private ArrayList. Offsets 16–23 allocate a second list, 35–51 read the next key and call getCommodityData, and 53–61 append the result. A lookup can lazily construct and register a CommodityOnMarket. The optional marketLists transformation retains all calls and their order and stores each result at the consumed key's position. Iteration uses the untouched suffix. No result survives into another invocation in an agent cache.
* BaseLocation.advanceEvenIfPaused contains repeated calls to CampaignEntity.getOrbitFocus and PlanetAPI.getOrbitFocus. In 163 out of 283 samples below this location method, BaseCampaignEntity.getOrbitFocus was present. The getter itself dispatches to OrbitAPI.getFocus for non-null orbits. Custom orbits may compute a new focus or have side effects. Reusing a focus across calls or frames is unsafe without stronger assumptions. The pre-existing location transformation is also sensitive to instruction shape.

## Rechecking the installation

Run tools/Scan.java with the JDK from the game and a working directory outside the source tree, passing the desired JAR paths. It creates classes.tsv with SHA-256, class version, supertype and interfaces, and calls.tsv with invocation descriptors and monitor sites. The call table can exceed 100 MB. It records bytecode instructions, not runtime call counts. Inspect selected methods with javap -c -p -s. Do not add a new fingerprint based solely on matching method names.

| Local file | SHA-256 |
| --- | --- |
| starfarer_obf.jar | bc886c6a1fc7af9ac47c66d4f8b967c6eb32fd8d42d14e2ec65bfd46b2ae80ed |
| starfarer.api.jar | 1e467c1961d44e1f29fd9b80f454f493419702f1679337d2daf01b86b7054e48 |
| fs.common_obf.jar | 713dceec380ff65628c1ec3ffe801dd15bebb58ed95143a45081c0bd4c286df4 |
| fr.jar | 2576ca7f0fc109879a84e76513b165044f3c2881060bcbfe1ece1e34816bca04 |
| fr-resource-cache-agent.jar | ef2fe79dd5bcc5ec2ae88a030c6611a6beec67edf52c8115d387967095860ddd |
