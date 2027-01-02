package parallelsector;

import java.lang.invoke.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.locks.LockSupport;

/**
 * Prediction for the original RC10 fleet visibility loop. No list, entity, vector,
 * MethodHandle or callback is part of the work handed to the daemon.
 */
public final class FleetSearch {
    static final int CAP=1024;
    static volatile boolean enabled, knownFleet, knownMath, knownEntity;
    static boolean validate;
    private static int minimum;
    private static Thread worker;
    private static final AtomicReference<Job> pending=new AtomicReference<>();
    private static final AtomicReference<Thread> owner=new AtomicReference<>();
    private static final AtomicBoolean failed=new AtomicBoolean();
    private static final State state=new State();

    // The producer must see done=true before reusing any part of a job.
    static final class Job {
        final float[] x=new float[CAP],y=new float[CAP],radius=new float[CAP],range=new float[CAP];
        final float[] distance=new float[CAP],edge=new float[CAP];
        final int[] sign=new int[CAP];
        float ox,oy;
        int size,mask;
        volatile int ready;
        final int[] slots=new int[CAP*2];
        boolean indexed;
        volatile boolean done=true;
        void calculate() {
            for(int i=0;i<size;i++) {
                float dx=x[i]-ox,dy=y[i]-oy;
                float d=(float)Math.sqrt(dx*dx+dy*dy);
                distance[i]=d;
                float gap=d-radius[i];
                edge[i]=gap<0 ? 0 : gap;
                sign[i]=edge[i]>range[i] ? 1 : edge[i]==range[i] ? 0 : -1;
                // Publish the ordered scan before building the optional spatial
                // index. A later failure cannot change a completed prefix.
                if(i==7 || (i&31)==31)ready=i+1;
            }
        }
    }

    // Campaign thread only. Hints can be arbitrarily stale, even across locations.
    private static final class State {
        final Job job=new Job();
        final float[] radius=new float[CAP],range=new float[CAP];
        Access access;
        boolean active,armed;
        final Hint[] hints=new Hint[2048];
        Hint predicted,forecast,last;
        Clock clock;
        boolean unavailable;
        float frameSeconds,frameDays;
        int lead;
        long scheduled,claimed,advanced;
        long early,reused;
        int cursor,index=-1;
        long submitted,pairs,busy,small,unsupported,late,miss,hits,checked,accepted,excluded,mismatches;
        State() { Arrays.fill(range,Float.NaN); }
    }
    private static final class Hint {
        final WeakReference<Object> observer,tracker;
        final WeakReference<List<?>> list;
        int next=-1;
        Hint(Object observer,List<?> list,Object tracker) {
            this.observer=new WeakReference<>(observer);
            this.list=new WeakReference<>(list);
            this.tracker=new WeakReference<>(tracker);
        }
    }
    // Main-thread reads only. Never invoke advance, intervalElapsed, entity or AI
    // methods speculatively. A changed tracker can only waste a prediction.
    private record Clock(Class<?> type,VarHandle elapsed,VarHandle duration,VarHandle fired) {
        static Clock resolve() throws ReflectiveOperationException {
            Class<?> t=Class.forName("com.fs.starfarer.util.IntervalTracker",false,FleetSearch.class.getClassLoader());
            var l=MethodHandles.privateLookupIn(t,MethodHandles.lookup());
            return new Clock(t,l.findVarHandle(t,"elapsed",float.class),
                l.findVarHandle(t,"currInterval",float.class),l.findVarHandle(t,"intervalElapsed",boolean.class));
        }
        boolean due(Hint hint,float amount) {
            if(hint==null)return false;
            Object t=hint.tracker.get();
            return t!=null && t.getClass()==type && !(boolean)fired.get(t) &&
                (float)elapsed.get(t)+amount >= (float)duration.get(t);
        }
    }
    // Learn the order of recurring scans. At most one outstanding snapshot.
    // Prefer the current fleet, otherwise try up to three later observers while
    // this fleet is still advancing. No state from the worker determines whether
    // the interval fires. The original gate and list lookup must both agree.
    public static void frame(float days,float seconds) {
        if(owner.get()!=Thread.currentThread())return;
        state.frameDays=days;
        state.frameSeconds=seconds;
        state.forecast=state.last=null;
    }
    public static void anticipate(Object fleet,float seconds) {
        if(!enabled || !Topology.adaptive || owner.get()!=Thread.currentThread() || !(seconds>0))return;
        State s=state;
        if(s.unavailable || !(s.frameSeconds>0) || !(s.frameDays>0))return;
        // CampaignFleet.advance uses seconds. ModularFleetAI passes days to
        // TacticalModule. Remote groups may get a multiple of the frame time.
        float amount=seconds==s.frameSeconds?s.frameDays:s.frameDays*(seconds/s.frameSeconds);
        int index=bucket(fleet);
        Hint h=s.hints[index];
        if(h==null || !h.observer.refersTo(fleet))return;
        if(s.last!=null)s.last.next=index;
        s.last=h;
        if(s.forecast!=null) {
            if(s.forecast==h) {s.lead=0;return;}
            if(s.lead>1 && !s.clock.due(h,amount)) {s.lead--;return;}
            s.forecast=null;
        }
        if(s.clock==null) {
            try {s.clock=Clock.resolve();}
            catch(ReflectiveOperationException | RuntimeException | LinkageError ex) {
                s.unavailable=true;
                Agent.log("Fleet schedule unavailable, using interval gate");
                return;
            }
        }
        int lead=0;
        while(!s.clock.due(h,amount)) {
            if(lead==3 || h.next<0 || h.next==index)return;
            h=s.hints[h.next];
            if(h==null)return;
            lead++;
        }
        Object observer=h.observer.get();
        List<?> list=h.list.get();
        if(observer==null || list==null)return;
        begin(list,observer);
        if(s.active) {
            s.forecast=h;
            s.lead=lead;
            s.scheduled++;
            if(lead>1)s.advanced++;
        }
    }
    private static int bucket(Object observer) {return System.identityHashCode(observer)&2047;}

