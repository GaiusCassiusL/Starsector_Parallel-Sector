import com.fs.starfarer.api.combat.CollisionGridAPI;
import org.lwjgl.util.vector.Vector2f;
import java.util.*;
import java.util.concurrent.*;
import java.net.*;

public class GridTest {
    static final String TYPE="com.fs.starfarer.combat.E.G";
    static CollisionGridAPI make(ClassLoader loader) throws Exception {
        return (CollisionGridAPI)Class.forName(TYPE,true,loader)
            .getConstructor(float.class,float.class,float.class,float.class,float.class)
            .newInstance(-2000f,2000f,-2000f,2000f,200f);
    }
    static int compare(Iterator<Object> a,Iterator<Object> b) {
        int count=0;
        while (a.hasNext()) {
            if (!b.hasNext() || a.next()!=b.next()) throw new AssertionError("different candidate/order");
            count++;
        }
        if (b.hasNext()) throw new AssertionError("extra candidate");
        try { b.next(); throw new AssertionError("next after end"); } catch(NoSuchElementException expected) {}
        try { b.remove(); throw new AssertionError("remove"); } catch(UnsupportedOperationException expected) {}
        return count;
    }
    static long exercise(ClassLoader loader,int seed,boolean modded) throws Exception {
        var r=new Random(seed);
        var base=make(loader);
        var fast=make(GridTest.class.getClassLoader());
        var objects=new Object[3000];
        var places=new Vector2f[objects.length];
        long checked=0;
        for (int i=0;i<objects.length;i++) {
            Object entity=modded && i%7==0 ? new GridBench.ModEntity(i) : new GridBench.Entity(i);
            if (modded && i==4) entity=null;
            places[i]=new Vector2f(r.nextFloat()*4400-2200,r.nextFloat()*4400-2200);
            objects[i]=entity;
            float size=i%2==0?270f:20f;
            base.addObject(entity,places[i],size,size);
            fast.addObject(entity,places[i],size,size);
        }
        for(int i=0;i<500;i++) {
            var point=places[i];
            float size=r.nextFloat()*1800;
            var ref=base.getCheckIterator(point,size,size);
            var test=fast.getCheckIterator(point,size,size);
            // Mutating the grid after the query and nesting an overlapping query must
            // not invalidate the earlier snapshot.
            float extent=i%2==0?270f:20f;
            base.removeObject(objects[i],point,extent,extent);
            fast.removeObject(objects[i],point,extent,extent);
            checked+=compare(base.getCheckIterator(point,size,size),fast.getCheckIterator(point,size,size));
            checked+=compare(ref,test);
        }
        return checked;
    }
    public static void main(String[] args) throws Exception {
        var parent=GridTest.class.getClassLoader();
        var src=Class.forName(TYPE,false,parent).getProtectionDomain().getCodeSource().getLocation();
        try (var loader=new URLClassLoader(new URL[]{src}) {
            @Override protected synchronized Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException {
                if (!name.equals(TYPE) && !name.startsWith(TYPE+"$")) return super.loadClass(name,resolve);
                var cls=findLoadedClass(name);
                if (cls==null) cls=findClass(name);
                if (resolve) resolveClass(cls);
                return cls;
            }
        }; var tasks=Executors.newFixedThreadPool(4)) {
            long count=0;
            List<Future<Long>> runs=new ArrayList<>();
            for (int i=0;i<8;i++) {
                int seed=i;
                runs.add(tasks.submit(()->exercise(loader,seed,seed%2==0)));
            }
            for(var f:runs) count+=f.get();
            System.out.println("Grid oracle OK: 8000 queries, ordered references compared="+count);
        }
        if (Boolean.getBoolean("inspectEntities")) for(String name:List.of("Ship","Missile","BallisticProjectile")) {
            var type=Class.forName("com.fs.starfarer.combat.entities."+name,false,parent);
            System.out.println(name+" equals="+type.getMethod("equals",Object.class).getDeclaringClass()+
                " hashCode="+type.getMethod("hashCode").getDeclaringClass());
        }
    }
}

