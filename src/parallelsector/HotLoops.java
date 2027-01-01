package parallelsector;

import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.lang.constant.*;
import java.util.*;
import static java.lang.constant.ConstantDescs.*;

/** Specialize only the private concrete collections used by the pinned engine code. */
public final class HotLoops {
    static final String MEMORY=Hooks.ROOT+"campaign/rules/Memory",VARIANT=Hooks.ROOT+"loading/specs/HullVariantSpec";
    static final ClassDesc HELPER=ClassDesc.of("parallelsector.HotLoops");
    static boolean enabled;
    static void configure(boolean on) {enabled=on;}

    private static final Object ABSENT=new Object();
    public static String stringValue(LinkedHashMap<String,Object> data,String key) {
        if(data.getClass()!=LinkedHashMap.class)
            return data.containsKey(key) ? data.get(key).toString() : null;
        Object value=data.getOrDefault(key,ABSENT);
        return value==ABSENT ? null : value.toString();
    }
    public static ArrayList<?> mods(LinkedHashSet<?> set) {
        return set!=null && set.getClass()==LinkedHashSet.class && set.size()<=4096
            ? new ArrayList<>(set.size()) : new ArrayList<>();
    }

    static byte[] memory(ClassFile cf,ClassModel model) {
        int[] sites={0};
        var map=ClassDesc.of("java.util.LinkedHashMap");
        var owner=model.thisClass().asSymbol();
        var result=cf.transformClass(model,(builder,element)->{
            if(element instanceof MethodModel m && m.methodName().equalsString("getString") &&
                    m.methodType().equalsString("(Ljava/lang/String;)Ljava/lang/String;")) {
                sites[0]++;
                builder.transformMethod(m,(mb,me)->{
                    if(me instanceof CodeModel)mb.withCode(b->b.aload(0).getfield(owner,"data",map).aload(1)
                        .invokestatic(HELPER,"stringValue",MethodTypeDesc.of(CD_String,map,CD_String)).areturn());
                    else mb.with(me);
                });
            } else builder.with(element);
        });
        if(sites[0]!=1) throw new IllegalStateException("Unexpected memory access");
        return result;
    }

    static byte[] variant(ClassFile cf,ClassModel model) {
        int[] sites={0,0,0};
        var set=ClassDesc.of("java.util.LinkedHashSet");
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("getAllMods") && m.methodType().equalsString("()Ljava/util/List;"),
            (b,e)->{
                if(e instanceof NewObjectInstruction n && n.className().asInternalName().equals("java/util/ArrayList")) {
                    sites[0]++;
                } else if(sites[0]==1 && sites[2]==0 && e instanceof Instruction i && i.opcode()==Opcode.DUP) {
                    sites[1]++;
                } else if(e instanceof InvokeInstruction i && i.owner().asInternalName().equals("java/util/ArrayList")
                        && i.name().equalsString("<init>") && i.type().equalsString("()V")) {
                    sites[2]++;
                    b.aload(0).getfield(model.thisClass().asSymbol(),"hullMods",set)
                        .invokestatic(HELPER,"mods",MethodTypeDesc.of(ClassDesc.of("java.util.ArrayList"),set));
                } else b.with(e);
            }));
        if(!Arrays.equals(sites,new int[]{1,1,1}))throw new IllegalStateException("Unexpected hull mod loop");
        return result;
    }
}
