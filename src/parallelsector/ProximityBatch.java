package parallelsector;

import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.lang.constant.*;
import java.util.Arrays;
import java.util.concurrent.atomic.LongAdder;
import static java.lang.constant.ConstantDescs.*;

/** Reuse the tactical worker's distances beyond the ordered visibility scan.
 * The observer is fixed, so a linear-size table covers both operand orders. */
public final class ProximityBatch {
    static volatile boolean enabled;
    static boolean validate;
    private static final LongAdder hits=new LongAdder(),checks=new LongAdder(),errors=new LongAdder(),
        late=new LongAdder(),misses=new LongAdder();
    static void configure(String mode,int count) {
        if(mode.equals("off") || count==0)return;
        validate=mode.equals("validate");
        Runtime.getRuntime().addShutdownHook(new Thread(()->Agent.log("Proximity hits="+hits.sum()+
            " late="+late.sum()+" stale="+misses.sum()+" checked="+checks.sum()+" mismatches="+errors.sum()),
            "PS proximity statistics"));
        enabled=true;
        Agent.log("Proximity batch="+mode);
    }
    // Called only on PS-fleet. No references to live fleets or vectors.
    static void index(FleetSearch.Job j) {
        j.mask=Integer.highestOneBit(j.size*2-1)*2-1;
        Arrays.fill(j.slots,0,j.mask+1,0);
        for(int i=0;i<j.size;i++) {
            int h=CombatBatch.Job.hash(j.x[i],j.y[i]);
            for(int k=0;k<8;k++) {
                int slot=(h+k)&j.mask;
                if(j.slots[slot]==0) {j.slots[slot]=i+1;break;}
            }
        }
        j.indexed=true;
    }
    static float lookup(FleetSearch.Job j,float ax,float ay,float bx,float by) {
        if(!j.done || !j.indexed) {late.increment();return -1;}
        float x,y;
        if(ax==j.ox && ay==j.oy) {x=bx;y=by;}
        else if(bx==j.ox && by==j.oy) {x=ax;y=ay;}
        else {misses.increment();return -1;}
        int h=CombatBatch.Job.hash(x,y);
        for(int k=0;k<8;k++) {
            int i=j.slots[(h+k)&j.mask]-1;
            if(i<0)break;
            if(x==j.x[i] && y==j.y[i] && Float.isFinite(j.distance[i])) {
                hits.increment();
                return j.distance[i];
            }
        }
        misses.increment();
        return -1;
    }
    public static float check(float actual,float predicted) {
        if(predicted>=0) {
            checks.increment();
            if(Float.floatToRawIntBits(actual)!=Float.floatToRawIntBits(predicted)) {
                errors.increment();enabled=false;Agent.log("Proximity mismatch. Index disabled.");
            }
        }
        return actual;
    }
    static byte[] hook(ClassFile cf,ClassModel model) {
        int[] sites={0};
        String vec=FleetHooks.VECTOR;
        var bytes=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("advance") && m.methodType().equalsString("(F)V"),
            (b,e)->{
                if(e instanceof InvokeInstruction c && c.owner().asInternalName().equals(Hooks.ROOT+"prototype/Utils")
                        && c.name().equalsString("return") && c.type().equalsString("("+vec+vec+")F")) {
                    sites[0]++;
                    int d=b.allocateLocal(TypeKind.FLOAT);
                    b.dup2().invokestatic(FleetHooks.HELPER,"distance",
                        MethodTypeDesc.of(CD_float,CD_Object,CD_Object)).fstore(d);
                    if(validate) b.with(e).fload(d).invokestatic(ClassDesc.of("parallelsector.ProximityBatch"),"check",
                        MethodTypeDesc.of(CD_float,CD_float,CD_float));
                    else {
                        Label miss=b.newLabel(),done=b.newLabel();
                        b.fload(d).fconst_0().fcmpl().iflt(miss).pop2().fload(d)
                            .goto_(done).labelBinding(miss).with(e).labelBinding(done);
                    }
                    return;
                }
                b.with(e);
            }));
        if(sites[0]!=9)throw new IllegalStateException("Unexpected tactical distances "+sites[0]);
        return bytes;
    }
}
