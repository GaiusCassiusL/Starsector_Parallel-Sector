import java.lang.invoke.*;
import java.lang.management.ManagementFactory;
import java.util.*;
import com.fs.starfarer.api.campaign.*;

public class CampaignBench {
    static volatile int sink;
    static final int SIZE=1024;
    static final com.sun.management.ThreadMXBean bean=
        (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
    interface Op { int run(int loops) throws Throwable; }
    static void measure(String label,int loops,Op op) throws Throwable {
        for(int i=0;i<9;i++) sink=op.run(loops);
        var timings=new double[17];
        long bytes=0;
        for(int i=0;i<timings.length;i++) {
            long alloc=bean.getCurrentThreadAllocatedBytes(),start=System.nanoTime();
            sink=op.run(loops);
            timings[i]=(System.nanoTime()-start)/(double)(loops*SIZE);
            bytes+=bean.getCurrentThreadAllocatedBytes()-alloc;
        }
        Arrays.sort(timings);
        System.out.printf(Locale.ROOT,"PATH,%s,%.3f,%.3f,%d%n",label,timings[8],
                bytes/(double)(timings.length*loops*SIZE),sink);
    }
    public static void main(String[] args) throws Throwable {
        AnglesTest.initialize();
        Class<?> manager=Class.forName(CampaignTest.PKG+"FactionManager");
        var lookup=MethodHandles.publicLookup().unreflect(manager.getMethod("getRelation",String.class,String.class))
                .bindTo(manager.getConstructor().newInstance()).asType(MethodType.methodType(Object.class,String.class,String.class));
        var system=Class.forName(CampaignTest.PKG+"StarSystem");
        var entity=Class.forName(CampaignTest.PKG+"CustomCampaignEntity");
        var base=Class.forName(CampaignTest.PKG+"BaseCampaignEntity");
        String[] a=new String[SIZE],b=new String[SIZE],out=new String[SIZE];
        Object[] expected=new Object[SIZE];
        StarSystemAPI[] systems=new StarSystemAPI[SIZE];
        SectorEntityToken[] entities=new SectorEntityToken[SIZE];
        // Two built-in classes plus a third, interface-only implementation.
        var other=java.lang.reflect.Proxy.newProxyInstance(CampaignBench.class.getClassLoader(),
            new Class[]{OrbitAPI.class},(p,m,data)->null);
        for(int i=0;i<SIZE;i++) {
            a[i]="example_faction_"+(i%181);
            b[i]=i%4==0 ? "another_faction_"+(i%47) : "player";
            expected[i]=(Object)lookup.invokeExact(a[i],b[i]);
            systems[i]=(StarSystemAPI)ModTest.allocate(system);
            CampaignTest.put(system,systems[i],"baseName","Example System "+i);
            entities[i]=(SectorEntityToken)ModTest.allocate(entity);
            Object orbit=other;
            if(i%7!=0) {
                var type=Class.forName(CampaignTest.PKG+(i%5==0?"CircularFleetOrbit":"CircularOrbit"));
                orbit=ModTest.allocate(type);
                CampaignTest.put(type,orbit,"focus",entities[i]);
            }
            CampaignTest.put(base,entities[i],"orbit",orbit);
        }
        measure("relation",64,loops->{
            int sum=0;
            for(int n=0;n<loops;n++)for(int i=0;i<SIZE;i++)
                if((Object)lookup.invokeExact(a[i],b[i])==expected[i])sum++;
            return sum;
        });
        measure("systemId",64,loops->{
            int sum=0;
            for(int n=0;n<loops;n++)for(int i=0;i<SIZE;i++) {
                out[i]=systems[i].getId();
                sum+=out[i].hashCode();
            }
            return sum+out[0].length();
        });
        measure("orbit",256,loops->{
            int sum=0;
            for(int n=0;n<loops;n++)for(int i=0;i<SIZE;i++)
                if(entities[i].getOrbitFocus()==entities[i])sum++;
            return sum;
        });
    }
}
