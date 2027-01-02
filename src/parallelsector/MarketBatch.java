package parallelsector;

import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.lang.constant.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static java.lang.constant.ConstantDescs.*;

/** Reduce commodity reach weights for the constructor's private, freshly zeroed
 * totals. The original loop still asks each faction about every other faction.
 * Release the completed prefix while the game thread collects the second half. */
public final class MarketBatch {
    static final String TARGET=Hooks.ROOT+"campaign/econ/reach/CommodityMarketData$o";
    static final String FACTION=Hooks.ROOT+"campaign/Faction";
    static final int CAP=256,WORDS=CAP/64;
    static volatile boolean enabled,known;
    static boolean validate;
    private static NumberWorker worker;
    private static MarketBatch state;
    private static final AtomicReference<Thread> owner=new AtomicReference<>();

    static final class Job extends NumberWorker.Job {
        final int[] weights=new int[CAP],totals=new int[CAP];
        final long[] flags=new long[CAP*WORDS];
        int prefix;
        int sum(int i) {
            int value=0;
            for(int w=0;w<WORDS;w++) {
                long bits=flags[i*WORDS+w];
                while(bits!=0) {
                    value+=weights[w*64+Long.numberOfTrailingZeros(bits)];
                    bits&=bits-1;
                }
            }
            return value;
        }
        void compute() {
            for(int i=0;i<prefix;i++)totals[i]=sum(i);
        }
    }
    private final Job job=new Job();
    private boolean active,submitted;
    private int n,row,col;
    private long batches,issued,ready,late,hostile,checks,errors,skipped;
    static void configure(String mode,int count) {
        if(mode.equals("off") || count==0)return;
        state=new MarketBatch();
        validate=mode.equals("validate");
        worker=new NumberWorker("PS-market");
        Runtime.getRuntime().addShutdownHook(new Thread(state::report,"PS market statistics"));
        enabled=true;
        Agent.log("Market batch="+mode);
    }
    public static MarketBatch begin(Map<?,?> weights) {
        if(!enabled || !known || weights==null || weights.getClass()!=LinkedHashMap.class)return null;
        Thread t=Thread.currentThread();
        if(owner.get()!=t && !owner.compareAndSet(null,t))return null;
        MarketBatch s=state;
        Job j=s.job;
        int n=weights.size();
        if(n<8 || n>CAP || s.active || !j.done) {s.skipped++;return null;}
        if(j.failure!=null) {enabled=false;return null;}
        int index=0;
        for(var entry:weights.entrySet()) {
            Object k=entry.getKey();
            if(k==null || k.getClass().getClassLoader()!=MarketBatch.class.getClassLoader() ||
                    !k.getClass().getName().equals("com.fs.starfarer.campaign.Faction") ||
                    !(entry.getValue() instanceof Integer value)) {s.skipped++;return null;}
            j.weights[index++]=value;
        }
        return s.start(n);
    }
    private MarketBatch start(int n) {
        MarketBatch s=this;
        Job j=job;
        Arrays.fill(j.flags,0,n*WORDS,0L);
        j.prefix=n/2;
        s.submitted=false;s.n=n;s.row=-1;s.active=true;s.batches++;
        return s;
    }
    public static void row(MarketBatch s) {
        if(s==null)return;
        s.col=0;
        // Once submitted, the main thread writes only to the disjoint suffix.
        if(++s.row==s.job.prefix && s.n>=24 && worker.offer(s.job)) {
            s.submitted=true;s.issued++;
        }
    }
    public static boolean record(boolean hostile,MarketBatch s) {
        if(s==null)return hostile;
        if(s.col==s.row)s.col++;
        int k=s.col++;
        if(hostile) {
            s.job.flags[s.row*WORDS+(k>>>6)]|=1L<<k;
            s.hostile++;
        }
        return validate && hostile;
    }
    public static void finish(MarketBatch s,Map<?,?> weights,Map<Object,Integer> totals) {
        if(s==null)return;
        Job j=s.job;
        boolean ready=s.submitted && j.done && j.failure==null;
        if(ready)s.ready++;else if(s.submitted)s.late++;
        int i=0;
        for(Object key:weights.keySet()) {
            int sum=ready && i<j.prefix ? j.totals[i] : j.sum(i);
            if(validate) {
                s.checks++;
                if(!Objects.equals(totals.get(key),sum)) {
                    if(s.errors++==0) Agent.log("Market total mismatch. Batch disabled.");
                    enabled=false;
                }
            } else if(sum!=0) totals.put(key,sum);
            i++;
        }
        s.active=false;
    }
    private void report() {
        Agent.log("Market batches="+batches+" issued="+issued+" ready="+ready+" late="+late+
            " hostile="+hostile+" skipped="+skipped+" checked="+checks+" mismatches="+errors+
            " completed="+worker.finished+" workerNs="+worker.nanos);
    }

    static byte[] hook(ClassFile cf,ClassModel model) {
        ClassDesc helper=ClassDesc.of("parallelsector.MarketBatch"),map=ClassDesc.of("java.util.Map");
        ClassDesc self=model.thisClass().asSymbol();
        var fields=model.fields().stream().filter(f->f.fieldType().equalsString("Ljava/util/Map;")).toList();
        if(fields.size()!=2 || !fields.getFirst().fieldName().equalsString("o00000"))
            throw new IllegalStateException("Unknown reach fields");
        String totals=fields.getLast().fieldName().stringValue();
        int[] count={0,0,0};
        var bytes=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("<init>") && m.methodType().equalsString("(Ljava/util/List;)V"),
            new CodeTransform() {
                int slot;
                public void accept(CodeBuilder b,CodeElement e) {
                    if(e instanceof InvokeInstruction c) {
                        if(c.owner().asInternalName().equals("java/util/Map") && c.name().equalsString("keySet")) {
                            if(++count[0]==2) {
                                slot=b.allocateLocal(TypeKind.REFERENCE);
                                b.dup().invokestatic(helper,"begin",MethodTypeDesc.of(helper,map)).astore(slot);
                            } else if(count[0]==3) {
                                b.aload(slot).invokestatic(helper,"row",MethodTypeDesc.of(CD_void,helper));
                            }
                        }
                        if(c.owner().asInternalName().equals(Hooks.ROOT+"api/campaign/FactionAPI") &&
                                c.name().equalsString("isHostileTo") && count[0]==3) {
                            count[1]++;
                            b.with(e).aload(slot).invokestatic(helper,"record",MethodTypeDesc.of(CD_boolean,CD_boolean,helper));
                            return;
                        }
                    }
                    if(e instanceof ReturnInstruction && count[1]==1) {
                        count[2]++;
                        b.aload(slot).aload(0).getfield(self,"o00000",map).aload(0).getfield(self,totals,map)
                            .invokestatic(helper,"finish",MethodTypeDesc.of(CD_void,helper,map,map));
                    }
                    b.with(e);
                }
            }));
        if(!Arrays.equals(count,new int[]{3,1,1}))throw new IllegalStateException("Unknown reach constructor");
        return bytes;
    }
}