    // The interval gate opens before ability, terrain, avoidance and memory callbacks.
    // A past ArrayList is a hint only. Require the exact list again at the real lookup.
    public static void early(Object observer) {
        if(!enabled || owner.get()!=Thread.currentThread())return;
        State s=state;
        s.predicted=null;
        Hint hint=s.hints[bucket(observer)];
        if(hint==null || !hint.observer.refersTo(observer))return;
        List<?> list=hint.list.get();
        if(list==null || list.size()<minimum)return;
        if(hint==s.forecast && s.active)s.claimed++;
        else begin(list,observer);
        s.forecast=null;
        if(s.active) {s.predicted=hint;s.early++;}
    }

    public static void actual(List<?> list,Object observer) {
        actual(list,observer,null);
    }
    public static void actual(List<?> list,Object observer,Object tracker) {
        if(!enabled)return;
        if(owner.get()==Thread.currentThread()) {
            State s=state;
            Hint predicted=s.predicted;
            s.predicted=null;
            if(predicted!=null && predicted.observer.refersTo(observer) && predicted.list.refersTo(list) &&
                    predicted.tracker.refersTo(tracker) && s.active) {
                s.reused++;
                return;
            }
        }
        // At the actual lookup the first visibility test is only a few instructions
        // away. In adaptive mode learn the list here and submit at the next interval.
        if(!Topology.adaptive) begin(list,observer);
        else {
            Thread t=Thread.currentThread();
            if(owner.get()!=t && !owner.compareAndSet(null,t))return;
            state.active=state.armed=false;
            state.index=-1;
            if(list==null || list.getClass()!=ArrayList.class || list.size()<minimum || list.size()>CAP)return;
        }
        if(owner.get()==Thread.currentThread() && (state.active || Topology.adaptive)) {
            int i=bucket(observer);
            Hint old=state.hints[i];
            if(old==null || !old.observer.refersTo(observer) || !old.list.refersTo(list) || !old.tracker.refersTo(tracker))
                state.hints[i]=new Hint(observer,list,tracker);
        }
    }

