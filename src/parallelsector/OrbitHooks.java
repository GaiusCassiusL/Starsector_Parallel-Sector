package parallelsector;

import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.lang.constant.*;
import java.util.Arrays;
import static java.lang.constant.ConstantDescs.*;

final class OrbitHooks {
    private static final ClassDesc HELPER=ClassDesc.of("parallelsector.OrbitBatch");
    private static final ClassDesc VEC=ClassDesc.of("org.lwjgl.util.vector.Vector2f");
    private static final String DIRECTION="(F)Lorg/lwjgl/util/vector/Vector2f;";

    static byte[] frame(ClassFile cf,ClassModel model) {
        int[] sites={0,0};
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("advance") && m.methodType().stringValue().startsWith("(FL"),
            (b,e)->{
                b.with(e);
                if(e instanceof InvokeInstruction call && call.name().equalsString("convertToDays") &&
                        call.owner().asInternalName().equals(Hooks.ROOT+"campaign/CampaignClock") &&
                        call.type().equalsString("(F)F")) {
                    sites[0]++;
                    if(Topology.adaptive && FleetSearch.enabled)b.dup().fload(1)
                        .invokestatic(FleetHooks.HELPER,"frame",MethodTypeDesc.of(CD_void,CD_float,CD_float));
                    b.dup().aload(0).getfield(model.thisClass().asSymbol(),"frame",CD_long)
                        .invokestatic(HELPER,"frame",MethodTypeDesc.of(CD_void,CD_float,CD_long));
                }
                if(e instanceof ConstantInstruction c && "Current location advance".equals(c.constantValue())) {
                    sites[1]++;
                    b.invokestatic(HELPER,"local",MTD_void);
                }
            }));
        if(sites[0]!=1 || sites[1]!=1)throw new IllegalStateException("Unexpected campaign clock site");
        return result;
    }

    static byte[] step(ClassFile cf,ClassModel model) {
        int[] sites={0,0,0,0};
        var orbit=model.thisClass().asSymbol();
        boolean shadow=OrbitBatch.validate;
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("advance") && m.methodType().equalsString("(F)V"),
            new CodeTransform() {
            Label ready;
            int rate;
            public void accept(CodeBuilder b,CodeElement e) {
                if(e instanceof ConstantInstruction c && Float.valueOf(6.2831855f).equals(c.constantValue())) {
                    sites[3]++;
                    rate=b.allocateLocal(TypeKind.FLOAT);
                    b.aload(0).getfield(orbit,"radius",CD_float).aload(0).getfield(orbit,"orbitalPeriod",CD_float)
                        .invokestatic(HELPER,"rate",MethodTypeDesc.of(CD_float,CD_float,CD_float)).fstore(rate);
                    if(!shadow) {
                        Label miss=b.newLabel();
                        ready=b.newLabel();
                        b.fload(rate).fload(rate).fcmpl().ifne(miss).fload(rate).goto_(ready).labelBinding(miss);
                    }
                }
                if(e instanceof StoreInstruction i && i.typeKind()==TypeKind.FLOAT && i.slot()==4) {
                    sites[0]++;
                    if(shadow)b.fload(rate).invokestatic(HELPER,"verifyRate",MethodTypeDesc.of(CD_float,CD_float,CD_float));
                    else b.labelBinding(ready);
                }
                if(e instanceof InvokeInstruction i && i.owner().asInternalName().equals(Hooks.ROOT+"prototype/Utils") &&
                        i.name().equalsString("o00000") && i.type().equalsString(DIRECTION) && sites[0]==1) {
                    sites[1]++;
                    b.invokestatic(HELPER,"arm",MTD_void);
                }
                if(e instanceof FieldInstruction f && f.opcode()==Opcode.PUTFIELD && f.name().equalsString("currAngle")
                        && f.type().equalsString("F") && sites[1]==1) {
                    sites[2]++;
                    b.dup().aload(0).getfield(orbit,"radius",CD_float)
                        .aload(0).getfield(orbit,"orbitalPeriod",CD_float)
                        .invokestatic(HELPER,"record",MethodTypeDesc.of(CD_void,CD_float,CD_float,CD_float));
                }
                b.with(e);
            }
            }));
        if(!Arrays.equals(sites,new int[]{1,1,1,1}))throw new IllegalStateException("Unexpected orbit step");
        return result;
    }

    static byte[] math(ClassFile cf,ClassModel model) {
        int[] sites={0,0,0,0};
        boolean shadow=OrbitBatch.validate;
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("o00000") && m.methodType().equalsString(DIRECTION),
            new CodeTransform() {
                int prediction;
                public void accept(CodeBuilder b,CodeElement e) {
                    if(e instanceof InvokeInstruction i && i.owner().asInternalName().equals("java/lang/Math")) {
                        if(i.name().equalsString("cos"))sites[1]++;
                        if(i.name().equalsString("sin"))sites[2]++;
                    }
                    if(e instanceof ReturnInstruction i && i.opcode()==Opcode.ARETURN) {
                        sites[3]++;
                        if(shadow)b.aload(1).getfield(VEC,"x",CD_float).aload(1).getfield(VEC,"y",CD_float)
                            .lload(prediction).invokestatic(HELPER,"check",MethodTypeDesc.of(CD_void,CD_float,CD_float,CD_long));
                    }
                    b.with(e);
                    if(e instanceof StoreInstruction s && s.typeKind()==TypeKind.FLOAT && s.slot()==2) {
                        sites[0]++;
                        prediction=b.allocateLocal(TypeKind.LONG);
                        // Read the actual radians after the engine's mutable conversion factor.
                        b.fload(2).invokestatic(HELPER,"lookup",MethodTypeDesc.of(CD_long,CD_float)).lstore(prediction);
                        if(!shadow) {
                            Label original=b.newLabel();
                            b.lload(prediction).ldc(OrbitBatch.MISS).lcmp().ifeq(original);
                            for(String field:new String[]{"x","y"})
                                b.aload(1).lload(prediction).invokestatic(HELPER,field,MethodTypeDesc.of(CD_float,CD_long))
                                    .putfield(VEC,field,CD_float);
                            b.aload(1).areturn().labelBinding(original);
                        }
                    }
                }
            }));
        if(!Arrays.equals(sites,new int[]{1,1,1,1}))throw new IllegalStateException("Unexpected angle conversion");
        return result;
    }
}
