import java.nio.file.*;
import java.time.*;
import java.util.*;
import jdk.jfr.consumer.*;

/** Rank CPU samples and sampled allocation weights by their first game frames. */
public class HotPaths {
    static final Map<String,Long> bytes=new HashMap<>(), samples=new HashMap<>(), roots=new HashMap<>();
    public static void main(String[] args) throws Exception {
        if(args.length!=3) throw new IllegalArgumentException("session.jfr from_s to_s");
        Path path=Path.of(args[0]);
        double from=Double.parseDouble(args[1]),to=Double.parseDouble(args[2]);
        Instant origin=null;
        try(var f=new RecordingFile(path)) {
            while(f.hasMoreEvents()) {
                Instant t=f.readEvent().getStartTime();
                if(origin==null || t.isBefore(origin)) origin=t;
            }
        }
        try(var f=new RecordingFile(path)) {
            while(f.hasMoreEvents()) {
                var e=f.readEvent();
                boolean alloc="jdk.ObjectAllocationSample".equals(e.getEventType().getName());
                if(!alloc && !"jdk.ExecutionSample".equals(e.getEventType().getName()) || e.getStackTrace()==null) continue;
                double time=Duration.between(origin,e.getStartTime()).toNanos()/1e9;
                if(time<from || time>to)continue;
                var thread=alloc?e.getThread():e.getThread("sampledThread");
                if(thread==null || !"main".equals(thread.getJavaName()))continue;
                List<String> app=new ArrayList<>();
                for(var frame:e.getStackTrace().getFrames()) {
                    var m=frame.getMethod();
                    if(m==null)continue;
                    String name=m.getType().getName();
                    if(name.startsWith("java.") || name.startsWith("jdk.") || name.startsWith("sun."))continue;
                    app.add(name.substring(name.lastIndexOf('.')+1)+"."+m.getName());
                    if(app.size()==4)break;
                }
                if(app.isEmpty())continue;
                String key=String.join(" <- ",app);
                (alloc?bytes:samples).merge(key,alloc?e.getLong("weight"):1L,Long::sum);
                if(!alloc)roots.merge(app.getFirst(),1L,Long::sum);
            }
        }
        for(var map:List.of(roots,samples,bytes)) {
            System.out.println(map==bytes?"bytes":map==samples?"samples":"top application frame");
            map.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(60)
                .forEach(v->System.out.printf("%9d %s%n",v.getValue(),v.getKey()));
        }
    }
}
