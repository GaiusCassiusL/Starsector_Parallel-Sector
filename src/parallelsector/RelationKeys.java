package parallelsector;

import java.util.*;
import java.util.concurrent.atomic.LongAdder;

/** Bounded cache of immutable text only. The game still reads its live map every time. */
public final class RelationKeys {
    static volatile boolean enabled;
    static boolean validate;
    private static int size=4096;
    private static final class Table {
        final String[] first=new String[size],second=new String[size],texts=new String[size];
    }
    private static final ThreadLocal<Table> LOCAL=ThreadLocal.withInitial(Table::new);
    private static final LongAdder hits=new LongAdder(),checks=new LongAdder(),failures=new LongAdder();

    static void configure(String mode) {
        size=Topology.adaptive?32768:4096;
        enabled=!mode.equals("off");
        validate=mode.equals("validate");
        if(validate) Runtime.getRuntime().addShutdownHook(new Thread(()->Agent.log(
            "Relation keys checked="+checks.sum()+" hits="+hits.sum()+" mismatches="+failures.sum()),
            "PS relation statistics"));
    }

    public static String lookup(Map<?,?> map,String a,String b) {
        if(!enabled || map==null || (map.getClass()!=HashMap.class && map.getClass()!=LinkedHashMap.class)
                || a.length()>128 || b.length()>128) return null;
        int h=31*a.hashCode()+b.hashCode();
        int i=(h^(h>>>16)) & (size-1);
        Table keys=LOCAL.get();
        String first=keys.first[i];
        if(a.equals(first) && b.equals(keys.second[i])) {
            if(validate) hits.increment();
            return keys.texts[i];
        }
        String text=a+"_"+b;
        keys.first[i]=a;
        keys.second[i]=b;
        keys.texts[i]=text;
        return text;
    }

    public static String check(String original,Map<?,?> map,String a,String b) {
        String proposed=lookup(map,a,b);
        if(proposed!=null) {
            checks.increment();
            if(!original.equals(proposed)) {
                failures.increment();
                enabled=false;
                Agent.log("Relation key mismatch. Original retained, cache disabled.");
            }
        }
        return original;
    }
}
