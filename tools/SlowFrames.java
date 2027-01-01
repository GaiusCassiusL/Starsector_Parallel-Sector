import jdk.jfr.consumer.*;
import java.util.*;
import java.time.*;
import java.nio.file.Path;

// Retain only the ten longest intervals for one state. Times are inclusive.
public class SlowFrames {
    record Interval(Instant time,long wall,long render,long campaign,long economy,
                    long combat,long location,long ai,long script,long weather){}
    public static void main(String[] args) throws Exception {
        if(args.length<2) throw new IllegalArgumentException("session.jfr CampaignState|CombatState [from_s to_s]");
        Locale.setDefault(Locale.ROOT);
        Path path=Path.of(args[0]);
        Instant origin=null;
        double from=args.length<3?0:Double.parseDouble(args[2]);
        double to=args.length<4?Double.MAX_VALUE:Double.parseDouble(args[3]);
        try(var f=new RecordingFile(path)) {
            while(f.hasMoreEvents()) {
                Instant t=f.readEvent().getStartTime();
                if(origin==null || t.isBefore(origin)) origin=t;
            }
        }
        var top=new PriorityQueue<Interval>(Comparator.comparingLong(Interval::wall));
        try(var f=new RecordingFile(path)) {
            while(f.hasMoreEvents()) {
                var e=f.readEvent();
                if (!e.getEventType().getName().equals("parallelsector.Frame")
                        || !e.getString("state").endsWith("."+args[1])) continue;
                double t=Duration.between(origin,e.getStartTime()).toNanos()/1e9;
                if(t<from || t>to)continue;
                top.add(new Interval(e.getStartTime(),e.getLong("wallNs"),e.getLong("renderNs"),
                    e.getLong("campaignNs"),e.getLong("economyNs"),e.getLong("combatNs"),
                    e.getLong("locationNs"),e.getLong("aiNs"),e.getLong("scriptNs"),e.getLong("weatherNs")));
                if(top.size()>10) top.remove();
            }
        }
        System.out.println("end_s,wall_ms,render_ms,base_advance_ms,economy_ms,combat_ms,location_ms,ai_ms,script_ms,weather_ms");
        for(var f:top.stream().sorted(Comparator.comparingLong(Interval::wall).reversed()).toList()) {
            System.out.printf("%.6f",Duration.between(origin,f.time()).toNanos()/1e9);
            for(long value:new long[]{f.wall(),f.render(),f.campaign(),f.economy(),f.combat(),f.location(),
                f.ai(),f.script(),f.weather()})System.out.printf(",%.4f",value/1e6);
            System.out.println();
        }
    }
}
