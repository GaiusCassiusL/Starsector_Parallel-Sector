package parallelsector;

import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.lang.constant.*;
import java.util.*;
import java.util.concurrent.atomic.LongAdder;
import static java.lang.constant.ConstantDescs.*;

/** Only the private locationToMarket index in the pinned location rebuild.
 * All market and location callbacks, clears and list identities remain live. */
public final class ReachIndex {
    static final String OWNER=Hooks.ROOT+"campaign/econ/reach/ReachEconomy";
    static final String LIST_MAP=Hooks.ROOT+"api/util/ListMap";
    static volatile boolean known,enabled;
    private static boolean validate;
    private static final LongAdder checks=new LongAdder(),failures=new LongAdder();

    static void configure() {
        if(!Topology.adaptive || !MarketLists.enabled || !SystemIds.enabled)return;
        enabled=true;
        validate=MarketLists.validate;
        if(validate)Runtime.getRuntime().addShutdownHook(new Thread(()->Agent.log(
            "Location index checked="+checks.sum()+" mismatches="+failures.sum()),"PS location index"));
    }

    // Exact ListMap extends LinkedHashMap, overrides get() but does not override
    // computeIfAbsent. The key is an immutable String. Always allocate a new
    // list on first insertion after clear, even if the prior list was empty.
    public static boolean append(Map<String,List<Object>> index,String key,Object item) {
        if(!enabled || !known || index==null || index.getClass()!=Types.map || item==null)return false;
        index.computeIfAbsent(key,k->new ArrayList<>(2)).add(item);
        return true;
    }
    private static class Types {
        static final Class<?> map=resolve(LIST_MAP),system=resolve(FleetViews.SYSTEM);
        static Class<?> resolve(String name) {
            try{return Class.forName(name.replace('/','.'),false,ReachIndex.class.getClassLoader());}
            catch(ClassNotFoundException | LinkageError ex){return null;}
        }
    }
    public static void prepareKey(Object system,Object index) {
        if(enabled && known && SystemIds.hooked && system!=null && system.getClass()==Types.system &&
                index!=null && index.getClass()==Types.map)SystemIds.privateKey();
    }
    public static int size(Map<?,?> index,String key) {
        if(!enabled || !known || index==null || index.getClass()!=Types.map)return -1;
        Object list=index.getOrDefault(key,null);
        return list==null?0:list.getClass()==ArrayList.class?((List<?>)list).size():-1;
    }
    public static void check(Map<?,?> index,String key,Object item,int before) {
        if(before<0 || item==null)return;
        checks.increment();
        Object list=index.getOrDefault(key,null);
        if(!(list instanceof List<?> group) || group.size()!=before+1 || group.get(before)!=item) {
            failures.increment();
            enabled=false;
            Agent.log("Location index mismatch. Original retained.");
        }
    }
    static byte[] hook(ClassFile cf,ClassModel model) {
        int[] sites={0,0};
        var helper=ClassDesc.of("parallelsector.ReachIndex");
        var map=ClassDesc.of("java.util.Map");
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("updateLocationMap") && m.methodType().equalsString("()V"),
            (b,e)->{
                if(e instanceof InvokeInstruction c) {
                    String owner=c.owner().asInternalName();
                    if(owner.equals(Hooks.ROOT+"api/campaign/LocationAPI") && c.name().equalsString("getId") &&
                            c.type().equalsString("()Ljava/lang/String;")) {
                        sites[0]++;
                        b.dup().aload(0).getfield(model.thisClass().asSymbol(),"locationToMarket",
                            ClassDesc.ofInternalName(LIST_MAP)).invokestatic(helper,"prepareKey",
                            MethodTypeDesc.of(CD_void,CD_Object,CD_Object));
                    }
                    if(owner.equals(LIST_MAP) && c.name().equalsString("add") &&
                            c.type().equalsString("(Ljava/lang/String;Ljava/lang/Object;)V")) {
                        sites[1]++;
                        int value=b.allocateLocal(TypeKind.REFERENCE),key=b.allocateLocal(TypeKind.REFERENCE),
                            index=b.allocateLocal(TypeKind.REFERENCE);
                        b.astore(value).astore(key).astore(index);
                        if(validate) {
                            int before=b.allocateLocal(TypeKind.INT);
                            b.aload(index).aload(key).invokestatic(helper,"size",
                                MethodTypeDesc.of(CD_int,map,CD_String)).istore(before)
                                .aload(index).aload(key).aload(value).with(e)
                                .aload(index).aload(key).aload(value).iload(before).invokestatic(helper,"check",
                                MethodTypeDesc.of(CD_void,map,CD_String,CD_Object,CD_int));
                        } else {
                            var done=b.newLabel();
                            b.aload(index).aload(key).aload(value).invokestatic(helper,"append",
                                MethodTypeDesc.of(CD_boolean,map,CD_String,CD_Object)).ifne(done)
                                .aload(index).aload(key).aload(value).with(e).labelBinding(done);
                        }
                        return;
                    }
                }
                b.with(e);
            }));
        if(sites[0]!=1 || sites[1]!=1)throw new IllegalStateException("Unexpected location index");
        return result;
    }
}
