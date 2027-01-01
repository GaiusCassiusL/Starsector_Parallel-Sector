import com.fs.starfarer.api.campaign.*;
import java.util.*;
import java.lang.invoke.MethodHandles;
import java.lang.management.ManagementFactory;

public class SystemsTest {
    static Object allocate(String name) throws Exception {
        Class<?> unsafe=Class.forName("sun.misc.Unsafe");
        var field=unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return unsafe.getMethod("allocateInstance",Class.class).invoke(field.get(null),
            Class.forName("com.fs.starfarer.campaign."+name));
    }
    static volatile int sink;
    static final ArrayList<StarSystemAPI> list=new ArrayList<>();
    static SectorAPI sector;
    static void check(String query) {
        StarSystemAPI expected=null;
        for (var system:list) {
            String id=system.getOptionalUniqueId();
            String key=(id==null?system.getBaseName():id).toLowerCase();
            if (query!=null && query.toLowerCase().equals(key)) {expected=system; break;}
        }
        if (sector.getStarSystem(query)!=expected) throw new AssertionError("lookup "+query);
    }
    static void name(StarSystemAPI system,String text) throws Exception {
        var field=MethodHandles.privateLookupIn(system.getClass(),MethodHandles.lookup())
            .findVarHandle(system.getClass(),"baseName",String.class);
        field.set(system,text);
    }
    public static void main(String[] args) throws Exception {
        AnglesTest.initialize();
        if (Boolean.getBoolean("testNames")) {
            for(int i=0;i<20;i++) parallelsector.SystemNames.begin("occupy"+i);
            for(String collision:new String[]{"FB","Ea","System 249","missing"})
                parallelsector.SystemNames.begin(collision);
            for(String collision:new String[]{"FB","Ea","System 249","missing"}) {
                var scan=parallelsector.SystemNames.begin(collision);
                if(scan==null || scan!=parallelsector.SystemNames.begin(new String(collision)))
                    throw new AssertionError("Repeated query excluded by a colliding hash");
            }
        }
        sector=(SectorAPI)allocate("CampaignEngine");
        var field=MethodHandles.privateLookupIn(sector.getClass(),MethodHandles.lookup())
            .findVarHandle(sector.getClass(),"starSystems",List.class);
        field.set(sector,list);
        for (int i=0;i<500;i++) {
            var item=(StarSystemAPI)allocate("StarSystem");
            name(item,"System "+i);
            list.add(item);
        }
        Locale old=Locale.getDefault();
        try {
            var names=Arrays.asList("I","İ","ı","i","ΟΣ","ος","Σ","I\u0307","FB","Ea","A".repeat(257),"","");
            for (var locale:List.of(Locale.ROOT,Locale.forLanguageTag("tr"),Locale.forLanguageTag("lt"),Locale.ENGLISH)) {
                Locale.setDefault(locale);
                for(int i=0;i<names.size();i++) name(list.get(i),names.get(i));
                for (int i=0;i<60;i++) {
                    for(String n:names) {check(n);check(n.toLowerCase());}
                    var first=list.getFirst();
                    first.setOptionalUniqueId(i%2==0?"Hidden":null);
                    check("hidden");check(null);check("System 499");check("nonexistent");
                    Collections.swap(list,0,names.size()-1);
                }
                list.getFirst().setOptionalUniqueId(null);
                list.get(names.size()-1).setOptionalUniqueId(null);
            }
            Locale.setDefault(Locale.ROOT);
            for(int i=0;i<names.size();i++) name(list.get(i),"System "+i);
            for(int k=0;k<3;k++)for(int i=0;i<80;i++)check(new String("System "+(i+50)));
            for(int i=500;i<2052;i++) {
                var item=(StarSystemAPI)allocate("StarSystem");
                name(item,"Extended "+i);
                list.add(item);
            }
            for(int i=0;i<5;i++) {
                check("Extended 2051");
                check("Missing");
                Collections.swap(list,2047,2051);
                check("Extended 2051");
                Collections.swap(list,2047,2051);
            }
            list.subList(500,list.size()).clear();
            name(list.get(0),null);
            for(String q:new String[]{null,"unmatched"}) {
                try {
                    sector.getStarSystem(q);
                    throw new AssertionError("expected null name failure");
                } catch(NullPointerException expected) {}
            }
            name(list.get(0),"System 0");
            System.out.println("System lookup OK");
            if (!Boolean.getBoolean("benchSystems")) return;
            var mx=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
            System.out.println("systems,median_ns,p95_ns,bytes_per_lookup,digest");
            long[] times=new long[60];
            long bytes=0;
            String[] requests={"System 499","missing","System 249","System 42"};
            for(int j=-40;j<times.length;j++) {
                long pre=mx.getCurrentThreadAllocatedBytes();
                long start=System.nanoTime();
                int answer=1;
                for(int i=0;i<256;i++){
                    var found=sector.getStarSystem(requests[i%4]);
                    answer=31*answer+(found==null?-1:found.getBaseName().hashCode());
                }
                sink=answer;
                if(j>=0) {
                    times[j]=System.nanoTime()-start;
                    bytes+=mx.getCurrentThreadAllocatedBytes()-pre;
                }
            }
            Arrays.sort(times);
            System.out.printf("500,%.1f,%.1f,%.1f,%08x%n",times[30]/256.,times[56]/256.,bytes/(256.*times.length),sink);
        } finally {Locale.setDefault(old);}
    }
}
