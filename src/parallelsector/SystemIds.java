package parallelsector;

import java.util.Locale;
import java.util.concurrent.atomic.LongAdder;

/** Per-thread memoization for StarSystem.getId's lowercase conversion. */
public final class SystemIds {
    static volatile boolean enabled;
    private static boolean validate;
    private static final int SIZE=2048;
    private static final class Table {
        final String[] inputs=new String[SIZE],results=new String[SIZE];
        final Locale[] locales=new Locale[SIZE];
    }
    private static final ThreadLocal<Table> LOCAL=ThreadLocal.withInitial(Table::new);
    private static final LongAdder checked=new LongAdder(),hits=new LongAdder(),failures=new LongAdder();

    static void configure(String mode) {
        enabled=!mode.equals("off");
        validate=mode.equals("validate");
        if(validate) Runtime.getRuntime().addShutdownHook(new Thread(()->Agent.log(
            "System IDs checked="+checked.sum()+" hits="+hits.sum()+" mismatches="+failures.sum()),
            "PS system ID statistics"));
    }
    public static String lower(String input) {
        if(!enabled || input.length()>256) return input.toLowerCase();
        Locale locale=Locale.getDefault();
        Table table=LOCAL.get();
        int h=input.hashCode();
        // Spread consecutive numeric suffixes across the high eleven product bits.
        int slot=(h*0x9e3779b9)>>>21;
        String saved=table.results[slot];
        if(table.inputs[slot]!=input || table.locales[slot]!=locale) {
            String result=input.toLowerCase(locale);
            table.inputs[slot]=input;
            table.locales[slot]=locale;
            table.results[slot]=result;
            return result;
        }
        // Preserve the JDK's unchanged-input reference and fresh result when
        // casing changed. Only immutable character storage is shared on a hit.
        String proposed=saved==input ? input : new String(saved);
        if(!validate)return proposed;
        hits.increment();
        String original=input.toLowerCase(locale);
        checked.increment();
        if(!proposed.equals(original) || (proposed==input)!=(original==input)) {
            enabled=false;
            failures.increment();
            Agent.log("System ID mismatch. Original retained, ID cache disabled.");
        }
        return original;
    }
}
