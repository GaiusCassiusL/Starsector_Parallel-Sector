package parallelsector;

import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.lang.constant.*;
import java.util.*;
import static java.lang.constant.ConstantDescs.*;

final class CombatHooks {
    static final String SCAN=Hooks.ROOT+"combat/E/A",SPACE=Hooks.ROOT+"combat/E/G";
    private static final ClassDesc HELPER=ClassDesc.of("parallelsector.CombatBatch");
    private static final String VEC="org/lwjgl/util/vector/Vector2f";
    private static final String EDIT="(Ljava/lang/Object;L"+VEC+";FF)V",QUERY="(L"+VEC+";FF)Ljava/util/Iterator;";

    static byte[] scan(ClassFile cf,ClassModel model) {
        int[] sites={0,0,0};
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("o00000") && m.methodType().equalsString("(Lcom/fs/util/container/repo/ObjectRepository;F)V"),
            (b,e)->{
                if(e instanceof InvokeInstruction i && i.owner().asInternalName().equals(FleetViews.REPO)
                        && i.name().equalsString("getList") && i.type().equalsString("(Ljava/lang/Class;)Ljava/util/List;")) {
                    b.with(e);
                    if(++sites[2]==1 && SweepBatch.enabled)b.dup().invokestatic(ClassDesc.of("parallelsector.SweepBatch"),
                        "begin",MethodTypeDesc.of(CD_void,CD_List));
                } else if(e instanceof InvokeInstruction i && i.owner().asInternalName().equals(SPACE) &&
                        i.name().equalsString("<init>") && i.type().equalsString("(FFFFF)V")) {
                    sites[0]++;
                    b.with(e).invokestatic(HELPER,"begin",MTD_void);
                } else if(e instanceof InvokeInstruction i && i.owner().asInternalName().equals(SCAN)
                        && i.name().equalsString("o00000") && i.type().equalsString("(Ljava/util/List;Ljava/util/List;F)V")) {
                    sites[1]++;
                    b.invokestatic(HELPER,"submit",MTD_void).with(e);
                } else b.with(e);
            }));
        if(!Arrays.equals(sites,new int[]{1,1,2}))throw new IllegalStateException("Unexpected collision sequence");
        return SweepBatch.enabled ? partition(cf,cf.parse(result)) : result;
    }

    // Three fresh local lists are appended into a fourth one. Preserve the exact
    // shield / other / projectile order without three temporary toArray copies.
    static byte[] partition(ClassFile cf,ClassModel model) {
        int[] sites={0,0};
        ClassDesc list=ClassDesc.of("java.util.ArrayList");
        var bytes=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("o00000") && m.methodType().equalsString("(Ljava/util/List;F)V"),
            (b,e)->{
                if(e instanceof InvokeInstruction i) {
                    if(i.owner().asInternalName().equals("java/util/ArrayList") && i.name().equalsString("<init>") &&
                            i.type().equalsString("()V") && ++sites[0]==4) {
                        for(int slot=3;slot<=5;slot++) {
                            b.aload(slot).invokeinterface(CD_List,"size",MethodTypeDesc.of(CD_int));
                            if(slot!=3)b.iadd();
                        }
                        b.invokespecial(list,"<init>",MethodTypeDesc.of(CD_void,CD_int));
                        return;
                    }
                    if(i.owner().asInternalName().equals("java/util/List") && i.name().equalsString("addAll")
                            && i.type().equalsString("(Ljava/util/Collection;)Z") && sites[0]==4) {
                        sites[1]++;
                        b.invokestatic(HELPER,"append",MethodTypeDesc.of(CD_boolean,CD_List,CD_List));
                        return;
                    }
                }
                b.with(e);
            }));
        if(!Arrays.equals(sites,new int[]{4,3}))throw new IllegalStateException("Unknown body ordering");
        return bytes;
    }

    static byte[] grid(ClassFile cf,ClassModel model) {
        var owner=model.thisClass().asSymbol();
        var vec=ClassDesc.ofInternalName(VEC);
        boolean shadow=CombatBatch.validate;
        int[] sites={0,0,0};
        var result=cf.transformClass(model,ClassTransform.ofStateful(()->(builder,element)->{
            if(!(element instanceof MethodModel m)) {builder.with(element);return;}
            boolean add=m.methodName().equalsString("addObject") && m.methodType().equalsString(EDIT);
            boolean remove=m.methodName().equalsString("removeObject") && m.methodType().equalsString(EDIT);
            boolean query=m.methodName().equalsString("getCheckIterator") && m.methodType().equalsString(QUERY);
            if(!add && !remove && !query) {builder.with(m);return;}
            // Derive the obfuscated x offset, cell size and y offset from the verified method.
            var fields=m.code().orElseThrow().elementStream().filter(FieldInstruction.class::isInstance)
                .map(FieldInstruction.class::cast).filter(i->i.opcode()==Opcode.GETFIELD &&
                    i.owner().asInternalName().equals(SPACE)).limit(8).toList();
            if(fields.size()!=8 || !fields.get(0).type().equalsString("I") || !fields.get(1).type().equalsString("F")
                    || !fields.get(2).type().equalsString("I"))throw new IllegalStateException("Unknown grid axes");
            for(int i=3;i<8;i++)if(!fields.get(i).name().equals(fields.get(i%4==3?1:i%4).name()))
                throw new IllegalStateException("Inconsistent cell bounds");
            int pos=query?1:2,first=pos+3;
            builder.transformMethod(m,MethodTransform.transformingCode(new CodeTransform() {
                Label hit,done;
                int index,stores;
                public void atStart(CodeBuilder b) {
                    b.aload(pos).getfield(vec,"x",CD_float).aload(pos).getfield(vec,"y",CD_float)
                        .fload(pos+1).fload(pos+2)
                        .aload(0).getfield(owner,fields.get(0).name().stringValue(),CD_int)
                        .aload(0).getfield(owner,fields.get(2).name().stringValue(),CD_int)
                        .aload(0).getfield(owner,fields.get(1).name().stringValue(),CD_float);
                    if(add) {
                        b.invokestatic(HELPER,"add",MethodTypeDesc.ofDescriptor("(FFFFIIF)V"));
                        sites[0]++;
                    } else {
                        index=b.allocateLocal(TypeKind.INT);
                        b.iconst_0();
                        if(remove)b.pop().iconst_1();
                        b.invokestatic(HELPER,"lookup",MethodTypeDesc.ofDescriptor("(FFFFIIFZ)I")).istore(index);
                        if(!shadow) {
                            hit=b.newLabel();
                            done=b.newLabel();
                            b.iload(index).ifge(hit);
                        }
                    }
                }
                public void accept(CodeBuilder b,CodeElement e) {
                    b.with(e);
                    if(add || stores>=4 || !(e instanceof StoreInstruction s) || s.typeKind()!=TypeKind.INT)return;
                    if(s.slot()!=first+stores)throw new IllegalStateException("Unexpected grid locals");
                    if(++stores!=4)return;
                    sites[remove?1:2]++;
                    if(shadow) {
                        b.iload(index).iload(first).iload(first+1).iload(first+2).iload(first+3)
                            .invokestatic(HELPER,"check",MethodTypeDesc.ofDescriptor("(IIIII)V"));
                    } else {
                        b.goto_(done).labelBinding(hit);
                        int slot=first;
                        for(String bound:List.of("left","bottom","right","top"))
                            b.iload(index).invokestatic(HELPER,bound,MethodTypeDesc.of(CD_int,CD_int)).istore(slot++);
                        b.labelBinding(done);
                    }
                }
            }));
        }));
        if(!Arrays.equals(sites,new int[]{1,1,1}))throw new IllegalStateException("Incomplete grid coverage");
        return result;
    }
}
