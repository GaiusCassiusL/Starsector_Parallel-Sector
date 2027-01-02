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
        final float[] base=new float[CAP],rate=new float[CAP],radians=new float[CAP];
        final long[] result=new long[CAP];
        void compute() {
            for(int i=0;i<n;i++) {
                float elapsed=i<split ? days*60f : days;
                float a=(base[i]-rate[i]*elapsed)*0.017453292f;
                radians[i]=a;
                result[i]=pack((float)Math.cos(a),(float)Math.sin(a));
            }
        }
    }
    static final class History {
        int count;
        final float[] base=new float[CAP],rate=new float[CAP];
        int copyTo(Job j,int offset) {
            int n=Math.min(count,CAP-offset);
            System.arraycopy(base,0,j.base,offset,n);
            System.arraycopy(rate,0,j.rate,offset,n);
            return offset+n;
        }
    }
    private static final class State {
        final Job job=new Job();
        int pending=-1,offset;
        final History[] distant=new History[60];
        final History local=new History();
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
        s.writing=remote;
        s.pending=-1;
        s.offset=0;
        s.current=false;
        if(remote.count+s.local.count>=64 && Float.isFinite(days)) {
            if(!j.done) s.busy++;
            else if(j.failure!=null) enabled=false;
            else {
                j.split=remote.copyTo(j,0);
                j.n=s.local.copyTo(j,j.split);
                j.days=days;
                s.current=worker.offer(j);
                if(s.current)s.issued++;
            }
        }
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
    public static void record(float angle,float rate) {
        if(!enabled || owner.get()!=Thread.currentThread())return;
        State s=state;
        s.pending=-1;
        History out=s.writing;
        if(out.count==CAP) {s.overflow++;return;}
        out.base[out.count]=angle;
        out.rate[out.count++]=rate;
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
        Agent.log("Orbit batches issued="+s.issued+" finished="+worker.finished+" eligible="+s.eligible+
            " hits="+s.hits+" late="+s.late+" changed="+s.changed+" busy="+s.busy+" overflow="+s.overflow+
            " checked="+s.checked+" workerNs="+worker.nanos+" mismatches="+s.errors);
    }
}
