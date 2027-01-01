import com.fs.starfarer.api.combat.CollisionGridAPI;
import org.lwjgl.util.vector.Vector2f;
import java.lang.management.ManagementFactory;
import java.util.*;

public class GridBench {
    static class Entity {
        final int id;
        Entity(int id) { this.id=id; }
    }
    static final class ModEntity extends Entity {
        ModEntity(int id) { super(id); }
        @Override public int hashCode() {return id%9;}
        @Override public boolean equals(Object o) {return o instanceof ModEntity e && e.id%9==id%9;}
    }
    static final Vector2f[] queries=new Vector2f[1024];
    static volatile long sink;
    static long run(CollisionGridAPI grid,float range) {
        long digest=1;
        for (var loc:queries) {
            var it=grid.getCheckIterator(loc,range,range);
            while(it.hasNext()) digest=31*digest+((Entity)it.next()).id;
            digest=31*digest-1;
        }
        return digest;
    }
    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        var mx=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        System.out.println("objects,range,median_ns,p95_ns,bytes_per_query,digest");
        for (int n:new int[]{500,5000,20000}) {
            var r=new Random(1234567L);
            var grid=(CollisionGridAPI)Class.forName("com.fs.starfarer.combat.E.G").getConstructor(float.class,float.class,float.class,float.class,float.class).newInstance(-10000f,10000f,-10000f,10000f,200f);
            for(int i=0;i<n;i++) {
                var pos=new Vector2f(r.nextFloat()*20000-10000,r.nextFloat()*20000-10000);
                float extent=i%10==0?400f:40f;
                grid.addObject(new Entity(i),pos,extent,extent);
            }
            for (int i=0;i<queries.length;i++)
                queries[i]=new Vector2f(r.nextFloat()*21000-10500,r.nextFloat()*21000-10500);
            for(float range:new float[]{150,800,1600}) {
                long[] times=new long[45];
                long bytes=0;
                for (int i=-25;i<times.length;i++) {
                    long initial=mx.getCurrentThreadAllocatedBytes();
                    long start=System.nanoTime();
                    sink=run(grid,range);
                    if(i>=0) {
                        times[i]=System.nanoTime()-start;
                        bytes+=mx.getCurrentThreadAllocatedBytes()-initial;
                    }
                }
                Arrays.sort(times);
                System.out.printf("%d,%.0f,%.1f,%.1f,%.1f,%016x%n",n,range,times[22]/1024.,times[42]/1024.,
                    bytes/(1024.*times.length),sink);
            }
        }
    }
}