    private record Access(Class<?> fleet, Class<?> vector, VarHandle loc, VarHandle x, VarHandle y) {
        static Access resolve() throws ReflectiveOperationException {
            ClassLoader loader=FleetSearch.class.getClassLoader();
            var base=Class.forName("com.fs.starfarer.campaign.BaseCampaignEntity",false,loader);
            var fleet=Class.forName("com.fs.starfarer.campaign.fleet.CampaignFleet",false,loader);
            var vec=Class.forName("org.lwjgl.util.vector.Vector2f",false,loader);
            var lookup=MethodHandles.publicLookup();
            return new Access(fleet,vec,MethodHandles.privateLookupIn(base,MethodHandles.lookup()).findVarHandle(base,"loc",vec),
                lookup.findVarHandle(vec,"x",float.class),lookup.findVarHandle(vec,"y",float.class));
        }
        boolean copy(Object fleetObject,Job job,int i) {
            if(fleetObject==null || fleetObject.getClass()!=fleet) return false;
            Object v=loc.get(fleetObject);
            if(v==null || v.getClass()!=vector) return false;
            float a=(float)x.get(v),b=(float)y.get(v);
            if(!Float.isFinite(a) || !Float.isFinite(b)) return false;
            if(i<0) { job.ox=a; job.oy=b; }
            else { job.x[i]=a; job.y[i]=b; }
            return true;
        }
    }

    static void configure(String mode,int workers,int min) {
        if(mode.equals("off") || workers==0) return;
        validate=mode.equals("validate");
        minimum=min;
        worker=new Thread(null,FleetSearch::run,"PS-fleet-1",0,false);
        worker.setDaemon(true);
        worker.setContextClassLoader(null);
        Runtime.getRuntime().addShutdownHook(new Thread(FleetSearch::report,"PS fleet statistics"));
        worker.start();
        enabled=true;
        Agent.log("Fleet search="+mode+" minimum="+min+" workers=1");
    }

    private static volatile long completed,workerNs;
    private static void run() {
        while(!failed.get()) {
            Job j=pending.getAndSet(null);
            if(j==null) {
                LockSupport.park();
                Thread.interrupted();
                continue;
            }
            try {
                long start=System.nanoTime();
                j.calculate();
                j.ready=j.size;
                if(ProximityBatch.enabled)ProximityBatch.index(j);
                workerNs+=System.nanoTime()-start;
                completed++;
            } catch(Throwable ex) {
                fail(ex);
            } finally { j.done=true; }
        }
    }

    private static void fail(Throwable ex) {
        enabled=false;
        if(failed.compareAndSet(false,true)) {
            LockSupport.unpark(worker);
            Agent.log("Fleet search disabled: "+ex);
        }
    }

    public static void begin(List<?> fleets,Object observer) {
        if(!enabled || !knownFleet || !knownEntity) return;
        Thread t=Thread.currentThread();
        if(owner.get()!=t && !owner.compareAndSet(null,t)) return;
        State s=state;
        s.active=s.armed=false;
        s.forecast=null;
        s.index=-1;
        Job j=s.job;
        if(!j.done) { s.busy++; return; }
        try {
            if(fleets==null || fleets.getClass()!=ArrayList.class) { s.unsupported++; return; }
            int n=fleets.size();
            if(n<minimum) { s.small++; return; }
            if(n>CAP) { s.unsupported++; return; }
            if(s.access==null) s.access=Access.resolve();
            Access a=s.access;
            if(!a.copy(observer,j,-1)) { s.unsupported++; return; }
            for(int i=0;i<n;i++) {
                if(!a.copy(fleets.get(i),j,i)) { s.unsupported++; return; }
            }
            System.arraycopy(s.radius,0,j.radius,0,n);
            System.arraycopy(s.range,0,j.range,0,n);
            j.size=n;
            j.indexed=false;
            j.ready=0;
            j.done=false;
            pending.set(j);
            LockSupport.unpark(worker);
            s.cursor=0;
            s.active=true;
            s.submitted++;
            s.pairs+=n;
        } catch(Throwable ex) { fail(ex); }
    }

