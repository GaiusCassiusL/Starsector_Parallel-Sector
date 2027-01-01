import java.lang.management.ManagementFactory;
import java.util.List;
import java.nio.file.*;
import com.fs.starfarer.api.impl.campaign.terrain.HyperspaceAutomaton;

// Saturated full passes for measuring CPU occupancy. Never interpret this as
// utilization under an ordinary campaign tick.
public class WorkerLoad {
    public static void main(String[] args) throws Throwable {
        var mx=ManagementFactory.getThreadMXBean();
        if(!mx.isThreadCpuTimeSupported() || !mx.isThreadCpuTimeEnabled())
            throw new IllegalStateException("Thread CPU time unavailable");
        List<String> lines=Files.readAllLines(Path.of(args[0]));
        int w=Integer.parseInt(lines.get(0)),h=Integer.parseInt(lines.get(1));
        var grid=new HyperspaceAutomaton(w,h,1.5f,2.5f);
        Replay.CELLS.set(grid,HyperspaceAutomaton.decodeTiles(lines.get(2),w,h));
        Replay.NEXT.set(grid,HyperspaceAutomaton.decodeTiles(lines.get(3),w,h));
        for(int i=0;i<100;i++) full(grid);
        var workers=Thread.getAllStackTraces().keySet().stream()
            .filter(t->t.getName().startsWith("PS-weather-")).toList();
        int n=800;
        long[] cpu=workers.stream().mapToLong(t->mx.getThreadCpuTime(t.threadId())).toArray();
        long main=mx.getCurrentThreadCpuTime();
        long start=System.nanoTime();
        for (int i=0;i<n;i++) full(grid);
        long elapsed=System.nanoTime()-start;
        main=mx.getCurrentThreadCpuTime()-main;
        System.out.println("thread,passes,wall_ns,cpu_ns");
        System.out.println("caller,"+n+","+elapsed+","+main);
        for (int i=0;i<workers.size();i++) {
            Thread t=workers.get(i);
            long delta=mx.getThreadCpuTime(t.threadId())-cpu[i];
            if (delta<0) throw new AssertionError("lost worker");
            System.out.println(t.getName()+","+n+","+elapsed+","+delta);
        }
        if (workers.isEmpty() && Runtime.getRuntime().availableProcessors()>=4 && w*h>=1048576)
            throw new AssertionError("no worker detected");
    }
    static void full(HyperspaceAutomaton grid) throws Throwable {
        Replay.COLUMN.set(grid,0);
        Replay.UPDATE.invokeExact(grid,1f);
    }
}
