package parallelsector;

import java.util.concurrent.atomic.LongAdder;

/** Keep the engine's requested short delays, even when the OS timer is coarse. */
public final class FramePacing {
    static volatile boolean enabled;
    static int limit=20;
    static final long MS=1_000_000L;
    private static final ThreadLocal<Budget> LOCAL=ThreadLocal.withInitial(Budget::new);
    private static final LongAdder samples=new LongAdder(),late=new LongAdder(),
            active=new LongAdder(),elapsed=new LongAdder();

    static void configure(boolean use,int cap) {
        limit=cap;
        enabled=use;
        if(use) Runtime.getRuntime().addShutdownHook(new Thread(()->Agent.log(
            "Frame pacing sampled="+samples.sum()+" late="+late.sum()+
            " precise="+active.sum()+" elapsedNs="+elapsed.sum()+" limit="+limit),"PS frame waits"));
    }
    static final class Budget {
        long window,probe;
        int used,score;
        boolean precise(long now) {
            if(score<2 || now-probe>=0) return false;
            if(used==0 || now-window>=1000*MS) {window=now;used=0;}
            if(used>=limit) return false;
            used++;
            return true;
        }
        void observe(long now,long elapsed) {
            if(elapsed>6*MS) score=Math.min(3,score+1);
            else score=Math.max(0,score-1);
            probe=now+4000*MS;
        }
    }

    // Instrument only the FPS limiter inside the pinned Fast Rendering Sync.sync.
    public static void delay(long millis) throws InterruptedException {
        if(!enabled || millis<1 || millis>4) {
            Thread.sleep(millis);
            return;
        }
        PreciseWait timer=PreciseWait.instance;
        if(timer!=null) { timer.delay(millis); return; }
        if(millis!=1) {
            Thread.sleep(millis);
            return;
        }
        Budget budget=LOCAL.get();
        long start=System.nanoTime();
        if(!budget.precise(start)) {
            Thread.sleep(millis);
            long end=System.nanoTime();
            budget.observe(end,end-start);
            samples.increment();
            if(end-start>6*MS)late.increment();
            return;
        }
        waitOne(start);
        active.increment();
        elapsed.add(System.nanoTime()-start);
    }

    static void waitOne(long start) throws InterruptedException {
        waitMinimum(start,MS);
    }

    static void waitMinimum(long start,long nanos) throws InterruptedException {
        do {
            if(Thread.interrupted()) throw new InterruptedException();
            Thread.onSpinWait();
        } while(System.nanoTime()-start<nanos);
    }
}
