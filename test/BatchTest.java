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
        float[] a=new float[1024],rate=new float[a.length],period=rate.clone(),radius=rate.clone();
        OrbitBatch.frame(.05f,0);
        OrbitBatch.local();
        for(int i=0;i<a.length;i++) {
            a[i]=rng.nextFloat(0,360);
            radius[i]=rng.nextFloat(.01f,50000);
            period[i]=rng.nextFloat(.1f,5000)*(i%4==0?-1:1);
            float circumference=6.2831855f*radius[i];
            rate[i]=360f/(circumference/(circumference/period[i]));
            OrbitBatch.record(a[i],radius[i],period[i]);
        }
        float days=.025f;
        OrbitBatch.frame(days,1);
        OrbitBatch.local();
        ready(OrbitBatch.class);
        for(int i=0;i<a.length;i++) {
            float speed=OrbitBatch.rate(radius[i],period[i]);
            require(Float.floatToRawIntBits(speed)==Float.floatToRawIntBits(rate[i]));
            require(Float.isNaN(OrbitBatch.rate(Math.nextUp(radius[i]),period[i])));
            require(Float.isNaN(OrbitBatch.rate(radius[i],-period[i])));
            require(OrbitBatch.verifyRate(rate[i],speed)==rate[i]);
            float angle=a[i]-rate[i]*days+(i%7==0?1:0);
            Vector2f expected=(Vector2f)direction.invoke(null,angle);
            OrbitBatch.arm();
            Vector2f result=(Vector2f)direction.invoke(null,angle);
            require(expected!=result && expected.equals(result));
            OrbitBatch.record(angle,radius[i],period[i]);
        }
        var state=get(OrbitBatch.class,"state");
        require((long)get(state,"hits")==877 && (long)get(state,"changed")==147);
        OrbitBatch.frame(.001f,9);
        ready(OrbitBatch.class);
        for(int i=0;i<256;i++)OrbitBatch.record(a[i],radius[i],period[i]);
        OrbitBatch.frame(.001f,10);
        ready(OrbitBatch.class);
        for(int i=0;i<128;i++)OrbitBatch.record(a[i]+2,radius[i],period[i]);
        OrbitBatch.frame(.001f,69);
        ready(OrbitBatch.class);
        for(int i=0;i<256;i++) {
            float angle=a[i]-rate[i]*(.001f*60);
            OrbitBatch.arm();
            var result=(Vector2f)direction.invoke(null,angle);
            require(result.equals(direction.invoke(null,angle)));
            OrbitBatch.record(angle,radius[i],period[i]);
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
        require((long)get(state,"ordered")>=n);
        // Artificially expose only a prefix and ensure a later rectangle never
        // queries the in-progress hash table.
        var job=get(state,"job");
        var done=job.getClass().getSuperclass().getDeclaredField("done");
        var published=job.getClass().getDeclaredField("ready");
        var cursor=state.getClass().getDeclaredField("cursor");
        done.setAccessible(true);published.setAccessible(true);cursor.setAccessible(true);
        published.setInt(job,1);cursor.setInt(state,0);done.setBoolean(job,false);
        try {
            int ox=(int)get(job,"ox"),oy=(int)get(job,"oy");
            float cell=(float)get(job,"cell");
            require(CombatBatch.lookup(p[0].x,p[0].y,w[0],h[0],ox,oy,cell,true)==0);
            require(CombatBatch.lookup(p[1].x,p[1].y,w[1],h[1],ox,oy,cell,true)<0);
        } finally { done.setBoolean(job,true); }
    }

    static void sweeps() throws Exception {
        var dest=new ArrayList<Object>();
        var source=new ArrayList<>(List.of("shield","shield","other","projectile"));
        require(!CombatBatch.append(dest,dest) && CombatBatch.append(dest,source));
        require(dest.equals(source));
        require(CombatBatch.append(dest,List.of("trailer")) && dest.size()==5);
        var ray=Class.forName("com.fs.starfarer.combat.entities.K");
        Class.forName("com.fs.starfarer.combat.entities.MovingRay",false,BatchTest.class.getClassLoader());
        var from=(String)get(SweepBatch.class,"fromName");
        var to=(String)get(SweepBatch.class,"toName");
        var grid=GridTest.make(BatchTest.class.getClassLoader());
        var rays=new ArrayList<Object>();
        var rng=new Random(150243);
        var centers=new Vector2f[96];
        float[] w=new float[centers.length],h=w.clone();
        for(int i=0;i<centers.length;i++) {
            Object item=ModTest.allocate(ray);
            var a=new Vector2f(rng.nextFloat(-1800,1800),rng.nextFloat(-1800,1800));
            var b=new Vector2f(a.x+rng.nextFloat(10,400),a.y-rng.nextFloat(20,240));
            CampaignTest.put(ray,item,from,a);CampaignTest.put(ray,item,to,b);
            rays.add(item);
            centers[i]=Vector2f.add(a,b,new Vector2f());
            centers[i].scale(0.5f);
            w[i]=Math.abs(a.x-b.x);h[i]=Math.abs(a.y-b.y);
        }
        CombatBatch.begin();
        SweepBatch.begin(rays);
        for(int i=0;i<centers.length;i++)grid.addObject(rays.get(i),centers[i],50,50);
        CombatBatch.submit();
        ready(SweepBatch.class);
        ready(CombatBatch.class);
        var results=new ArrayList<List<Object>>();
        for(int i=0;i<centers.length;i++)results.add(drain(grid.getCheckIterator(centers[i],w[i],h[i])));
        Object s=get(SweepBatch.class,"state");
        require((long)get(s,"hits")==centers.length);
        drain(grid.getCheckIterator(centers[0],w[0]+1,h[0]));
        require((long)get(s,"changed")==1);
        // The second snapshot uses the previous axes to start early.
        SweepBatch.begin(rays);
        ready(SweepBatch.class);
        require((long)get(s,"submitted")==2);
        var job=get(s,"job");
        int ox=(int)get(job,"ox"),oy=(int)get(job,"oy");
        float cell=(float)get(job,"cell");
        require(CombatBatch.lookup(centers[0].x,centers[0].y,w[0],h[0],ox+1,oy,cell,false)<0);
        require(CombatBatch.lookup(centers[0].x,centers[0].y,w[0],h[0],ox,oy,cell+1,false)<0);
        SweepBatch.begin(List.of());
        for(int i=0;i<centers.length;i++)
            require(results.get(i).equals(drain(grid.getCheckIterator(centers[i],w[i],h[i]))));
        require((long)get(get(CombatBatch.class,"state"),"errors")==0);
        System.out.println("Sweep predictions OK");
    }

    static void proximity() throws Exception {
        var base=Class.forName("com.fs.starfarer.campaign.BaseCampaignEntity");
        var fleet=Class.forName("com.fs.starfarer.campaign.fleet.CampaignFleet");
        Class.forName("com.fs.starfarer.campaign.BaseLocation");
        var oracle=Class.forName("com.fs.starfarer.prototype.Utils").getMethod("return",Vector2f.class,Vector2f.class);
        var list=new ArrayList<Object>();
        var vec=new Vector2f[128];
        var rng=new Random(712);
        for(int i=0;i<vec.length;i++) {
            Object item=ModTest.allocate(fleet);
            list.add(item);
            vec[i]=new Vector2f(rng.nextFloat(-1e5f,1e5f),rng.nextFloat(-1e5f,1e5f));
            CampaignTest.put(base,item,"loc",vec[i]);
        }
        vec[2].set(vec[1]);
        Class.forName("com.fs.starfarer.campaign.ai.TacticalModule",false,BatchTest.class.getClassLoader());
        for(int i=0;i<vec.length;i++) {
            FleetSearch.begin(list,list.get(i));
            FleetSearchTest.ready();
            for(int j=i+1;j<vec.length;j++) {
                float actual=(float)oracle.invoke(null,vec[i],vec[j]);
                float predicted=FleetSearch.distance(vec[i],vec[j]);
                require(Float.floatToRawIntBits(actual)==Float.floatToRawIntBits(predicted));
                require(ProximityBatch.check(actual,predicted)==actual);
                require(FleetSearch.distance(vec[j],vec[i])==predicted);
            }
        }
        vec[3].x+=2;
        require(FleetSearch.distance(vec[127],vec[3])<0);
        require(FleetSearch.distance(vec[0],vec[1])<0);
        FleetSearch.begin(Collections.unmodifiableList(list),list.getFirst());
        require(FleetSearch.distance(vec[127],vec[1])<0);
        // Cold adaptive lookups gather hints. The interval hook should submit once.
        FleetSearch.actual(list,list.getFirst());
        FleetSearch.early(list.getFirst());
        FleetSearch.actual(list,list.getFirst());
        Object state=get(FleetSearch.class,"state");
        require((long)get(state,"reused")>0);
        FleetSearchTest.ready();
        var tracker=new com.fs.starfarer.util.IntervalTracker(1,1);
        FleetSearch.actual(list,list.getFirst(),tracker);
        FleetSearch.frame(.1f,1f);
        FleetSearch.anticipate(list.getFirst(),1f);
        require(get(state,"forecast")==null);
        FleetSearch.anticipate(list.getFirst(),9f);
        require(get(state,"forecast")==null);
        FleetSearch.anticipate(list.getFirst(),10f);
        require(get(state,"forecast")!=null && !tracker.intervalElapsed());
        FleetSearchTest.ready();
        FleetSearch.early(list.getFirst());
        FleetSearch.actual(list,list.getFirst(),tracker);
        require((long)get(state,"claimed")==1 && (long)get(state,"reused")==2);
        vec[1].x+=7;
        FleetSearch.arm(list.get(1),list.getFirst());
        require(FleetSearch.probe(vec[1],vec[0])<0);
        FleetSearch.leave();
        tracker.advance(1f);
        FleetSearch.anticipate(list.getFirst(),1f);
        require(get(state,"forecast")==null && tracker.intervalElapsed());
        // Learn three consecutive observers with the last due next frame.
        var observers=new ArrayList<Object>();
        var occupied=new HashSet<Integer>();
        for(Object f:list)if(occupied.add(System.identityHashCode(f)&2047)) {
            observers.add(f);
            if(observers.size()==3)break;
        }
        var timers=new ArrayList<com.fs.starfarer.util.IntervalTracker>();
        FleetSearch.frame(.1f,1f);
        for(Object f:observers) {
            var timer=new com.fs.starfarer.util.IntervalTracker(10,10);
            timers.add(timer);
            FleetSearch.actual(list,f,timer);
            FleetSearch.anticipate(f,1);
        }
        timers.getLast().forceCurrInterval(.1f);
        FleetSearch.frame(.1f,1f);
        FleetSearch.anticipate(observers.getFirst(),1);
        Object forecast=get(state,"forecast");
        require(forecast!=null && (int)get(state,"lead")==2);
        FleetSearch.anticipate(observers.get(1),1);
        require(get(state,"forecast")==forecast);
        FleetSearchTest.ready();
        FleetSearch.anticipate(observers.getLast(),1);
        FleetSearch.early(observers.getLast());
        FleetSearch.actual(list,observers.getLast(),timers.getLast());
        require((long)get(state,"claimed")==2 && (long)get(state,"advanced")==1);
    }

    @SuppressWarnings("unchecked")
    static void locationIndex() throws Exception {
        var type=Class.forName("com.fs.starfarer.campaign.econ.reach.ReachEconomy");
        var api=com.fs.starfarer.api.campaign.econ.MarketAPI.class;
        var location=com.fs.starfarer.api.campaign.LocationAPI.class;
        var system=Class.forName("com.fs.starfarer.campaign.StarSystem");
        Object sys=ModTest.allocate(system);
        CampaignTest.put(system,sys,"baseName","Capital I");
        var engine=type.getConstructor().newInstance();
        var markets=(List<Object>)get(engine,"markets");
        int[] calls={0,0};
        for(int i=0;i<5;i++){
            String name="id"+i;
            markets.add(java.lang.reflect.Proxy.newProxyInstance(api.getClassLoader(),new Class[]{api},
                (self,method,args)->switch(method.getName()) {
                    case "getContainingLocation"->{calls[0]++;yield sys;}
                    case "getId"->{calls[1]++;yield name;}
                    default->throw new AssertionError(method);
                }));
        }
        var dirty=type.getMethod("setLocationCacheNeedsUpdate",boolean.class);
        var lookup=type.getMethod("getMarkets",location);
        var id=system.getMethod("getId");
        var previous=Locale.getDefault();
        try {
            List<Object> prior=null;
            for(Locale locale:List.of(Locale.ROOT,Locale.forLanguageTag("tr"),Locale.ROOT)) {
                Locale.setDefault(locale);
                dirty.invoke(engine,true);
                var found=(List<Object>)lookup.invoke(engine,sys);
                require(found.getClass()==ArrayList.class && found.size()==5 && found!=prior);
                for(int i=0;i<5;i++)require(found.get(i)==markets.get(i));
                require(found==lookup.invoke(engine,sys));
                if(prior!=null)require(prior.isEmpty());
                require(id.invoke(sys).equals("Capital I".toLowerCase(locale)) && id.invoke(sys)!=id.invoke(sys));
                found.clear();
                prior=found;
                Collections.reverse(markets);
            }
            require(calls[0]==45 && calls[1]==15);
        } finally {Locale.setDefault(previous);}
        require((boolean)get(ReachIndex.class,"known") && (boolean)get(ReachIndex.class,"enabled"));
        require(!ReachIndex.append(new HashMap<>(),"x",sys));
        System.out.println("Market index OK");
    }

    static void markets() throws Exception {
        // The neutral faction initializer requires a loaded sector. Validate the pinned
        // constructor and its empty fallback here, then exercise the numeric job directly.
        Class.forName("com.fs.starfarer.campaign.Faction",false,BatchTest.class.getClassLoader());
        var start=MarketBatch.class.getDeclaredMethod("start",int.class);
        start.setAccessible(true);
        var batch=(MarketBatch)get(MarketBatch.class,"state");
        int[] input=(int[])get(get(batch,"job"),"weights");
        var reach=Class.forName("com.fs.starfarer.campaign.econ.reach.CommodityMarketData$o");
        reach.getConstructor(List.class).newInstance(List.of());
        var rng=new Random(11032);
        for(int n:new int[]{8,23,24,63,64,65,127,128,180,256}) {
            var weights=new LinkedHashMap<Object,Integer>();
            var totals=new HashMap<Object,Integer>();
            var expected=new HashMap<Object,Integer>();
            for(int i=0;i<n;i++) {
                Object f="ps-test-"+i;
                input[i]=rng.nextInt(128);
                weights.put(f,input[i]);
                totals.put(f,0);
            }
            require(MarketBatch.begin(weights)==null);
            start.invoke(batch,n);
            require(MarketBatch.begin(weights)==null);
            for(Object f:weights.keySet()) {
                MarketBatch.row(batch);
                int sum=0;
                for(Object other:weights.keySet())if(f!=other) {
                    boolean hostile=rng.nextBoolean();
                    if(MarketBatch.record(hostile,batch))totals.put(f,totals.get(f)+weights.get(other));
                    if(hostile)sum+=weights.get(other);
                }
                expected.put(f,sum);
            }
            if(n%2==0)ready(MarketBatch.class);
            MarketBatch.finish(batch,weights,totals);
            ready(MarketBatch.class);
            require(totals.equals(expected));
        }
        require(MarketBatch.begin(new LinkedHashMap<>())==null);
        require(MarketBatch.record(true,null));
        require((long)get(get(MarketBatch.class,"state"),"errors")==0);
        System.out.println("Adaptive predictions OK");
    }

    @SuppressWarnings("unchecked")
    static void fleetBuffers() throws Exception {
        var type=Class.forName("com.fs.starfarer.loading.specs.HullVariantSpec");
        var product=Class.forName("com.fs.starfarer.loading.specs.P");
        var specs=Class.forName("com.fs.starfarer.loading.SpecStore");
        var registry=(Map<String,Object>)specs.getMethod("new",Class.class).invoke(null,product);
        var variant=ModTest.allocate(type);
        var get=type.getMethod("getAllMods");
        var mods=new LinkedHashSet<>(List.of("ps-test-a","ps-test-b"));
        CampaignTest.put(type,variant,"hullMods",mods);
        Object a=ModTest.allocate(product),b=ModTest.allocate(product);
        registry.put("ps-test-a",a); registry.put("ps-test-b",b);
        var first=(List<?>)get.invoke(variant);
        var buf=HotLoops.offer(variant,null);
        require(buf!=null && get.invoke(variant)==buf && buf.equals(List.of(a,b)));
        // A callback may call the public method, start another fleet or mutate
        // the original variant. None of these can damage the current snapshot.
        mods.remove("ps-test-a");
        var nested=HotLoops.offer(variant,null);
        require(nested!=buf && get.invoke(variant)==nested && nested.equals(List.of(b)));
        var publicCopy=(List<?>)get.invoke(variant);
        require(publicCopy!=nested && publicCopy!=buf && buf.equals(List.of(a,b)));
        mods.add("ps-test-a");
        require(HotLoops.offer(variant,buf)==buf && get.invoke(variant)==buf && buf.equals(List.of(b,a)));
        require(first.equals(List.of(a,b)) && publicCopy.equals(List.of(b)) && nested.equals(List.of(b)));
        require(HotLoops.offer(new Object(),buf)==buf && get.invoke(variant)!=buf);
        registry.remove("ps-test-a");registry.remove("ps-test-b");
        try {
            HotLoops.offer(variant,buf);
            get.invoke(variant);
            throw new AssertionError("Missing hull mod accepted");
        } catch(java.lang.reflect.InvocationTargetException expected) {
            require(expected.getCause() instanceof RuntimeException);
        }
        mods.clear();
        require(get.invoke(variant)!=buf);
        System.out.println("Fleet loop snapshots OK");
    }
    @SuppressWarnings("unchecked")
    static void candidateGenerations() throws Exception {
        var items=new ArrayList<Object>();
        for(int i=0;i<1000;i++)items.add(new Object());
        var outer=new CandidateSet();
        outer.addAll(items);
        var inner=new CandidateSet();
        inner.addAll(items.subList(0,40));
        require(!outer.add(items.get(5)));
        require(drain(inner.iterator()).equals(items.subList(0,40)));
        var snapshot=outer.iterator();
        var local=(ThreadLocal<int[]>)get(CandidateSet.class,"TABLE");
        int[] slots=local.get();
        require(slots!=null && slots.length>1000);
        int size=slots.length-1;
        Arrays.fill(slots,size|100);
        slots[size]=-size;
        var small=new CandidateSet();
        small.addAll(items.subList(30,50));
        require(!small.add(items.get(49)));
        require(drain(small.iterator()).equals(items.subList(30,50)));
        require(drain(snapshot).equals(items));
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
        if((boolean)get(ProximityBatch.class,"enabled")) {
            candidateGenerations();
            sweeps();
            proximity();
            markets();
            locationIndex();
            if((boolean)get(HotLoops.class,"buffers"))fleetBuffers();
        }
        var timer=get(Class.forName("parallelsector.PreciseWait"),"instance");
        if(timer==null && Boolean.getBoolean("ps.requireTimer"))
            throw new AssertionError("Required Windows timer did not initialize");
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
            System.out.println("Native timer verified");
        }
        System.out.println("Batch predictions OK");
    }
}
