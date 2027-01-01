import com.fs.starfarer.api.impl.campaign.terrain.HyperspaceAutomaton;
import java.util.*;
import java.nio.file.*;
import java.lang.invoke.*;

// Use a private lookup so the exact base class is exercised.
public class Replay {
    static final Class<?> TYPE = HyperspaceAutomaton.class;
    static final MethodHandles.Lookup LOOKUP;
    static final VarHandle CELLS, NEXT, COLUMN;
    static final MethodHandle UPDATE;
    static {
        try {
            LOOKUP = MethodHandles.privateLookupIn(TYPE, MethodHandles.lookup());
            CELLS = LOOKUP.findVarHandle(TYPE, "cells", int[][].class);
            NEXT = LOOKUP.findVarHandle(TYPE, "next", int[][].class);
            COLUMN = LOOKUP.findVarHandle(TYPE, "currentColumn", int.class);
            UPDATE = LOOKUP.findVirtual(TYPE,"updateCells",MethodType.methodType(void.class,float.class));
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    static int[][] synthetic(int w, int h, long seed) {
        var r = new Random(seed);
        var a = new int[w][h];
        for (int[] col : a) for (int y=0;y<h;y++) col[y]=Math.max(0,r.nextInt(10)-7);
        return a;
    }

    public static void main(String[] args) throws Throwable {
        Locale.setDefault(Locale.ROOT);
        int w=1642,h=1042;
        int[][] cells,next;
        if (args.length>0) {
            var lines=Files.readAllLines(Path.of(args[0]));
            w=Integer.parseInt(lines.get(0));
            h=Integer.parseInt(lines.get(1));
            cells=HyperspaceAutomaton.decodeTiles(lines.get(2),w,h);
            next=HyperspaceAutomaton.decodeTiles(lines.get(3),w,h);
        } else {
            cells=synthetic(w,h,1);
            next=synthetic(w,h,2);
        }
        var auto=new HyperspaceAutomaton(w,h,1.5f,2.5f);
        CELLS.set(auto,cells);
        NEXT.set(auto,next);
        System.out.println("width,height,columns,iterations,median_us,p95_us,mean_us,hash");
        for(int count:Boolean.getBoolean("sweep") ? new int[]{128,256,512,768,1024,1280,w} : new int[]{1,4,16,64,256,w}) {
            if(count>w) continue;
            float days=(count+.25f)/w;
            int iterations=Math.max(40,32000/count);
            long[] times=new long[iterations];
            for (int i=-Math.max(15,iterations/2);i<iterations;i++) {
                int start=Math.floorMod(i*79,w-count+1);
                COLUMN.set(auto,start);
                long t=System.nanoTime();
                UPDATE.invokeExact(auto,days);
                long elapsed=System.nanoTime()-t;
                if((int)COLUMN.get(auto)!=start+count) throw new AssertionError("chunk mismatch");
                if(i>=0) times[i]=elapsed;
            }
            Arrays.sort(times);
            System.out.printf("%d,%d,%d,%d,%.3f,%.3f,%.3f,%08x%n",w,h,count,iterations,
                times[iterations/2]/1e3,times[(int)(.95*iterations)]/1e3,
                Arrays.stream(times).average().orElseThrow()/1e3,Arrays.deepHashCode(next));
        }
    }
}


