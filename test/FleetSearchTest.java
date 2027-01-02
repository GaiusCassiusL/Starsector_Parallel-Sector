import org.lwjgl.util.vector.Vector2f;
import parallelsector.FleetSearch;
import java.util.*;
import java.util.concurrent.locks.LockSupport;

// Exercise the actual RC10 vector math, class hooks and fleet layout without loading a save.
public class FleetSearchTest {
    static final String PKG="com.fs.starfarer.campaign.";
    static Object field(Object obj,String name) throws Exception {
        Class<?> type=obj==null ? FleetSearch.class : obj.getClass();
        var f=type.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(obj);
    }
    static void ready() throws Exception {
        Object job=field(field(null,"state"),"job");
        long limit=System.nanoTime()+2_000_000_000L;
        while(!(boolean)field(job,"done")) {
            if(System.nanoTime()>limit) throw new AssertionError("worker timeout");
            LockSupport.parkNanos(10000);
        }
    }
    static void require(boolean b) { if(!b) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        AnglesTest.initialize();
        Class.forName(PKG+"ai.TacticalModule",false,FleetSearchTest.class.getClassLoader());
        var base=Class.forName(PKG+"BaseCampaignEntity");
        var fleet=Class.forName(PKG+"fleet.CampaignFleet");
        var oracle=Class.forName("com.fs.starfarer.prototype.Utils").getMethod("return",Vector2f.class,Vector2f.class);
        var list=new ArrayList<Object>();
        var vec=new Vector2f[512];
        var rng=new Random(57279);
        for(int i=0;i<vec.length;i++) {
            Object item=ModTest.allocate(fleet);
            list.add(item);
            vec[i]=new Vector2f();
            CampaignTest.put(base,item,"loc",vec[i]);
        }
        Object observer=list.getFirst();
        for(int round=0;round<100;round++) {
            for(var v:vec) v.set(rng.nextFloat(-10000,10000),rng.nextFloat(-10000,10000));
            vec[1].set(vec[0]);
            FleetSearch.begin(list,observer);
            ready();
            for(int i=1;i<vec.length;i++) {
                FleetSearch.arm(list.get(i),observer);
                float actual=FleetSearch.probe(vec[i],vec[0]);
                float expected=(float)oracle.invoke(null,vec[i],vec[0]);
                require(Float.floatToRawIntBits(actual)==Float.floatToRawIntBits(expected));
                require(FleetSearch.check(expected,actual)==expected);
                float edge=Math.max(0,expected-100f),range=i%3==0 ? edge : 6500;
                int sign=edge>range ? 1 : edge<range ? -1 : 0;
                require(FleetSearch.compare(edge,range,sign,100)==sign);
                FleetSearch.leave();
            }
        }
        FleetSearch.begin(list,observer);
        ready();
        // A second caller must not consume or overwrite the first caller's scan.
        var other=new java.util.concurrent.FutureTask<Boolean>(() -> {
            FleetSearch.begin(list,observer);
            FleetSearch.arm(list.get(2),observer);
            var result=FleetSearch.probe(vec[2],vec[0]);
            FleetSearch.leave();
            return result<0;
        });
        Thread.ofPlatform().start(other);
        require(other.get());
        require(FleetSearch.probe(vec[2],vec[0])<0);
        vec[1].x+=123;
        FleetSearch.arm(list.get(1),observer);
        require(FleetSearch.probe(vec[1],vec[0])<0);
        vec[0].y+=1;
        FleetSearch.arm(list.get(2),observer);
        require(FleetSearch.probe(vec[2],vec[0])<0);
        FleetSearch.leave();
        var custom=new ArrayList<Object>(list) {
            public int size() {throw new AssertionError("unexpected list callback");}
        };
        FleetSearch.begin(custom,observer);
        FleetSearch.begin(new ArrayList<>(list.subList(0,2)),observer);
        FleetSearch.begin(new ArrayList<>(Collections.nCopies(1025,observer)),observer);
        vec[5].x=Float.NaN;
        FleetSearch.begin(list,observer);
        FleetSearch.arm(observer,observer);
        require(FleetSearch.probe(vec[0],vec[0])<0);
        require((long)field(field(null,"state"),"accepted")>10000);
        require((long)field(field(null,"state"),"unsupported")>=3);
        require((long)field(field(null,"state"),"small")==1);
        require((long)field(field(null,"state"),"miss")>=2);
        require((boolean)field(null,"enabled"));
        // Force the "still running" publication state while the daemon is idle.
        vec[5].x=5;
        FleetSearch.begin(list,observer);
        ready();
        Object job=field(field(null,"state"),"job");
        var done=job.getClass().getDeclaredField("done");
        done.setAccessible(true);
        var published=job.getClass().getDeclaredField("ready");
        published.setAccessible(true);
        published.setInt(job,3);
        done.setBoolean(job,false);
        try {
            FleetSearch.arm(list.get(2),observer);
            require(FleetSearch.probe(vec[2],vec[0])==(float)oracle.invoke(null,vec[2],vec[0]));
            FleetSearch.leave();
            FleetSearch.arm(list.get(3),observer);
            require(FleetSearch.probe(vec[3],vec[0])<0);
            FleetSearch.leave();
            FleetSearch.begin(list,observer);
            require((long)field(field(null,"state"),"late")==1);
            require((long)field(field(null,"state"),"busy")==1);
        } finally {
            published.setInt(job,vec.length);
            done.setBoolean(job,true);
        }
        if(args.length>0 && args[0].equals("fault")) {
            require(FleetSearch.check(1,2)==1);
            require(!(boolean)field(null,"enabled"));
        }
        System.out.println("Fleet predictions OK");
    }
}
