package parallelsector;

import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.lang.constant.*;
import java.util.*;
import static java.lang.constant.ConstantDescs.*;

/** Strictly scoped to the hash-pinned RC10 tactical scan and the first visibility gate. */
final class FleetHooks {
    static final ClassDesc HELPER=ClassDesc.of("parallelsector.FleetSearch");
    static final String FLEET=Hooks.ROOT+"campaign/fleet/CampaignFleet";
    static final String TOKEN="L"+Hooks.ROOT+"api/campaign/SectorEntityToken";
    static final String VECTOR="Lorg/lwjgl/util/vector/Vector2f;";

    static byte[] tactical(ClassFile cf,ClassModel model) {
        int[] sites={0,0,0};
        var updated=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m -> m.methodName().equalsString("advance") && m.methodType().equalsString("(F)V"),
            (b,e) -> {
                if(e instanceof InvokeInstruction call) {
                    String owner=call.owner().asInternalName();
                    if(owner.equals(Hooks.ROOT+"util/IntervalTracker") && call.name().equalsString("intervalElapsed")
                            && call.type().equalsString("()Z")) {
                        sites[2]++;
                        Label skip=b.newLabel();
                        b.with(e).dup().ifeq(skip).aload(0).getfield(model.thisClass().asSymbol(),"fleet",ClassDesc.ofInternalName(FLEET))
                            .invokestatic(HELPER,"early",MethodTypeDesc.of(CD_void,CD_Object)).labelBinding(skip);
                        return;
                    }
                    if(owner.equals(FleetViews.REPO) && call.name().equalsString("getList")
                            && call.type().equalsString("(Ljava/lang/Class;)Ljava/util/List;")) {
                        sites[0]++;
                        b.with(e).dup().aload(0).getfield(model.thisClass().asSymbol(),"fleet",ClassDesc.ofInternalName(FLEET))
                            .aload(0).getfield(model.thisClass().asSymbol(),"tracker",
                                ClassDesc.ofInternalName(Hooks.ROOT+"util/IntervalTracker"))
                            .invokestatic(HELPER,"actual",MethodTypeDesc.of(CD_void,CD_List,CD_Object,CD_Object));
                        return;
                    }
                    if(owner.equals(FLEET) && call.name().equalsString("getVisibilityLevelTo")
                            && call.type().equalsString("("+TOKEN+";)"+TOKEN+"$VisibilityLevel;") && sites[0]==1) {
                        sites[1]++;
                        b.dup2().invokestatic(HELPER,"arm",MethodTypeDesc.of(CD_void,CD_Object,CD_Object))
                            .with(e).invokestatic(HELPER,"leave",MTD_void);
                        return;
                    }
                }
                b.with(e);
            }));
        if(!Arrays.equals(sites,new int[]{1,1,1})) throw new IllegalStateException("Unrecognized tactical scan");
        return updated;
    }

    static byte[] visibility(ClassFile cf,ClassModel model) {
        int[] sites={0,0,0};
        boolean shadow=FleetSearch.validate;
        var updated=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m -> m.methodName().equalsString("getVisibilityLevelTo") &&
                m.methodType().equalsString("("+TOKEN+";)"+TOKEN+"$VisibilityLevel;"),
            new CodeTransform() {
                int prediction, radius;
                public void accept(CodeBuilder b,CodeElement e) {
                    if(e instanceof InvokeInstruction call && call.owner().asInternalName().equals(Hooks.ROOT+"prototype/Utils")
                            && call.name().equalsString("return") && call.type().equalsString("("+VECTOR+VECTOR+")F")) {
                        sites[0]++;
                        prediction=b.allocateLocal(TypeKind.FLOAT);
                        radius=b.allocateLocal(TypeKind.FLOAT);
                        b.dup2().invokestatic(HELPER,"probe",MethodTypeDesc.of(CD_float,CD_Object,CD_Object)).fstore(prediction);
                        if(shadow) {
                            b.with(e).fload(prediction).invokestatic(HELPER,"check",MethodTypeDesc.of(CD_float,CD_float,CD_float));
                        } else {
                            Label miss=b.newLabel(),done=b.newLabel();
                            b.fload(prediction).fconst_0().fcmpl().iflt(miss).pop2().fload(prediction)
                                .goto_(done).labelBinding(miss).with(e).labelBinding(done);
                        }
                        return;
                    }
                    if(e instanceof Instruction op && sites[0]==1) {
                        if(op.opcode()==Opcode.FSUB && sites[1]==0) {
                            sites[1]++;
                            b.dup().fstore(radius);
                        }
                        if(op.opcode()==Opcode.FCMPL && sites[1]==1 && sites[2]==0) {
                            sites[2]++;
                            // Keep the live comparison available even on a validated hit.
                            b.dup2().with(e).fload(radius).invokestatic(HELPER,"compare",
                                MethodTypeDesc.of(CD_int,CD_float,CD_float,CD_int,CD_float));
                            return;
                        }
                    }
                    b.with(e);
                }
            }));
        if(!Arrays.equals(sites,new int[]{1,1,1})) throw new IllegalStateException("Unrecognized visibility gate");
        return updated;
    }
}
