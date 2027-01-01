package parallelsector;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import jdk.jfr.consumer.*;

public final class Report {
    private static final String[] PHASES={"renderNs","campaignNs","combatNs","economyNs","locationNs","aiNs","collisionNs","scriptNs"};
    private static final class Loops {
        List<Long> durations=new ArrayList<>();
        long[] totals=new long[PHASES.length];
        long cpu, wall, decisions, scripts;
        long visibility,sensors,distances,repeats,weatherCalls,weatherNs,columns;
        boolean hasCpu=true;
        void add(RecordedEvent e) {
            long ns=e.getLong("wallNs");
            durations.add(ns);
            wall+=ns;
            long used=e.getLong("cpuNs");
            if (used<0) hasCpu=false;
            cpu+=used;
            for (int i=0;i<totals.length;i++) totals[i]+=e.getLong(PHASES[i]);
            decisions+=e.getInt("fleetDecisions");
            scripts+=e.getInt("scriptCalls");
            if (e.hasField("visibility")) {
                visibility+=e.getInt("visibility");
                sensors+=e.getInt("sensors");
                distances+=e.getInt("distances");
                repeats+=e.getInt("repeatedPairs");
                weatherCalls+=e.getInt("weatherCalls");
                columns+=e.getInt("weatherColumns");
                weatherNs+=e.getLong("weatherNs");
            }
        }
        double percentile(double p) {
            return durations.get((int)Math.ceil(durations.size()*p)-1)/1e6;
        }
        double low(double fraction) {
            int n=(int)Math.ceil(fraction*durations.size());
            long ns=0;
            for(int i=durations.size()-n;i<durations.size();i++) ns+=durations.get(i);
            return 1e9*n/ns;
        }
        void print(String name) {
            durations.sort(null);
            int n=durations.size();
            System.out.printf("%n%s (%d loop intervals)%n",name,n);
            System.out.printf("Loop FPS %.2f | 1%% low %.2f | 0.1%% low %.2f | mean %.3f ms | p95 %.3f ms | p99 %.3f ms%n",
                    n*1e9/wall,low(.01),low(.001),wall/1e6/n,percentile(.95),percentile(.99));
            if (n<1000) System.out.println("Short sample. Collect at least 1000 intervals for the 0.1% tail.");
            if (hasCpu) System.out.printf("Loop thread %.3f CPU ms/interval (%.1f%% of one logical CPU)%n",cpu/1e6/n,100.0*cpu/wall);
            System.out.print("Inclusive ms/interval");
            for (int i=0;i<totals.length;i++) {
                String phase=PHASES[i].replace("Ns","");
                if (phase.equals("campaign") && !name.endsWith(".CampaignState")) phase="baseAdvance";
                System.out.printf("  %s %.4f",phase,totals[i]/1e6/n);
            }
            System.out.printf("%nFleet AI calls %d | script calls %d%n",decisions,scripts);
            System.out.printf("Tactical visibility %d | sensor range %d | distance %d | consecutive repeated pairs %d%n",
                    visibility,sensors,distances,repeats);
            System.out.printf("Weather %d calls, %d columns, %.4f ms/interval%n",weatherCalls,columns,weatherNs/1e6/n);
        }
    }
    private static final class Script {
        long calls,ns,max;
        void add(RecordedEvent e) {
            ns+=e.getLong("wallNs");
            calls+=e.getLong("calls");
            max=Math.max(max,e.getLong("maxNs"));
        }
    }
    private static String leaf(RecordedEvent e) {
        var trace=e.getStackTrace();
        if (trace==null || trace.getFrames().isEmpty()) return "(no stack)";
        var method=trace.getFrames().getFirst().getMethod();
        return method==null ? "(native)" : method.getType().getName()+"."+method.getName()+method.getDescriptor();
    }
    private static String gameCaller(RecordedEvent event) {
        var trace=event.getStackTrace();
        if (trace!=null) for(var frame:trace.getFrames()) {
            var m=frame.getMethod();
            if(m==null) continue;
            String t=m.getType().getName();
            if(t.startsWith("com.fs.") || t.startsWith("com.genir.") || t.startsWith("exerelin.") ||
                    t.startsWith("parallelsector.")) return t+"."+m.getName();
        }
        return "(other or missing)";
    }
    private static void top(String label,Map<String,Long> data) {
        System.out.println("\n"+label);
        data.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(20)
            .forEach(x -> System.out.printf("%12d  %s%n",x.getValue(),x.getKey()));
    }
    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        if (args.length<1) {
            System.out.println("java -jar ParallelSector.jar session.jfr [fromSeconds [toSeconds]]");
            return;
        }
        var loops=new TreeMap<String,Loops>();
        var scripts=new TreeMap<String,Script>();
        var samples=new TreeMap<String,Long>();
        var allocations=new TreeMap<String,Long>();
        var allocationCallers=new TreeMap<String,Long>();
        var sampleCallers=new TreeMap<String,Long>();
        var contention=new TreeMap<String,Long>();
        var threads=new TreeMap<String,DoubleSummaryStatistics>();
        var firstMarker=new TreeMap<String,Instant>();
        var lastMarker=new TreeMap<String,Instant>();
        long gc=0,pauses=0,maxPause=0,bytes=0,heap=0,collections=0,cycleTime=0;
        Path path=Path.of(args[0]);
        Instant origin=null,finish=null;
        try (var file=new RecordingFile(path)) {
            while(file.hasMoreEvents()) {
                var e=file.readEvent();
                if (origin==null || e.getStartTime().isBefore(origin)) origin=e.getStartTime();
                if (finish==null || e.getEndTime().isAfter(finish)) finish=e.getEndTime();
                if ("parallelsector.Frame".equals(e.getEventType().getName())) {
                    String state=e.getString("state");
                    firstMarker.merge(state,e.getStartTime(),(a,b)->a.isBefore(b)?a:b);
                    lastMarker.merge(state,e.getStartTime(),(a,b)->a.isAfter(b)?a:b);
                }
            }
        }
        if (origin==null) throw new IllegalArgumentException("Empty JFR");
        double start=args.length>1 ? Double.parseDouble(args[1]) : 0;
        double end=Duration.between(origin,finish).toNanos()/1e9;
        if (args.length>2) end=Math.min(end,Double.parseDouble(args[2]));
        if (!(start>=0 && end>start)) throw new IllegalArgumentException("Invalid time window");
        try (var file=new RecordingFile(path)) {
            while(file.hasMoreEvents()) {
                var e=file.readEvent();
                double time=Duration.between(origin,e.getStartTime()).toNanos()/1e9;
                if (time<start || time>end) continue;
                switch(e.getEventType().getName()) {
                    case "parallelsector.Frame" -> loops.computeIfAbsent(e.getString("state"),k->new Loops()).add(e);
                    case "parallelsector.Script" -> scripts.computeIfAbsent(e.getString("source")+" "+e.getString("type"),k->new Script()).add(e);
                    case "jdk.ExecutionSample" -> {
                        samples.merge(leaf(e),1L,Long::sum);
                        sampleCallers.merge(gameCaller(e),1L,Long::sum);
                    }
                    case "jdk.ObjectAllocationSample" -> {
                        long weight=e.getLong("weight");
                        bytes+=weight;
                        allocations.merge(leaf(e),weight,Long::sum);
                        allocationCallers.merge(gameCaller(e),weight,Long::sum);
                    }
                    case "jdk.GarbageCollection" -> {
                        collections++;
                        cycleTime+=e.getDuration().toNanos();
                    }
                    case "jdk.GCPhasePause" -> {
                        long ns=e.getDuration().toNanos();
                        gc+=ns; pauses++; maxPause=Math.max(maxPause,ns);
                    }
                    case "jdk.GCHeapSummary" -> heap=Math.max(heap,e.getLong("heapUsed"));
                    case "jdk.JavaMonitorEnter","jdk.ThreadPark" -> contention.merge(
                        e.getEventType().getName()+" "+leaf(e),e.getDuration().toNanos(),Long::sum);
                    case "jdk.ThreadCPULoad" -> {
                        var t=e.getThread();
                        if(t!=null && t.getJavaName()!=null)
                            threads.computeIfAbsent(t.getJavaName(),k->new DoubleSummaryStatistics()).accept(
                                e.getFloat("user")+e.getFloat("system"));
                    }
                }
            }
        }
        System.out.printf("Window %.3f to %.3f s | GC cycles %d (%.3f ms including concurrent work)%n",
                start,end,collections,cycleTime/1e6);
        if (pauses>0) System.out.printf("GC pause events %d, total %.3f ms, max %.3f ms%n",pauses,gc/1e6,maxPause/1e6);
        else System.out.println("No GCPhasePause events. Check JVM GC logs for unreported pauses.");
        System.out.printf("Max sampled GC heap %s | estimated allocations %.1f MiB/s%n",
            heap==0?"unavailable":String.format("%.1f MiB",heap/1048576.),bytes/1048576./(end-start));
        if (loops.isEmpty()) System.out.println("No timed game loops in this window.");
        loops.forEach((name,data)->data.print(name));
        System.out.println("\nCampaign and combat scripts (completed batches, inclusive total ms, calls, max ms)");
        scripts.entrySet().stream().sorted(Comparator.comparingLong(e->-e.getValue().ns)).limit(50).forEach(e->{
            Script s=e.getValue();
            System.out.printf("%10.3f %8d %9.3f  %s%n",s.ns/1e6,s.calls,s.max/1e6,e.getKey());
        });
        System.out.println("\nJFR thread CPU load (mean reported user + system fraction)");
        threads.entrySet().stream().sorted(Comparator.comparingDouble(e->-e.getValue().getAverage())).limit(24)
            .forEach(e->System.out.printf("%.6f  %s%n",e.getValue().getAverage(),e.getKey()));
        for(var e:threads.entrySet()) if (e.getKey().startsWith("PS-weather-"))
            System.out.printf("Weather worker %s JFR load %.6f (%d events)%n",
                e.getKey(),e.getValue().getAverage(),e.getValue().getCount());
        top("Execution samples by leaf method",samples);
        top("Execution samples by nearest engine, FR, Nexerelin or agent caller",sampleCallers);
        top("Estimated allocation bytes by leaf method",allocations);
        top("Estimated allocation bytes by nearest engine, FR, Nexerelin or agent caller",allocationCallers);
        top("Monitor and park duration by leaf (ns, includes idle waits)",contention);
        System.out.println("\nFirst and last interval markers in retained trace (s, may include gaps)");
        for(String state:firstMarker.keySet())
            System.out.printf("%.6f to %.6f  %s%n",
                Duration.between(origin,firstMarker.get(state)).toNanos()/1e9,
                Duration.between(origin,lastMarker.get(state)).toNanos()/1e9,state);
    }
}
