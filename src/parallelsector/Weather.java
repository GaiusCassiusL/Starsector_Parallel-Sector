package parallelsector;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;

public final class Weather {
    static volatile boolean enabled;
    static boolean validate;
    static final LongAdder computed=new LongAdder(), checked=new LongAdder(), mismatches=new LongAdder(),
        fallback=new LongAdder(), parallel=new LongAdder(), cellsProcessed=new LongAdder();
    private static final ThreadLocal<Scratch> LOCAL=ThreadLocal.withInitial(Scratch::new);
    private static volatile ExecutorService pool;
    private static int minCells, workerCount;
    private static volatile boolean lookAhead;
    private static volatile long lastHit;
    private static final LongAdder issued=new LongAdder(), reused=new LongAdder(),
        reusedCells=new LongAdder(), stale=new LongAdder(), late=new LongAdder(), workerNs=new LongAdder();
    private static final AtomicBoolean busy=new AtomicBoolean();
    private static final AtomicBoolean preparing=new AtomicBoolean();

    static void configure(String mode, int workers, int minimum,boolean ahead) {
        if (mode.equals("off")) return;
        validate=mode.equals("validate");
        if ((validate || mode.equals("parallel")) && workers>0) {
            lookAhead=ahead;
            workerCount=workers;
            minCells=minimum;
            pool=Executors.newFixedThreadPool(workers,Thread.ofPlatform()
                .daemon(true).inheritInheritableThreadLocals(false).name("PS-weather-",1).factory());
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            Agent.log("Weather calls="+computed.sum()+" cells="+cellsProcessed.sum()+" parallel="+parallel.sum()
                +" validated="+checked.sum()+" mismatches="+mismatches.sum()+" fallback="+fallback.sum());
            if(ahead) Agent.log("Weather lookahead issued="+issued.sum()+" hits="+reused.sum()+
                " cells="+reusedCells.sum()+" stale="+stale.sum()+" late="+late.sum()+" workerNs="+workerNs.sum()+
                " lastHitBeforeExitMs="+(lastHit==0 ? -1 : (System.nanoTime()-lastHit)/1_000_000));
        },"PS statistics"));
        enabled=true;
    }

    // All input and output strips are private. The two halo columns and two
    // sentinel rows represent the non-wrapping edges of the RC10 neighborhood.
    static final class Scratch {
        int[] input=new int[0], output=new int[0];
        int from, width, height;
        boolean pending;
        Windows windows;
        final IdentityHashMap<int[],Boolean> seen=new IdentityHashMap<>();

        boolean capture(int[][] cells,int[][] next,int start,int limit) {
            pending=false;
            if (cells==null || next==null || cells==next || cells.length!=next.length ||
                    start<0 || limit<=start || start>=cells.length || cells[0]==null) return false;
            from=start;
            width=Math.min(limit,cells.length)-start;
            height=cells[0].length;
            if (width>65536 || height<1 || height>65536 || (long)(width+2)*(height+2)>4_194_304) return false;
            int begin=Math.max(0,start-1), end=Math.min(cells.length,start+width+1);
            try {
                for(int x=begin;x<end;x++) {
                    if (cells[x]==null || cells[x].length!=height) return false;
                    seen.put(cells[x],Boolean.TRUE);
                }
                for(int x=start;x<start+width;x++)
                    if (next[x]==null || next[x].length!=height || seen.put(next[x],Boolean.TRUE)!=null) return false;
            } finally { seen.clear(); }
            int stride=height+2, size=(width+2)*stride;
            if (input.length<size) input=new int[grow(size)];
            if (output.length<width*height) output=new int[grow(width*height)];
            if (start==0) Arrays.fill(input,0,stride,0);
            if (start+width==cells.length) Arrays.fill(input,size-stride,size,0);
            for(int x=begin;x<end;x++) {
                int offset=(x-start+1)*stride;
                input[offset]=input[offset+height+1]=0;
                System.arraycopy(cells[x],0,input,offset+1,height);
            }
            for(int i=0;i<width;i++) System.arraycopy(next[start+i],0,output,i*height,height);
            return true;
        }
        private static int grow(int size) {
            return Math.min(4_194_304,size+size/4);
        }
        void commit(int[][] next) {
            for(int i=0;i<width;i++) System.arraycopy(output,i*height,next[from+i],0,height);
        }
    }

    // Keep interleaved automata separate. Weak keys live only on the caller
    // side and are hints, never a substitute for the full content comparison.
    static final class Windows {
        static final class Window {
            final Ahead job=new Ahead();
            java.lang.ref.WeakReference<int[][]> owner;
            long last;
        }
        private final Window[] entries=new Window[4];
        private long clock;
        Ahead select(int[][] cells) {
            int replace=-1;
            for(int i=0;i<entries.length;i++) {
                Window w=entries[i];
                if(w==null) {
                    entries[i]=new Window();
                    replace=i;
                    break;
                }
                if(w.owner.refersTo(cells)) {w.last=++clock;return w.job;}
                if(!w.job.running && (replace<0 || w.last<entries[replace].last)) replace=i;
            }
            if(replace<0) return null;
            Window w=entries[replace];
            w.last=++clock;
            w.owner=new java.lang.ref.WeakReference<>(cells);
            w.job.ready=false;
            w.job.delay=w.job.sequential=w.job.expected=w.job.lastWidth=0;
            w.job.attempts=w.job.accepted=w.job.cooldown=w.job.penalty=0;
            return w.job;
        }
    }

    // Single-producer mailbox per strip. No object in a worker job
    // points to the engine, a calling thread or its mutable scratch buffers.
    static final class Ahead implements Runnable {
        final Scratch tile=new Scratch();
        int[] before=new int[0];
        volatile boolean running;
        boolean ready;
        int attempts,accepted,cooldown,penalty;
        int delay,sequential,expected,lastWidth;
        @Override public void run() {
            long started=System.nanoTime();
            try {
                step(tile.input,tile.output,tile.height,0,tile.width);
                ready=true;
            } catch(Throwable e) {
                lookAhead=false;
                Agent.log("Weather lookahead disabled: "+e);
            } finally {
                workerNs.add(System.nanoTime()-started);
                preparing.set(false);
                running=false;
            }
        }
        boolean take(Scratch s) {
            if(cooldown>0) {cooldown--;return false;}
            // Learn only from consecutive, equal-width requests. The caller owns
            // these fields. Never read a worker's result until publication.
            if(Topology.adaptive) {
                if(s.from==expected && lastWidth==s.width)sequential=Math.min(8,sequential+1);
                else {sequential=delay=0;}
                expected=s.from+s.width;
                lastWidth=s.width;
            }
            if(running) {
                if(sequential>=2 && s.from>=tile.from)delay=Math.min(2,delay+1);
                late.increment();
                return false;
            }
            int dx=s.from-tile.from;
            if(!ready || s.height!=tile.height || dx<0 || dx+s.width>tile.width) return false;
            int stride=s.height+2,offset=dx*stride,count=(s.width+2)*stride;
            int start=dx*s.height,size=s.width*s.height;
            // Full value comparison including both halo columns and the old
            // destination. No tick, hash, array identity or version assumptions.
            if (Arrays.mismatch(s.input,0,count,tile.input,offset,offset+count)!=-1 ||
                Arrays.mismatch(s.output,0,size,before,start,start+size)!=-1) {
                ready=false;
                stale.increment();
                return false;
            }
            System.arraycopy(tile.output,start,s.output,0,size);
            accepted++;
            lastHit=System.nanoTime();
            reused.increment();
            reusedCells.add(size);
            return true;
        }
        void submit(int[][] cells,int[][] next,int start,int width,int height) {
            if (running || cooldown>0 || start>=cells.length || start<0 || !lookAhead) return;
            // Most short visits consist of two consecutive calls. Only
            // speculate past that pair after observing a third request.
            if(Topology.adaptive && sequential==1)return;
            if(ready && tile.height==height && (start>=tile.from ||
                    sequential>=2 && tile.from-start<=2*width) &&
                    start+Math.min(width,cells.length-start)<=tile.from+tile.width) return;
            ready=false;
            // Keep scheduling overhead bounded when columns jump between grids
            // or the worker cannot keep up. Periodically sample again.
            if(attempts>=(Topology.adaptive?16:64)) {
                boolean unproductive=accepted<(Topology.adaptive?8:16);
                attempts=accepted=0;
                if(unproductive) {
                    cooldown=Topology.adaptive ? 128<<penalty : 512;
                    penalty=Math.min(5,penalty+1);
                    return;
                }
                penalty=0;
            }
            // Give late workers one or two calls of lead. Keep the final
            // partial strip local and never predict across a generation wrap.
            if(Topology.adaptive && sequential>=2 && delay!=0) {
                int extra=delay*width;
                if(cells.length-start>=extra+width)start+=extra;
                delay--;
            }
            int horizon=Topology.adaptive ? (sequential==0?width:Math.max(4,Topology.plan.maxStrip()*width))
                    : Math.max(16,6*width);
            int n=Math.min(cells.length-start,Math.min(65536/height,horizon));
            if(n<width && (!Topology.adaptive || n!=cells.length-start))return;
            if(busy.get() || preparing.get() || !tile.capture(cells,next,start,start+n)) return;
            int size=height*n;
            if(before.length<size) before=new int[size];
            System.arraycopy(tile.output,0,before,0,size);
            if(!preparing.compareAndSet(false,true)) return;
            running=true;
            try {
                pool.execute(this);
                attempts++;
                issued.increment();
            } catch(RuntimeException e) {
                running=false;
                preparing.set(false);
                lookAhead=false;
                Agent.log("Weather lookahead unavailable: "+e);
            }
        }
    }

    // One iff all bits are zero, including for the full signed int domain.
    private static int zero(int value) { return 1 ^ ((value | -value) >>> 31); }
    private static int live(int value) { return zero(value ^ 1); }

    static void step(int[] in,int[] out,int height,int begin,int end) {
        int stride=height+2;
        for (int x=begin;x<end;x++) {
            int mid=(x+1)*stride+1;
            int offset=x*height;
            for (int y=0;y<height;y++) {
                int index=mid+y;
                int following=live(in[index+1-stride])+live(in[index+1])+live(in[index+1+stride]);
                int previous=live(in[index-1-stride])+live(in[index-1])+live(in[index-1+stride]);
                int current=live(in[index-stride])+live(in[index+stride]);
                int state=in[index];
                // Only dead centers with exactly two live neighbors are born.
                // The three flags are mutually exclusive. keep is -1 only when
                // the old 'next' value must survive, including unknown states.
                int birth=zero(state | ((previous+current+following)^2));
                int live=live(state);
                int dying=zero(state ^ 2);
                int keep=(birth | live | dying)-1;
                out[offset+y]=(out[offset+y] & keep) | birth | (live<<1);
            }
        }
    }

    private static void run(Scratch s) throws Exception {
        ExecutorService executor=pool;
        int tasks=Math.min(workerCount,s.width-1);
        if (executor==null || tasks<1 || s.width*s.height<minCells || !busy.compareAndSet(false,true)) {
            step(s.input,s.output,s.height,0,s.width);
            return;
        }
        try {
            var finish=new CountDownLatch(tasks);
            var failure=new AtomicReference<Throwable>();
            int[] input=s.input,output=s.output;
            int height=s.height;
            // Jobs capture primitive strips and boundaries only. The caller
            // contributes one contiguous chunk while workers process the rest.
            for (int i=0;i<tasks;i++) {
                int lo=s.width*i/(tasks+1),hi=s.width*(i+1)/(tasks+1);
                executor.execute(() -> {
                    try { step(input,output,height,lo,hi); }
                    catch (Throwable e) { failure.compareAndSet(null,e); }
                    finally { finish.countDown(); }
                });
            }
            step(input,output,height,s.width*tasks/(tasks+1),s.width);
            if (!finish.await(100,TimeUnit.MILLISECONDS)) throw new TimeoutException("worker timeout");
            if (failure.get()!=null) throw new ExecutionException(failure.get());
            parallel.increment();
        } catch (Throwable e) {
            // Never recycle arrays that a late worker may still be writing.
            LOCAL.remove();
            pool=null;
            executor.shutdownNow();
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw e;
        } finally {
            busy.set(false);
        }
    }

    public static boolean compute(int[][] cells,int[][] next,int start,int limit) {
        if (!enabled) return false;
        try {
            var s=LOCAL.get();
            if (!s.capture(cells,next,start,limit)) { fallback.increment(); return false; }
            boolean small=lookAhead && s.width<=48 && s.height<=4096 && s.width*s.height<minCells;
            if(small && s.windows==null) s.windows=new Windows();
            Ahead ahead=small ? s.windows.select(cells) : null;
            boolean hit=ahead!=null && ahead.take(s);
            // Snapshot the future while the current input is still private.
            // Overlap the next strip with the caller's local computation.
            if(ahead!=null) ahead.submit(cells,next,limit,s.width,s.height);
            if(!hit)run(s);
            computed.increment();
            cellsProcessed.add((long)s.height*s.width);
            if (validate) {
                s.pending=true;
                return false;
            }
            s.commit(next);
            return true;
        } catch (Throwable e) {
            enabled=false;
            fallback.increment();
            Agent.log("Weather disabled, using original loop: "+e);
            return false;
        }
    }
    public static void check(int[][] next) {
        try {
            var s=LOCAL.get();
            if (!s.pending) return;
            s.pending=false;
            for (int x=0;x<s.width;x++) {
                int offset=x*s.height;
                int y=Arrays.mismatch(s.output,offset,offset+s.height,next[s.from+x],0,s.height);
                if (y>=0) {
                    enabled=false;
                    mismatches.increment();
                    Agent.log("Weather mismatch at "+(s.from+x)+","+y+" original="+next[s.from+x][y]+
                        " candidate="+s.output[offset+y]+". Original retained, optimization disabled.");
                    return;
                }
            }
            checked.increment();
        } catch (Throwable e) {
            enabled=false;
            Agent.log("Validation disabled: "+e);
        }
    }
}
