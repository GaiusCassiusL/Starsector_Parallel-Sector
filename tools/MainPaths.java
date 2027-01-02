import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import jdk.jfr.consumer.*;

/** Collapse main-thread CPU and allocation samples by the first application
 * frames above library methods. Index the time window from the first frame. */
public final class MainPaths {
    private static final Map<String,Map<String,Long>> groups=new TreeMap<>();
    private static void add(String group,String key,long weight) {
        groups.computeIfAbsent(group,k->new HashMap<>()).merge(key,weight,Long::sum);
    }
    static void sample(RecordedStackTrace trace,boolean cpu,long weight) {
        var names=new ArrayList<String>();
        boolean economy=false,index=false;
        for(RecordedFrame frame:trace.getFrames()) {
            var method=frame.getMethod();
            if(method==null)continue;
            String cls=method.getType().getName();
            if(cls.startsWith("java.")||cls.startsWith("jdk.")||cls.startsWith("sun.")) continue;
            String name=cls+"."+method.getName();
            if(name.equals("com.fs.starfarer.campaign.econ.Economy.advance"))economy=true;
            if(name.equals("com.fs.starfarer.campaign.econ.reach.ReachEconomy.updateLocationMap"))index=true;
            if(names.size()<4)names.add(name);
        }
        if(names.isEmpty())return;
        String measure=cpu?"CPU samples":"Sampled allocation bytes";
        String first=names.getFirst();
        add(measure,first,weight);
        String chain=String.join(" <- ",names);
        add(measure+" with callers",chain,weight);
        if(economy)add(measure+" in Economy.advance",chain,weight);
        if(index)add(measure+" in ReachEconomy.updateLocationMap",chain,weight);
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=3)throw new IllegalArgumentException("evidence_directory start_s stop_s");
        Path root=Path.of(args[0]),recording=root.resolve("session.jfr");
        var marker=Pattern.compile("TRIAL (\\d+) starting (CampaignState|CombatState)").matcher(
            Files.readString(root.resolve("trial.log")));
        if(!marker.find())throw new IllegalArgumentException("Missing start");
        long offset=Long.parseLong(marker.group(1)),start=Long.parseLong(args[1])*1000,stop=Long.parseLong(args[2])*1000;
        long origin=0;
        try(var file=new RecordingFile(recording)){
            while(file.hasMoreEvents()){
                var event=file.readEvent();
                if(event.getEventType().getName().equals("jdk.JVMInformation")){
                    origin=event.getLong("jvmStartTime")+offset;
                    break;
                }
            }
        }
        if(origin==0||start<0||stop<=start)throw new IllegalArgumentException("Invalid time range or missing JVM start");
        try(var file=new RecordingFile(recording)){
            while(file.hasMoreEvents()){
                var e=file.readEvent();
                long ms=e.getStartTime().toEpochMilli()-origin;
                if(ms<start || ms>=stop || e.getStackTrace()==null)continue;
                var name=e.getEventType().getName();
                boolean cpu=name.equals("jdk.ExecutionSample");
                if(!cpu&&!name.equals("jdk.ObjectAllocationSample"))continue;
                var thread=cpu?e.getThread("sampledThread"):e.getThread();
                if(thread==null||!"main".equals(thread.getJavaName()))continue;
                sample(e.getStackTrace(),cpu,cpu?1:e.getLong("weight"));
            }
        }
        if(!groups.containsKey("CPU samples"))throw new IllegalStateException("Missing main-thread samples");
        for(var entry:groups.entrySet()){
            System.out.println(entry.getKey()+" total="+entry.getValue().values().stream().mapToLong(Long::longValue).sum());
            entry.getValue().entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()
                .thenComparing(Map.Entry.comparingByKey())).limit(50)
                .forEach(e->System.out.println(e.getValue()+" "+e.getKey()));
        }
    }
}
