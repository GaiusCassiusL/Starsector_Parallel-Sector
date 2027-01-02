package parallelsector;

import java.util.concurrent.atomic.AtomicReference;

/** Calculate predicted circular orbit directions while the campaign advances economy and factions. */
public final class OrbitBatch {
    static final int CAP=16384;
    static volatile boolean enabled,mathKnown,engineKnown,orbitKnown;
    static boolean validate;
    static final long MISS=Long.MIN_VALUE;
    private static final AtomicReference<Thread> owner=new AtomicReference<>();
    private static NumberWorker worker;
    private static State state;

    static final class Job extends NumberWorker.Job {
        int n,split;
        float days;
        History remote=new History(),local=new History();
        final float[] rates=new float[CAP],radians=new float[CAP];
        final long[] result=new long[CAP];
        void compute() {
            compute(remote,0,split,days*60f);
            compute(local,split,n-split,days);
        }
        private void compute(History in,int start,int count,float elapsed) {
            for(int k=0;k<count;k++) {
                int i=start+k;
                // Retain RC10's three divisions and their rounding order.
                float circumference=6.2831855f*in.radius[k];
                float rate=360f/(circumference/(circumference/in.period[k]));
                rates[i]=rate;
                float a=(in.base[k]-rate*elapsed)*0.017453292f;
                radians[i]=a;
                result[i]=pack((float)Math.cos(a),(float)Math.sin(a));
            }
        }
    }
    static final class History {
        int count;
        final float[] base=new float[CAP],radius=new float[CAP],period=new float[CAP];
    }
    private static final class State {
        final Job job=new Job();
        int pending=-1,offset;
        final History[] distant=new History[60];
        History local=new History();
        long rates,rateChecks;
        History writing;
        long issued,eligible,hits,late,busy,changed,checked,errors,overflow;
        boolean current;
    }
    static long pack(float x,float y) {
        return ((long)Float.floatToRawIntBits(x)<<32) | (Float.floatToRawIntBits(y)&0xffffffffL);
    }
    public static float x(long p) {return Float.intBitsToFloat((int)(p>>>32));}
    public static float y(long p) {return Float.intBitsToFloat((int)p);}

    static void configure(String mode,int workers) {
        if(mode.equals("off") || workers==0)return;
        validate=mode.equals("validate");
        state=new State();
        worker=new NumberWorker("PS-orbits");
        Runtime.getRuntime().addShutdownHook(new Thread(OrbitBatch::report,"PS orbit statistics"));
        enabled=true;
        Agent.log("Orbit batch="+mode);
    }

    // RC10 advances one of sixty remote groups on each frame, followed by the
    // current location. The latter has its own history independent of the group.
    public static void frame(float days,long frame) {
        if(!enabled || !mathKnown || !orbitKnown || !engineKnown)return;
        Thread t=Thread.currentThread();
        if(owner.get()!=t && !owner.compareAndSet(null,t))return;
        State s=state;
        Job j=s.job;
        int group=Math.floorMod(frame,60);
        History remote=s.distant[group];
        if(remote==null)s.distant[group]=remote=new History();
        s.pending=-1;
        s.offset=0;
        s.current=false;
        if(remote.count+s.local.count>=64 && Float.isFinite(days)) {
            if(!j.done) s.busy++;
            else if(j.failure!=null) enabled=false;
            else {
                // The completed job returns two spare buffers. Swap ownership
                // before publishing. A busy worker keeps its own histories.
                History spare=j.remote;
                j.remote=remote;
                s.distant[group]=remote=spare;
                spare=j.local;
                j.local=s.local;
                s.local=spare;
                j.split=j.remote.count;
                j.n=Math.min(CAP,j.split+j.local.count);
                j.days=days;
                s.current=worker.offer(j);
                if(s.current)s.issued++;
            }
        }
        s.writing=remote;
        remote.count=s.local.count=0;
    }
    public static void local() {
        if(!enabled || owner.get()!=Thread.currentThread())return;
        state.writing=state.local;
        state.offset=state.job.split;
        state.pending=-1;
    }

    public static void arm() {
        if(!enabled || owner.get()!=Thread.currentThread())return;
        State s=state;
        int index=s.offset+s.writing.count;
        s.pending=s.writing!=s.local && index>=s.job.split ? -1 : index;
    }
    public static float rate(float radius,float period) {
        if(!enabled || owner.get()!=Thread.currentThread())return Float.NaN;
        State s=state;
        Job j=s.job;
        if(!s.current || !j.done || j.failure!=null)return Float.NaN;
        int k=s.writing.count;
        History h=s.writing==s.local?j.local:j.remote;
        int i=s.offset+k;
        if(i>=j.n || k>=h.count || h.radius[k]!=radius ||
                Float.floatToRawIntBits(h.period[k])!=Float.floatToRawIntBits(period) ||
                !Float.isFinite(j.rates[i]))return Float.NaN;
        s.rates++;
        return j.rates[i];
    }
    public static float verifyRate(float actual,float prediction) {
        if(Float.isFinite(prediction)) {
            state.rateChecks++;
            if(Float.floatToRawIntBits(actual)!=Float.floatToRawIntBits(prediction)) {
                state.errors++;
                enabled=false;
                Agent.log("Orbit rate mismatch. Disabled orbit worker.");
            }
        }
        return actual;
    }
    public static void record(float angle,float radius,float period) {
        if(!enabled || owner.get()!=Thread.currentThread())return;
        State s=state;
        s.pending=-1;
        History out=s.writing;
        if(out.count==CAP) {s.overflow++;return;}
        out.base[out.count]=angle;
        out.radius[out.count]=radius;
        out.period[out.count++]=period;
    }
    public static long lookup(float actualRadians) {
        if(!enabled || owner.get()!=Thread.currentThread())return MISS;
        State s=state;
        int i=s.pending;
        if(i<0)return MISS;
        s.pending=-1;
        Job j=s.job;
        if(!s.current || i>=j.n)return MISS;
        s.eligible++;
        if(!j.done) {s.late++;return MISS;}
        if(j.failure!=null || !Float.isFinite(actualRadians) ||
                Float.floatToRawIntBits(j.radians[i])!=Float.floatToRawIntBits(actualRadians)) {
            s.changed++;
            return MISS;
        }
        s.hits++;
        return j.result[i];
    }
    public static void check(float x,float y,long prediction) {
        if(prediction==MISS || owner.get()!=Thread.currentThread())return;
        state.checked++;
        if(pack(x,y)!=prediction) {
            enabled=false;
            state.errors++;
            Agent.log("Orbit direction mismatch. Disabled orbit worker.");
        }
    }
    private static void report() {
        State s=state;
        Agent.log("Orbit rates hits="+s.rates+" checked="+s.rateChecks);
        Agent.log("Orbit batches issued="+s.issued+" finished="+worker.finished+" eligible="+s.eligible+
            " hits="+s.hits+" late="+s.late+" changed="+s.changed+" busy="+s.busy+" overflow="+s.overflow+
            " checked="+s.checked+" workerNs="+worker.nanos+" mismatches="+s.errors);
    }
}
