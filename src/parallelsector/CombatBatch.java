package parallelsector;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Predict rectangular grid cell ranges for projectile and target candidates.
 * Only numeric inputs cross threads. Grid lists, collision masks and resolution
 * remain owned by the engine. Reuse is keyed by all seven live operands.
 */
public final class CombatBatch {
    static volatile boolean enabled,gridKnown,scanKnown;
    static boolean validate;
    static final int CAP=8192;
    private static final AtomicReference<Thread> owner=new AtomicReference<>();
    private static NumberWorker worker;
    private static State state;

    static final class Job extends NumberWorker.Job {
        final float[] x=new float[CAP],y=new float[CAP],width=new float[CAP],height=new float[CAP];
        final int[] left=new int[CAP],bottom=new int[CAP],right=new int[CAP],top=new int[CAP];
        final int[] table=new int[CAP*2];
        int n,ox,oy,mask;
        float cell;
        static int hash(float x,float y) {
            int a=Float.floatToRawIntBits(x)*0x9e3779b9+Integer.rotateLeft(Float.floatToRawIntBits(y),11);
            a^=a>>>16;
            return a*0x7feb352d;
        }
        void compute() {
            mask=Integer.highestOneBit(Math.max(1,n*2-1))*2-1;
            Arrays.fill(table,0,mask+1,0);
            for(int i=0;i<n;i++) {
                left[i]=(int)(ox+(x[i]-width[i]/2f)/cell);
                right[i]=(int)(ox+(x[i]+width[i]/2f)/cell);
                bottom[i]=(int)(oy+(y[i]-height[i]/2f)/cell);
                top[i]=(int)(oy+(y[i]+height[i]/2f)/cell);
                int key=hash(x[i],y[i]);
                // Bound probe length even when many projectiles share a point.
                for(int k=0;k<12;k++) {
                    int slot=(key+k)&mask;
                    if(table[slot]==0) {table[slot]=i+1;break;}
                }
            }
        }
        int find(float a,float b,float w,float h) {
            int key=hash(a,b);
            for(int k=0;k<12;k++) {
                int i=table[(key+k)&mask]-1;
                if(i<0)break;
                if(x[i]==a && y[i]==b && width[i]==w && height[i]==h)return i;
            }
            return -1;
        }
    }

    private static final class State {
        final Job job=new Job();
        boolean gathering,current;
        long issued,late,hits,checks,errors,changed,skipped,objects,queries,removals;
    }
    static void configure(String mode,int workers) {
        if(mode.equals("off") || workers==0)return;
        validate=mode.equals("validate");
        state=new State();
        worker=new NumberWorker("PS-combat");
        Runtime.getRuntime().addShutdownHook(new Thread(CombatBatch::report,"PS combat statistics"));
        enabled=true;
        Agent.log("Combat batch="+mode);
    }
    public static void begin() {
        if(!enabled || !scanKnown || !gridKnown)return;
        Thread t=Thread.currentThread();
        if(owner.get()!=t && !owner.compareAndSet(null,t))return;
        State s=state;
        s.gathering=s.current=false;
        if(!s.job.done) {s.skipped++;return;}
        if(s.job.failure!=null) {enabled=false;return;}
        s.job.n=0;
        s.gathering=true;
    }
    public static void add(float x,float y,float w,float h,int ox,int oy,float cell) {
        if(!enabled || owner.get()!=Thread.currentThread() || !state.gathering)return;
        Job j=state.job;
        if(j.n==CAP || !(cell>0) || !Float.isFinite(cell) || !Float.isFinite(x) || !Float.isFinite(y)
                || !Float.isFinite(w) || !Float.isFinite(h))return;
        if(j.n==0) {j.ox=ox;j.oy=oy;j.cell=cell;}
        if(j.ox!=ox || j.oy!=oy || j.cell!=cell)return;
        int i=j.n++;
        j.x[i]=x; j.y[i]=y; j.width[i]=w; j.height[i]=h;
    }
    public static void submit() {
        if(!enabled || owner.get()!=Thread.currentThread() || !state.gathering)return;
        State s=state;
        s.gathering=false;
        if(s.job.n<32) {s.skipped++;return;}
        s.current=worker.offer(s.job);
        if(s.current) {s.issued++; s.objects+=s.job.n;}
    }
    public static int lookup(float x,float y,float w,float h,int ox,int oy,float cell,boolean removal) {
        if(!enabled || owner.get()!=Thread.currentThread() || !state.current)return -1;
        State s=state;
        Job j=s.job;
        if(ox!=j.ox || oy!=j.oy || cell!=j.cell)return -1;
        if(!j.done) {s.late++;return -1;}
        if(j.failure!=null) {enabled=false;return -1;}
        int i=j.find(x,y,w,h);
        if(i<0) {s.changed++;return -1;}
        s.hits++;
        if(removal)s.removals++; else s.queries++;
        return i;
    }
    public static int left(int i) {return state.job.left[i];}
    public static int bottom(int i) {return state.job.bottom[i];}
    public static int right(int i) {return state.job.right[i];}
    public static int top(int i) {return state.job.top[i];}
    public static void check(int i,int l,int b,int r,int t) {
        if(i<0)return;
        state.checks++;
        if(left(i)!=l || bottom(i)!=b || right(i)!=r || top(i)!=t) {
            state.errors++;
            enabled=false;
            Agent.log("Combat cell mismatch. Disabled combat worker.");
        }
    }
    private static void report() {
        State s=state;
        Agent.log("Combat batches issued="+s.issued+" finished="+worker.finished+" objects="+s.objects+
            " hits="+s.hits+" queries="+s.queries+" removals="+s.removals+" late="+s.late+" changed="+s.changed+
            " skipped="+s.skipped+" checked="+s.checks+" workerNs="+worker.nanos+" mismatches="+s.errors);
    }
}
