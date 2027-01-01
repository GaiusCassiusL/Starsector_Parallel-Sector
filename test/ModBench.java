import java.lang.invoke.*;
import java.lang.management.ManagementFactory;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import com.fs.starfarer.api.campaign.*;
import parallelsector.*;

// Synthetic call-site replays, never in the agent JAR. Requires --pack dependencies.
public class ModBench {
    static final StarSystemAPI[] systems=new StarSystemAPI[1122];
    static final Object[] demand=new Object[40000];
    static MethodHandle sources;
    static volatile int sink;
    static final int BATCH=32;
    static int original(int index) {
        List<Object> all=new ArrayList<>();
        for (var s:systems) all.addAll(s.getFleets());
        if(index>=all.size()) index=0;
        return (Integer)all.get(index);
    }
    static int selected(int index,boolean reuse) {
        var all=new FleetSelection(index);
        for (var s:systems) {
            var view=reuse ? all.lookup(s) : null;
            all.addAll(view!=null?view:reuse ? all.observe(s.getFleets()) : s.getFleets());
        }
        if(index>=all.size()) index=0;
        return (Integer)all.get(index);
    }
    static int scanner(boolean reuse) throws Throwable {
        Set<Object> keys=new LinkedHashSet<>();
        for (Object item:demand) {
            if(reuse && DemandSources.isEmpty(item)) continue;
            keys.addAll((List<?>)sources.invokeExact(item));
        }
        int hash=1;
        for(Object key:keys) hash=hash*31+key.hashCode();
        return hash;
    }
    @SuppressWarnings("unchecked")
    static void setup(ClassLoader loader) throws Throwable {
        AnglesTest.initialize();
        var system=Class.forName("com.fs.starfarer.campaign.StarSystem");
        var base=system.getSuperclass();
        var repo=Class.forName("com.fs.util.container.repo.ObjectRepository");
        var field=MethodHandles.privateLookupIn(base,MethodHandles.lookup()).findVarHandle(base,"objects",repo);
        var list=repo.getMethod("getList",Class.class);
        int count=0;
        for(int i=0;i<systems.length;i++) {
            systems[i]=(StarSystemAPI)ModTest.allocate(system);
            Object repository=repo.getConstructor().newInstance();
            field.set(systems[i],repository);
            var fleets=(List<Object>)list.invoke(repository,CampaignFleetAPI.class);
            if (i%7==1) for(int n=0;n<i%5+1;n++) fleets.add(count++);
        }
        if (selected(1,true)!=1 || new FleetSelection(1).lookup(systems[0])==null)
            throw new AssertionError("Missing cached fleet view");
        for (int i=0;i<count+2;i++)
            if(original(i)!=selected(i,true) || original(i)!=selected(i,false))throw new AssertionError("selection");
        var type=Class.forName("data.kaysaar.aotd.tot.scripts.commoditydata.AoTDAdditionalProdData",false,loader);
        var parent=type.getSuperclass().getSuperclass();
        var access=MethodHandles.privateLookupIn(parent,MethodHandles.lookup()).findVarHandle(parent,"flatMods",LinkedHashMap.class);
        sources=MethodHandles.publicLookup().findVirtual(type,"getSources",MethodType.methodType(List.class))
            .asType(MethodType.methodType(List.class,Object.class));
        for(int i=0;i<demand.length;i++) {
            Object item=ModTest.allocate(type);
            var map=new LinkedHashMap<String,Object>();
            if (i==179) map.put("source",null);
            access.set(item,map);
            demand[i]=item;
        }
        if(DemandSources.view(demand[179])==null || scanner(true)!=scanner(false))
            throw new AssertionError("Missing or invalid source view");
        System.out.println("Fixture locations="+systems.length+" members="+count+" sources="+demand.length);
    }
    static int batch(int mode,int seed) throws Throwable {
        if(mode>=3) return scanner(mode==4);
        int hash=1;
        for(int i=0;i<BATCH;i++) {
            int index=(seed*BATCH+i)&511;
            hash=hash*31+(mode==0 ? original(index):selected(index,mode==2));
        }
        return hash;
    }
    static void measure(int start) throws Throwable {
        String[] names={"copy","select","live","list","view"};
        var mx=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long[][] times=new long[5][90];
        long[] bytes=new long[5];
        int[] hashes=new int[5];
        for(int j=0;j<160;j++) {
            for(int k=0;k<5;k++) {
                int mode=(j+k+start)%5;
                long before=mx.getCurrentThreadAllocatedBytes();
                long t=System.nanoTime();
                sink=batch(mode,j);
                long took=System.nanoTime()-t;
                if(j>=70) {
                    times[mode][j-70]=took;
                    bytes[mode]+=mx.getCurrentThreadAllocatedBytes()-before;
                    hashes[mode]=31*hashes[mode]+sink;
                }
            }
        }
        if(hashes[0]!=hashes[1]||hashes[0]!=hashes[2]||hashes[3]!=hashes[4])
            throw new AssertionError("Replay output differs");
        for(int m=0;m<5;m++) {
            Arrays.sort(times[m]);
            double n=m>=3?1:BATCH;
            System.out.printf(Locale.ROOT,"BENCH,%d,%s,%s,%.1f,%.1f,%.1f,%08x%n",start,
                m>=3?"demand":"fleet",names[m],(times[m][44]+times[m][45])/(2*n),
                times[m][85]/n,bytes[m]/(90*n),hashes[m]);
        }
    }
    public static void main(String[] args) throws Throwable {
        URL[] paths=new URL[args.length-1];
        for(int i=0;i<paths.length;i++) paths[i]=Path.of(args[i+1]).toUri().toURL();
        try(var loader=new URLClassLoader(paths,ModBench.class.getClassLoader())) {
            setup(loader);
            measure(Integer.parseInt(args[0]));
        }
    }
}
