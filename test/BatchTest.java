import java.util.*;
import java.util.concurrent.locks.LockSupport;
import org.lwjgl.util.vector.Vector2f;
import parallelsector.*;
import com.fs.starfarer.api.combat.CollisionGridAPI;

/** Exercise both optimized and shadow paths under the actual launcher chain. */
public class BatchTest {
    static void require(boolean test) {if(!test)throw new AssertionError();}
    static Object get(Object obj,String name) throws Exception {
        var f=(obj instanceof Class<?> c?c:obj.getClass()).getDeclaredField(name);
        f.setAccessible(true);
        return f.get(obj instanceof Class<?>?null:obj);
    }
    static void ready(Class<?> type) throws Exception {
        var job=get(get(type,"state"),"job");
        long end=System.nanoTime()+3_000_000_000L;
        var done=job.getClass().getSuperclass().getDeclaredField("done");
        done.setAccessible(true);
        while(!done.getBoolean(job)) {
            if(System.nanoTime()>end)throw new AssertionError("worker timeout");
            LockSupport.parkNanos(50000);
        }
    }
    static void orbit() throws Exception {
        var math=Class.forName("com.fs.starfarer.prototype.Utils");
        var direction=math.getMethod("o00000",float.class);
        var rng=new Random(6213);
        float[] a=new float[1024],rate=new float[a.length];
        OrbitBatch.frame(.05f,0);
        OrbitBatch.local();
        for(int i=0;i<a.length;i++) {
            a[i]=rng.nextFloat(0,360);
            rate[i]=rng.nextFloat(0,100);
            OrbitBatch.record(a[i],rate[i]);
        }
        float days=.025f;
        OrbitBatch.frame(days,1);
        OrbitBatch.local();
        ready(OrbitBatch.class);
        for(int i=0;i<a.length;i++) {
            float angle=a[i]-rate[i]*days+(i%7==0?1:0);
            Vector2f expected=(Vector2f)direction.invoke(null,angle);
            OrbitBatch.arm();
            Vector2f result=(Vector2f)direction.invoke(null,angle);
            require(expected!=result && expected.equals(result));
            OrbitBatch.record(angle,rate[i]);
        }
        var state=get(OrbitBatch.class,"state");
        require((long)get(state,"hits")==877 && (long)get(state,"changed")==147);
        OrbitBatch.frame(.001f,9);
        ready(OrbitBatch.class);
        for(int i=0;i<256;i++)OrbitBatch.record(a[i],rate[i]);
        OrbitBatch.frame(.001f,10);
        ready(OrbitBatch.class);
        for(int i=0;i<128;i++)OrbitBatch.record(a[i]+2,rate[i]);
        OrbitBatch.frame(.001f,69);
        ready(OrbitBatch.class);
        for(int i=0;i<256;i++) {
            float angle=a[i]-rate[i]*(.001f*60);
            OrbitBatch.arm();
            var result=(Vector2f)direction.invoke(null,angle);
            require(result.equals(direction.invoke(null,angle)));
            OrbitBatch.record(angle,rate[i]);
        }
        require((long)get(state,"hits")==877+256);
        require((long)get(state,"errors")==0);
    }

    static List<Object> drain(Iterator<Object> it) {
        List<Object> out=new ArrayList<>();
        it.forEachRemaining(out::add);
        return out;
    }

    static void combat() throws Exception {
        Class.forName("com.fs.starfarer.combat.E.A",false,BatchTest.class.getClassLoader());
        var grid=GridTest.make(BatchTest.class.getClassLoader());
        var rng=new Random(1321);
        int n=420;
        var p=new Vector2f[n];
        Object[] ids=new Object[n];
        float[] w=new float[n],h=new float[n];
        List<List<Object>> oracle=new ArrayList<>();
        CombatBatch.begin();
        for(int i=0;i<n;i++) {
            p[i]=new Vector2f(rng.nextFloat(-1900,1900),rng.nextFloat(-1900,1900));
            ids[i]=new Object();
            w[i]=rng.nextFloat(1,680);h[i]=rng.nextFloat(1,480);
            grid.addObject(ids[i],p[i],w[i],h[i]);
        }
        for(int i=0;i<n;i++)oracle.add(drain(grid.getCheckIterator(p[i],w[i],h[i])));
        CombatBatch.submit();
        ready(CombatBatch.class);
        for(int i=0;i<n;i++)
            require(oracle.get(i).equals(drain(grid.getCheckIterator(p[i],w[i],h[i]))));
        for(int i=0;i<n;i++) {
            grid.removeObject(ids[i],p[i],w[i],h[i]);
            require(!drain(grid.getCheckIterator(p[i],w[i],h[i])).contains(ids[i]));
        }
        grid.getCheckIterator(new Vector2f(123.123f,456.456f),1,1);
        Object state=get(CombatBatch.class,"state");
        require((long)get(state,"queries")>800 && (long)get(state,"removals")>400);
        require((long)get(state,"errors")==0 && (long)get(state,"changed")>0);
    }

    static void collections() {
        var data=new LinkedHashMap<String,Object>();
        data.put("Aa",123);
        data.put("BB",false);
        require(HotLoops.stringValue(data,"Aa").equals("123") && HotLoops.stringValue(data,"BB").equals("false"));
        require(HotLoops.stringValue(data,"missing")==null);
        data.put("nil",null);
        try {HotLoops.stringValue(data,"nil");throw new AssertionError();} catch(NullPointerException expected) {}
        var exotic=new LinkedHashMap<String,Object>() {
            public Object getOrDefault(Object k,Object v) {throw new AssertionError();}
        };
        exotic.put("x",1);
        require("1".equals(HotLoops.stringValue(exotic,"x")));
        require(HotLoops.mods(new LinkedHashSet<>() {
            public int size() {throw new AssertionError();}
        }).isEmpty());
    }

    public static void main(String[] args) throws Exception {
        AnglesTest.initialize();
        for(String name:List.of("campaign.CampaignEngine","campaign.CircularOrbit","campaign.rules.Memory","loading.specs.HullVariantSpec"))
            Class.forName("com.fs.starfarer."+name,false,BatchTest.class.getClassLoader());
        collections();
        orbit();
        combat();
        var timer=get(Class.forName("parallelsector.PreciseWait"),"instance");
        if(timer!=null) {
            var count=(java.util.concurrent.atomic.LongAdder)get(timer,"multi");
            long before=count.sum();
            for(int ms=1;ms<=5;ms++) {
                long start=System.nanoTime();
                FramePacing.delay(ms);
                if(ms<=4)require(System.nanoTime()-start>=ms*1_000_000L);
                Thread.currentThread().interrupt();
                try {FramePacing.delay(ms);throw new AssertionError();} catch(InterruptedException expected){}
                require(!Thread.currentThread().isInterrupted());
            }
            require(count.sum()-before==3);
            require(get(Class.forName("parallelsector.PreciseWait"),"instance")==timer);
        }
        System.out.println("Batch predictions OK");
    }
}
