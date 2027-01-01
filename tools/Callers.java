import java.nio.file.*;
import java.time.*;
import java.util.*;
import jdk.jfr.consumer.*;

// Count sampled descendant frames, once per sample per method, for a selected
// enclosing method. Only frames present in the recorded stack can be counted.
public class Callers {
    public static void main(String[] args) throws Exception {
        if(args.length!=4)throw new IllegalArgumentException("session.jfr fully.qualified.Class.method from_s to_s");
        Path file=Path.of(args[0]);
        double from=Double.parseDouble(args[2]),to=Double.parseDouble(args[3]);
        var counts=new HashMap<String,Integer>();
        int total=0;
        Instant origin=null;
        try(var f=new RecordingFile(file)){
            while(f.hasMoreEvents()){
                Instant t=f.readEvent().getStartTime();
                if(origin==null || t.isBefore(origin)) origin=t;
            }
        }
        try(var f=new RecordingFile(file)){
            while(f.hasMoreEvents()){
                var e=f.readEvent();
                if(!"jdk.ExecutionSample".equals(e.getEventType().getName()) || e.getStackTrace()==null) continue;
                double time=Duration.between(origin,e.getStartTime()).toNanos()/1e9;
                if(time<from || time>to)continue;
                var descendants=new HashSet<String>();
                for(var frame:e.getStackTrace().getFrames()){
                    var method=frame.getMethod();
                    if(method==null)continue;
                    String name=method.getType().getName()+"."+method.getName();
                    if (name.equals(args[1])) {
                        total++;
                        descendants.forEach(n->counts.merge(n,1,Integer::sum));
                        break;
                    }
                    descendants.add(name);
                }
            }
        }
        System.out.println("Execution samples containing "+args[1]+": "+total);
        counts.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed()
            .thenComparing(Map.Entry.comparingByKey())).limit(30)
            .forEach(e->System.out.printf("%8d  %s%n",e.getValue(),e.getKey()));
    }
}
