package parallelsector;

import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.lang.invoke.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Copy only raw endpoints of pinned RC10 rays while on the combat thread.
 * Run the sweep projection during construction of the main collision grid. */
public final class SweepBatch {
    static final String BASE=Hooks.ROOT+"combat/entities/K", MOVING=Hooks.ROOT+"combat/entities/MovingRay";
    static volatile String fromName,toName;
    static volatile boolean enabled,movingKnown;
    private static State state;
    private static NumberWorker worker;
    private static final AtomicReference<Thread> owner=new AtomicReference<>();
    private static final class State {
        final CombatBatch.Job job=new CombatBatch.Job();
        Access access;
        boolean pending,current;
        int lastX,lastY;
        float lastCell;
        long submitted,rays,hits,late,changed,skipped;
        State() {job.sweep=true;}
    }
    static void inspect(ClassModel model) {
        var fields=new HashMap<String,String>();
        for(var m:model.methods()) {
            String method=m.methodName().stringValue();
            if(!method.equals("getFrom") && !method.equals("getTo"))continue;
            var reads=m.code().orElseThrow().elementList().stream().filter(FieldInstruction.class::isInstance)
                .map(FieldInstruction.class::cast).toList();
            if(reads.size()!=1 || !reads.getFirst().type().equalsString(FleetHooks.VECTOR))
                throw new IllegalStateException("Unknown ray endpoint");
            fields.put(method,reads.getFirst().name().stringValue());
        }
        fromName=Objects.requireNonNull(fields.get("getFrom"));
        toName=Objects.requireNonNull(fields.get("getTo"));
    }
    private record Access(Class<?> base,Class<?> vector,VarHandle from,VarHandle to,VarHandle x,VarHandle y) {
        static Access resolve() throws ReflectiveOperationException {
            var loader=SweepBatch.class.getClassLoader();
            var base=Class.forName(BASE.replace('/','.'),false,loader);
            var vec=Class.forName("org.lwjgl.util.vector.Vector2f",false,loader);
            var l=MethodHandles.privateLookupIn(base,MethodHandles.lookup());
            var p=MethodHandles.publicLookup();
            return new Access(base,vec,l.findVarHandle(base,fromName,vec),l.findVarHandle(base,toName,vec),
                p.findVarHandle(vec,"x",float.class),p.findVarHandle(vec,"y",float.class));
        }
        void snapshot(CombatBatch.Job j,Object obj) {
            if(obj==null)return;
            Class<?> c=obj.getClass();
            if(c!=base && !(movingKnown && c.getSuperclass()==base && c.getClassLoader()==base.getClassLoader()
                    && c.getName().equals("com.fs.starfarer.combat.entities.MovingRay")))return;
            Object a=from.get(obj),b=to.get(obj);
            if(a==null || b==null || a.getClass()!=vector || b.getClass()!=vector)return;
            float ax=(float)x.get(a),ay=(float)y.get(a),bx=(float)x.get(b),by=(float)y.get(b);
            if(!Float.isFinite(ax) || !Float.isFinite(ay) || !Float.isFinite(bx) || !Float.isFinite(by))return;
            int i=j.n++;
            j.x[i]=ax;j.y[i]=ay;j.width[i]=bx;j.height[i]=by;
        }
    }
    static void configure(boolean active,int count) {
        if(!active || count==0)return;
        state=new State();
        worker=new NumberWorker("PS-sweeps");
        Runtime.getRuntime().addShutdownHook(new Thread(SweepBatch::report,"PS sweep statistics"));
        enabled=true;
    }
    public static void begin(List<?> rays) {
        if(!enabled || !CombatBatch.enabled || !CombatBatch.gridKnown || !CombatBatch.scanKnown)return;
        Thread t=Thread.currentThread();
        if(owner.get()!=t && !owner.compareAndSet(null,t))return;
        State s=state;
        s.pending=s.current=false;
        CombatBatch.Job j=s.job;
        if(!j.done || toName==null || rays==null || rays.getClass()!=ArrayList.class ||
                rays.size()<4 || rays.size()>CombatBatch.CAP) {s.skipped++;return;}
        if(j.failure!=null) {enabled=false;return;}
        try {
            if(s.access==null)s.access=Access.resolve();
            j.n=0;
            for(int i=0,n=rays.size();i<n;i++)s.access.snapshot(j,rays.get(i));
            s.pending=j.n>=4;
            // The previous grid is a scheduling hint. Let the worker run during
            // the collision handlers, then require all live axes again at lookup.
            if(s.pending && s.lastCell>0)submit(s,s.lastX,s.lastY,s.lastCell);
        } catch(ReflectiveOperationException | RuntimeException | LinkageError ex) {
            enabled=false;Agent.log("Sweep disabled: "+ex);
        }
    }
    static void grid(int ox,int oy,float cell) {
        if(!enabled || owner.get()!=Thread.currentThread())return;
        State s=state;
        s.lastX=ox;s.lastY=oy;s.lastCell=cell;
        if(s.pending)submit(s,ox,oy,cell);
    }
    private static void submit(State s,int ox,int oy,float cell) {
        s.pending=false;
        CombatBatch.Job j=s.job;
        j.ox=ox;j.oy=oy;j.cell=cell;
        s.current=worker.offer(j);
        if(s.current){s.submitted++;s.rays+=j.n;}
    }
    static int lookup(float x,float y,float w,float h,int ox,int oy,float cell) {
        if(!enabled || owner.get()!=Thread.currentThread() || !state.current)return -1;
        State s=state;
        CombatBatch.Job j=s.job;
        if(ox!=j.ox || oy!=j.oy || cell!=j.cell)return -1;
        if(!j.done) {s.late++;return -1;}
        if(j.failure!=null) {enabled=false;return -1;}
        int i=j.find(x,y,w,h);
        if(i<0) {s.changed++;return -1;}
        s.hits++;
        return i+CombatBatch.CAP;
    }
    static CombatBatch.Job job(){return state.job;}
    static void report() {
        State s=state;
        Agent.log("Sweep batches="+s.submitted+" rays="+s.rays+" hits="+s.hits+" late="+s.late+
            " changed="+s.changed+" skipped="+s.skipped+" completed="+worker.finished+" workerNs="+worker.nanos);
    }
}