    public static float distance(Object a,Object b) {
        if(!enabled || !knownMath || !ProximityBatch.enabled || owner.get()!=Thread.currentThread() ||
                !state.active || a==null || b==null)return -1;
        Access v=state.access;
        if(a.getClass()!=v.vector || b.getClass()!=v.vector)return -1;
        return ProximityBatch.lookup(state.job,(float)v.x.get(a),(float)v.y.get(a),(float)v.x.get(b),(float)v.y.get(b));
    }

    public static void arm(Object target,Object observer) {
        if(!enabled || owner.get()!=Thread.currentThread()) return;
        State s=state;
        s.index=-1;
        s.armed=s.active && target!=null && observer!=null &&
            target.getClass()==s.access.fleet && observer.getClass()==s.access.fleet;
    }

    public static void leave() {
        if(owner.get()!=Thread.currentThread()) return;
        state.armed=false;
        state.index=-1;
    }

    // A negative sentinel means the original Utils call must run.
    public static float probe(Object target,Object observer) {
        if(!enabled || owner.get()!=Thread.currentThread() || !state.armed) return -1;
        State s=state;
        s.armed=false;
        if(!knownMath || target==null || observer==null) return -1;
        try {
            Job j=s.job;
            Access a=s.access;
            if(target.getClass()!=a.vector || observer.getClass()!=a.vector ||
                    (float)a.x.get(observer)!=j.ox || (float)a.y.get(observer)!=j.oy) { s.miss++; return -1; }
            float x=(float)a.x.get(target), y=(float)a.y.get(target);
            // Self, empty fleets and early returns can skip slots. Never do a second full scan.
            for(int i=s.cursor,end=Math.min(j.size,s.cursor+8);i<end;i++) {
                if(j.x[i]!=x || j.y[i]!=y) continue;
                s.cursor=i+1;
                s.index=i;
                if(i>=j.ready) { s.late++; return -1; }
                float result=j.distance[i];
                if(!enabled || !Float.isFinite(result)) { s.miss++; return -1; }
                s.hits++;
                return result;
            }
            s.miss++;
            s.cursor=Math.min(j.size,s.cursor+1);
        } catch(Throwable ex) { fail(ex); }
        return -1;
    }

    public static float check(float original,float prediction) {
        if(prediction>=0 && owner.get()==Thread.currentThread()) {
            state.checked++;
            if(Float.floatToRawIntBits(original)!=Float.floatToRawIntBits(prediction)) mismatch();
        }
        return original;
    }

    public static int compare(float edge,float range,int original,float radius) {
        if(!enabled || owner.get()!=Thread.currentThread()) return original;
        State s=state;
        int i=s.index;
        if(i<0) return original;
        s.index=-1;
        s.radius[i]=radius;
        s.range[i]=range;
        Job j=s.job;
        if(i>=j.ready || j.radius[i]!=radius || j.range[i]!=range || j.edge[i]!=edge) return original;
        if(j.sign[i]!=original) { mismatch(); return original; }
        s.accepted++;
        if(original>0) s.excluded++;
        return validate ? original : j.sign[i];
    }

    private static void mismatch() {
        state.mismatches++;
        fail(new IllegalStateException("Fleet prediction mismatch"));
    }

    private static void report() {
        State s=state;
        Agent.log("Fleet schedule scheduled="+s.scheduled+" claimed="+s.claimed+" advanced="+s.advanced);
        Agent.log("Tactical lookahead early="+s.early+" reused="+s.reused);
        Agent.log("Fleet search submitted="+s.submitted+" completed="+completed+" pairs="+s.pairs+
            " busy="+s.busy+" small="+s.small+" unsupported="+s.unsupported+" late="+s.late+
            " stale="+s.miss+" hits="+s.hits+" checked="+s.checked+" accepted="+s.accepted+
            " excluded="+s.excluded+" workerNs="+workerNs+" mismatches="+s.mismatches);
    }
}
