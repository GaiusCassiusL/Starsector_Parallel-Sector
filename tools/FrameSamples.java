import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import jdk.jfr.consumer.*;

/** Match JFR samples to end-of-frame markers using the JVM start event and
 * the harness uptime anchor. All times are approximate within a few ms. */
public final class FrameSamples {
    static final class Window {
        final long end,begin;
        final Map<String,Integer> methods=new HashMap<>(),leaf=new HashMap<>();
        long count;
        Window(long end,long width) { this.end=end;begin=end-width; }
        void sample(RecordedStackTrace trace) {
            count++;
            var seen=new HashSet<String>();
            boolean first=true;
            for(var frame:trace.getFrames()) {
                var m=frame.getMethod();
                if(m==null)continue;
                String name=m.getType().getName()+"."+m.getName();
                if(seen.add(name))methods.merge(name,1,Integer::sum);
                if(first) {leaf.merge(name,1,Integer::sum);first=false;}
            }
        }
        void print(int limit) {
            System.out.printf(Locale.ROOT,"%.3f to %.3f seconds   %.1f ms   %d main samples%n",
                begin/1e9,end/1e9,(end-begin)/1e6,count);
            for(var table:List.of(leaf,methods)) {
                System.out.println(table==leaf?"self":"inclusive");
                table.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed()
                    .thenComparing(Map.Entry.comparingByKey())).limit(limit).forEach(e->
                        System.out.println(e.getValue()+" "+e.getKey()));
            }
        }
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=3)throw new IllegalArgumentException("evidence_directory start_s end_s");
        var root=Path.of(args[0]);
        var match=Pattern.compile("TRIAL (\\d+) starting (CampaignState|CombatState)").matcher(
            Files.readString(root.resolve("trial.log")));
        if(!match.find())throw new IllegalArgumentException("missing trial start");
        long offset=Long.parseLong(match.group(1))*1_000_000L;
        long start=Long.parseLong(args[1])*1_000_000_000L,stop=Long.parseLong(args[2])*1_000_000_000L;
        var all=new Window(stop,stop-start);
        var stalls=new ArrayList<Window>();
        try(var stream=Files.lines(root.resolve("frames.csv"))) {
            stream.skip(1).forEach(line->{
                String[] row=line.split(",");
                long end=Long.parseLong(row[0]),ns=Long.parseLong(row[1]);
                if(end>=start && end<stop && ns>=100_000_000L)stalls.add(new Window(end,ns));
            });
        }
        var path=root.resolve("session.jfr");
        long origin=0;
        try(var f=new RecordingFile(path)) {
            while(f.hasMoreEvents()) {
                var e=f.readEvent();
                if(e.getEventType().getName().equals("jdk.JVMInformation")) {
                    origin=e.getLong("jvmStartTime")*1_000_000L+offset;
                    break;
                }
            }
        }
        if(origin==0)throw new IllegalStateException("No JVM start clock");
        try(var f=new RecordingFile(path)) {
            while(f.hasMoreEvents()) {
                var e=f.readEvent();
                if(!e.getEventType().getName().equals("jdk.ExecutionSample") || e.getStackTrace()==null)continue;
                var t=e.getStartTime();
                long ns=t.getEpochSecond()*1_000_000_000L+t.getNano()-origin;
                if(ns<start || ns>=stop)continue;
                var thread=e.getThread("sampledThread");
                if(thread==null || !thread.getJavaName().equals("main"))continue;
                all.sample(e.getStackTrace());
                for(Window w:stalls)if(ns>=w.begin && ns<w.end)w.sample(e.getStackTrace());
            }
        }
        if(all.count==0)throw new IllegalStateException("No samples in frame window");
        all.print(60);
        for(Window w:stalls)w.print(24);
    }
}
