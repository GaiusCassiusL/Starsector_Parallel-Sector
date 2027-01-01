import com.fs.starfarer.api.impl.campaign.terrain.HyperspaceAutomaton;
import java.lang.invoke.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

public class Equivalence {
    static long calls,checkedCells;
    static final Random rng=new Random(28985);
    static final class Original extends URLClassLoader {
        Original() { super(new URL[]{Replay.TYPE.getProtectionDomain().getCodeSource().getLocation()}); }
        @Override protected synchronized Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException {
            if (!name.equals(Replay.TYPE.getName())) return super.loadClass(name,resolve);
            var c=findLoadedClass(name);
            if (c==null) c=findClass(name);
            if (resolve) resolveClass(c);
            return c;
        }
    }
    static final class Modded extends HyperspaceAutomaton {
        Modded(){super(3,2,1.5f,2.5f);}
        @Override protected int getLiveCountAround(int x,int y){return 2;}
        void run(){
            next=new int[3][2];
            updateCells(1);
            for (int[] row:next) for (int v:row) if(v!=1) throw new AssertionError("override lost");
        }
    }
    static class Engine {
        final Object auto;
        final VarHandle column,cells,next;
        final MethodHandle update;
        Engine(Class<?> c) throws Exception {
            var lookup=MethodHandles.privateLookupIn(c,MethodHandles.lookup());
            auto=c.getConstructor(int.class,int.class,float.class,float.class).newInstance(2,2,1.5f,2.5f);
            column=lookup.findVarHandle(c,"currentColumn",int.class);
            cells=lookup.findVarHandle(c,"cells",int[][].class);
            next=lookup.findVarHandle(c,"next",int[][].class);
            update=lookup.findVirtual(c,"updateCells",MethodType.methodType(void.class,float.class)).bindTo(auto);
        }
        int run(int start,float dt,int[][] input,int[][] output) throws Throwable {
            column.set(auto,start);
            cells.set(auto,input);
            next.set(auto,output);
            update.invokeExact(dt);
            return (int)column.get(auto);
        }
    }
    static Engine reference,agent;
    static int[][] copy(int[][] a) { return Arrays.stream(a).map(int[]::clone).toArray(int[][]::new); }

    static void compare(int[][] a,int[][] b,int start,float days) throws Throwable {
        int[][] input=copy(a),expected=copy(b),observed=copy(b);
        int col=reference.run(start,days,a,expected);
        int actual=agent.run(start,days,input,observed);
        if (col!=actual || !Arrays.deepEquals(input,a) || !Arrays.deepEquals(expected,observed))
            throw new AssertionError("case "+calls+" cursor="+col+" vs "+actual+" start="+start+" dt="+days);
        checkedCells+=(long)a.length*a[0].length;
        calls++;
    }
    public static void main(String[] args) throws Throwable {
        try (var loader=new Original()) {
            reference=new Engine(loader.loadClass(Replay.TYPE.getName()));
            agent=new Engine(Replay.TYPE);
            new Modded().run();
            float[] special={0,-.001f,Float.NaN,Float.POSITIVE_INFINITY,-3,1,.5f,.125f,2,.0001f};
            for (int i=0;i<3000;i++) {
                int w=1+rng.nextInt(57),h=1+rng.nextInt(65);
                int[][] a=Replay.synthetic(w,h,i),b=Replay.synthetic(w,h,i+91);
                if(i%3==0) {
                    for (int[] row:a) for(int y=0;y<h;y+=5) row[y]=rng.nextInt();
                    for (int[] row:b) for(int y=0;y<h;y+=4) row[y]=rng.nextInt();
                    a[0][0]=Integer.MIN_VALUE;
                }
                compare(a,b,rng.nextInt(w+2),i%2==0?special[(i/2)%special.length]:rng.nextFloat()*1.2f);
            }
            for (String path:args) {
                var lines=Files.readAllLines(Path.of(path));
                int w=Integer.parseInt(lines.get(0)),h=Integer.parseInt(lines.get(1));
                int[][] a=HyperspaceAutomaton.decodeTiles(lines.get(2),w,h);
                int[][] b=HyperspaceAutomaton.decodeTiles(lines.get(3),w,h);
                for (float dt:new float[]{1f/w,.006f,.04f,.1f,.25f,1f,1.5f}) {
                    compare(a,b,0,dt);
                    compare(a,b,w/2,dt);
                    compare(a,b,w-1,dt);
                }
                int[][] out=copy(b);
                agent.run(0,1f,a,out);
                var saved=HyperspaceAutomaton.encodeTiles(out);
                var decoded=HyperspaceAutomaton.decodeTiles(saved,w,h);
                if (!Arrays.deepEquals(out,decoded)) throw new AssertionError("serialization roundtrip");
                System.out.println("OK "+Path.of(path).getFileName()+" input="+Integer.toHexString(Arrays.deepHashCode(a))+" output="+Integer.toHexString(Arrays.deepHashCode(out)));
            }
        }
        System.out.println("Oracle comparisons="+calls+" output cells compared="+checkedCells);
    }
}
