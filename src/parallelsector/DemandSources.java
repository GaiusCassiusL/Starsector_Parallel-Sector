package parallelsector;

import java.lang.invoke.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.atomic.LongAdder;

/** Only used directly as the argument to a private LinkedHashSet.addAll in
 * the verified event scanner. Never changes the public getSources() method. */
public final class DemandSources {
    static final String BASE="com/fs/starfarer/api/combat/MutableStat";
    static final String TEMP=BASE+"WithTempMods";
    static final String DATA="data/kaysaar/aotd/tot/scripts/commoditydata/AoTDAdditionalProdData";
    static volatile boolean enabled,baseKnown,tempKnown;
    static volatile WeakReference<ClassLoader> verified=new WeakReference<>(null);
    static boolean validate,direct;
    private static final LongAdder fastReads=new LongAdder();
    private static final class Fields {
        // getFlatMods() on the pinned superclass lazily creates a LinkedHashMap.
        // Always invoke the original getter when it has not yet been created.
        static final VarHandle FLAT=bind();
        static VarHandle bind() {
            try {
                Class<?> c=Class.forName(BASE.replace('/','.'),false,DemandSources.class.getClassLoader());
                return MethodHandles.privateLookupIn(c,MethodHandles.lookup()).findVarHandle(c,"flatMods",LinkedHashMap.class);
            } catch(ReflectiveOperationException | LinkageError | RuntimeException ex) {return null;}
        }
    }
    private static final LongAdder checked=new LongAdder(),empty=new LongAdder(),keys=new LongAdder(),
        fallback=new LongAdder(),mismatches=new LongAdder();
    private static final ClassValue<MethodHandle> GET=new ClassValue<>() {
        protected MethodHandle computeValue(Class<?> type) {
            try {
                // Resolve exactly the invokespecial in the pinned getSources.
                // getFlatMods invoked virtually may return a mod-specific view.
                var parent=type.getSuperclass();
                if (!parent.getName().equals(TEMP.replace('/','.')) ||
                    parent.getClassLoader()!=DemandSources.class.getClassLoader() ||
                    !parent.getSuperclass().getName().equals(BASE.replace('/','.')))
                    throw new IllegalStateException("Unexpected additional production hierarchy");
                return MethodHandles.privateLookupIn(type,MethodHandles.lookup())
                    .findSpecial(parent,"getFlatMods",MethodType.methodType(HashMap.class),type)
                    .asType(MethodType.methodType(HashMap.class,Object.class));
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }
    };
    private static final class Scan {
        final LongAdder calls=new LongAdder(), nanos=new LongAdder();
        final java.util.concurrent.atomic.LongAccumulator max=new java.util.concurrent.atomic.LongAccumulator(Long::max,0);
    }
    private static final Map<String,Scan> scans=new java.util.concurrent.ConcurrentHashMap<>();
    public static void recordScan(Object event,long start) {
        long delta=System.nanoTime()-start;
        var scan=scans.computeIfAbsent(event.getClass().getName(),k->new Scan());
        scan.calls.increment();
        scan.nanos.add(delta);
        scan.max.accumulate(delta);
    }
    static void configure(String mode) {
        enabled=!mode.equals("off");
        validate=mode.equals("validate");
        if (validate) Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if(direct) Agent.log("Direct market reads="+fastReads.sum());
            scans.forEach((name,s)->Agent.log("Demand scan "+name+" calls="+s.calls.sum()+
                " totalNs="+s.nanos.sum()+" maxNs="+s.max.get()));
            Agent.log("Demand sources validated="+checked.sum()+" empty="+empty.sum()+" keys="+keys.sum()+
                " fallback="+fallback.sum()+" mismatches="+mismatches.sum());
        },"PS demand source statistics"));
    }

    // A nonempty list still gets the original snapshot. Even a modded key
    // with side effects on hashCode cannot mutate a live view mid-iteration.
    public static boolean isEmpty(Object data) {
        var map=verifiedMap(data);
        return map!=null && map.isEmpty();
    }
    public static Collection<?> view(Object data) {
        var map=verifiedMap(data);
        return map==null ? null : map.keySet();
    }
    private static HashMap<?,?> verifiedMap(Object data) {
        if (!enabled || data==null) return null;
        try {
            Class<?> type=data.getClass();
            if (baseKnown && tempKnown && type.getClassLoader()==verified.get()
                    && type.getName().equals("data.kaysaar.aotd.tot.scripts.commoditydata.AoTDAdditionalProdData")) {
                if(direct && Fields.FLAT!=null) {
                    var current=(LinkedHashMap<?,?>)Fields.FLAT.get(data);
                    if(current!=null && current.getClass()==LinkedHashMap.class) {
                        if(validate) fastReads.increment();
                        return current;
                    }
                }
                var map=(HashMap<?,?>)GET.get(type).invokeExact(data);
                if (map.getClass()==LinkedHashMap.class) return map;
            }
            if (validate) fallback.increment();
        } catch (Throwable e) {
            enabled=false;
            Agent.log("Demand source reuse disabled: "+e);
        }
        return null;
    }
    public static List<?> check(Object data,List<?> original) {
        Collection<?> candidate=view(data);
        if (candidate==null) return original;
        try {
            int n=0;
            boolean ok=candidate.size()==original.size();
            if (ok) for (Object k:candidate) if (original.get(n++)!=k) {ok=false;break;}
            if (!ok) {
                mismatches.increment();
                enabled=false;
                Agent.log("Demand source mismatch. Original retained, module disabled.");
            }
            checked.increment();
            if (n==0) empty.increment();
            keys.add(n);
        } catch (Throwable e) {
            enabled=false;
            Agent.log("Demand source validation disabled: "+e);
        }
        return original;
    }
}
