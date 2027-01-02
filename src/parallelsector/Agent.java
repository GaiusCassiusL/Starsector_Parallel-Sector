package parallelsector;

import java.io.*;
import java.lang.instrument.Instrumentation;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;

public final class Agent {
    static final String VERSION = "com/fs/starfarer/Version";
    static final Map<String, Set<String>> hashes = new HashMap<>();
    static Path dir;
    static volatile boolean profile, scripts, queries;
    public static volatile boolean entityDispatch;
    public static volatile boolean circularKnown,fleetOrbitKnown;

    public static void premain(String args, Instrumentation inst) {
        try {
            var config = new Properties();
            boolean implicit=args==null || args.isBlank();
            Path path = Path.of(implicit ? "ParallelSector.properties" : args);
            if (implicit && Files.notExists(path)) {
                config.setProperty("profile","false");
                config.setProperty("weather","parallel");
                config.setProperty("weatherLookahead","true");
                config.setProperty("systems","cache");
            } else try (var in = Files.newBufferedReader(path)) { config.load(in); }
            int cpus = Runtime.getRuntime().availableProcessors();
            String workers = config.getProperty("workers","auto");
            int count = workers.equals("auto") ? Math.min(1, Math.max(0,(cpus-2)/2)) : Integer.parseInt(workers);
            if (count<0 || count>64) throw new IllegalArgumentException("workers must be auto or 0..64");
            boolean adaptive=flag(config,"adaptiveScheduling",false);
            if(adaptive) count=Topology.configure(cpus,workers.equals("auto"),count);
            String mode=config.getProperty("weather","off");
            String search=config.getProperty("fleetSearch","off");
            if(!Set.of("off","validate","parallel").contains(search)) throw new IllegalArgumentException("fleetSearch="+search);
            int minFleets=Integer.parseInt(config.getProperty("fleetMin","16"));
            if(minFleets<2 || minFleets>FleetSearch.CAP) throw new IllegalArgumentException("fleetMin must be 2.."+FleetSearch.CAP);
            String angles=config.getProperty("angles","off");
            String grid=config.getProperty("grid","off");
            String systems=config.getProperty("systems","off");
            String fleets=config.getProperty("roider","off");
            String views=config.getProperty("fleetViews","off");
            if (!Set.of("off","validate","live").contains(views) || !views.equals("off") && fleets.equals("off"))
                throw new IllegalArgumentException("fleetViews="+views+" requires an enabled Roider selector");
            if (views.equals("live") && fleets.equals("validate"))
                throw new IllegalArgumentException("Use fleetViews=validate for a validation run");
            String sources=config.getProperty("demandSources","off");
            String markets=config.getProperty("marketLists","off");
            String keys=config.getProperty("relationKeys","off");
            String ids=config.getProperty("systemIds","off");
            if(!Set.of("off","cache","validate").contains(ids)) throw new IllegalArgumentException("systemIds="+ids);
            if (!Set.of("off","cache","validate").contains(keys)) throw new IllegalArgumentException("relationKeys="+keys);
            entityDispatch=flag(config,"entityDispatch",false);
            boolean pacing=flag(config,"framePacing",false);
            boolean timer=flag(config,"preciseTimer",false);
            if(timer && !pacing)throw new IllegalArgumentException("preciseTimer requires framePacing");
            boolean loops=flag(config,"campaignLoops",false);
            boolean buffers=flag(config,"fleetBuffers",false);
            if(buffers && !loops)throw new IllegalArgumentException("fleetBuffers requires campaignLoops");
            boolean direct=flag(config,"fastDemand",false);
            if(direct && sources.equals("off"))throw new IllegalArgumentException("fastDemand requires demandSources");
            String orbits=config.getProperty("orbitBatch","off");
            String combat=config.getProperty("combatBatch","off");
            boolean sweeps=flag(config,"projectileSweeps",false);
            if(sweeps && combat.equals("off"))throw new IllegalArgumentException("projectileSweeps requires combatBatch");
            String proximity=config.getProperty("proximityBatch","off");
            String marketBatch=config.getProperty("marketBatch","off");
            if(!proximity.equals("off") && !proximity.equals(search))
                throw new IllegalArgumentException("proximityBatch must match the enabled fleetSearch mode");
            for(String batch:List.of(orbits,combat,proximity,marketBatch)) if(!Set.of("off","validate","parallel").contains(batch))
                throw new IllegalArgumentException("Expected off, validate or parallel for batch options");
            int budget=Integer.parseInt(config.getProperty("pacingBudgetMs","20"));
            if(budget<1 || budget>64) throw new IllegalArgumentException("pacingBudgetMs must be 1..64");
            if (!Set.of("off","validate","compact").contains(markets)) throw new IllegalArgumentException("marketLists="+markets);
            if (!Set.of("off","validate","select").contains(fleets)) throw new IllegalArgumentException("roider="+fleets);
            if (!Set.of("off","validate","view").contains(sources)) throw new IllegalArgumentException("demandSources="+sources);
            if (!Set.of("off","validate","cache").contains(systems)) throw new IllegalArgumentException("systems="+systems);
            if (!Set.of("off","validate","compact").contains(grid)) throw new IllegalArgumentException("grid="+grid);
            if (!Set.of("off","validate","fast").contains(angles)) throw new IllegalArgumentException("angles="+angles);
            if (!Set.of("off","serial","parallel","validate").contains(mode)) throw new IllegalArgumentException("weather="+mode);
            int threshold=Integer.parseInt(config.getProperty("parallelMinCells","1048576"));
            int mib=Integer.parseInt(config.getProperty("recordingMiB","256"));
            if (threshold<1 || mib<16 || mib>4096) throw new IllegalArgumentException("invalid threshold or recordingMiB");
            boolean record=flag(config,"profile");
            boolean ahead=flag(config,"weatherLookahead",false);
            if(ahead && !mode.equals("parallel") && !mode.equals("validate"))
                throw new IllegalArgumentException("weatherLookahead requires weather=parallel or validate");
            scripts=flag(config,"scripts");
            queries=flag(config,"queries");
            if(!loops && proximity.equals("off") && marketBatch.equals("off") && orbits.equals("off") && combat.equals("off") &&
                !record && search.equals("off") && mode.equals("off") && angles.equals("off") && grid.equals("off") && systems.equals("off")
                    && fleets.equals("off") && sources.equals("off") && markets.equals("off") && keys.equals("off") && ids.equals("off") && !entityDispatch && !pacing) return;
            try (var in = new BufferedReader(new InputStreamReader(Agent.class.getResourceAsStream("/rc10.tsv")))) {
                in.lines().forEach(line -> {
                    var fields=line.split("\t");
                    hashes.put(fields[0],new HashSet<>(Arrays.asList(fields).subList(1,fields.length)));
                });
            }
            try (var ver = ClassLoader.getSystemResourceAsStream(VERSION+".class")) {
                if (ver==null || !matches(VERSION,ver.readAllBytes())) {
                    log("Unrecognized engine. No changes made.");
                    return;
                }
            }
            dir=Files.createDirectories(Path.of(config.getProperty("output","parallel-sector"),
                Instant.now().toString().replace(':','-')+"-"+ProcessHandle.current().pid()));
            log("Parallel Sector 0.8.0 | Starsector 0.98.5a-RC10 | JDK "+Runtime.version()+" | logical="+cpus+" workers="+count+" weather="+mode+" profile="+record);
            if (record) {
                try { Metrics.start(mib); profile=true; }
                catch (Exception | LinkageError e) { log("Profiling unavailable: "+e); }
            }
            if(adaptive) {
                log("Scheduling "+Topology.plan+" adaptive="+Topology.adaptive);
                if(Topology.adaptive && !config.containsKey("fleetMin")) minFleets=Topology.plan.fleetThreshold();
            }
            Weather.configure(mode,count,threshold,ahead);
            FleetSearch.configure(search,count,minFleets);
            Angles.configure(angles);
            CandidateSet.configure(grid);
            SystemNames.configure(systems);
            FleetSelection.configure(fleets);
            FleetViews.configure(views);
            DemandSources.configure(sources);
            MarketLists.configure(markets);
            RelationKeys.configure(keys);
            SystemIds.configure(ids);
            FramePacing.configure(pacing,budget);
            if(timer) PreciseWait.enable();
            HotLoops.configure(loops,buffers);
            DemandSources.direct=direct;
            OrbitBatch.configure(orbits,count);
            CombatBatch.configure(combat,count);
            SweepBatch.configure(sweeps,count);
            ProximityBatch.configure(proximity,count);
            MarketBatch.configure(marketBatch,count);
            ReachIndex.configure();
            if(pacing) log("Adaptive frame pacing enabled");
            log("Relation keys="+keys+" entityDispatch="+entityDispatch+" systemIds="+ids);
            log("Weather lookahead="+ahead+" marketLists="+markets);
            log("Angles="+angles+" grid="+grid+" systems="+systems+" roider="+fleets+" fleetViews="+views+" demandSources="+sources);
            inst.addTransformer(new Hooks());
        } catch (Throwable e) { log("Startup skipped: "+e); }
    }
    static boolean flag(Properties p,String key) {
        return flag(p,key,true);
    }
    static boolean flag(Properties p,String key,boolean fallback) {
        return switch(p.getProperty(key,Boolean.toString(fallback))) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException("Invalid "+key);
        };
    }
    static boolean matches(String name,byte[] bytes) throws Exception {
        return hashes.getOrDefault(name,Set.of()).contains(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
    }
    static synchronized void log(String message) {
        try {
            System.err.println("[Parallel Sector] "+message);
            if (dir!=null) Files.writeString(dir.resolve("agent.log"), Instant.now()+" "+message+System.lineSeparator(),
                StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        } catch (Throwable ignored) { }
    }
}
