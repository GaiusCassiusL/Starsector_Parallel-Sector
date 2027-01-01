package parallelsector;

import java.util.*;
import java.util.concurrent.atomic.LongAdder;

/** Cache immutable string comparisons, never systems, indices of matches, or list results. */
public final class SystemNames {
    static volatile boolean enabled;
    private static boolean validate;
    private static final LongAdder checked=new LongAdder(),mismatches=new LongAdder(),hits=new LongAdder();
    private static final ThreadLocal<Directory> LOCAL=ThreadLocal.withInitial(Directory::new);

    private static final class Directory {
        final Cache[] all=new Cache[16];
        final String[] pending=new String[64];
        int cursor;
        long clock;
    }

    public static final class Cache {
        final String query,lower;
        final Locale locale;
        final String[] names=new String[2048];
        final boolean[] results=new boolean[2048];
        long last;
        Cache(String query,Locale locale,long now) {
            last=now;
            this.query=query;
            this.locale=locale;
            lower=query.toLowerCase(locale);
        }
    }
    static void configure(String mode) {
        enabled=!mode.equals("off");
        validate=mode.equals("validate");
        if (validate) Runtime.getRuntime().addShutdownHook(new Thread(() ->
            Agent.log("System names validated="+checked.sum()+" hits="+hits.sum()+" mismatches="+mismatches.sum()),
            "PS system name statistics"));
    }

    // Only repeated requests can evict entries. A nested lookup cannot change the
    // query or the locale of an in-progress scan. Position is a JVM local.
    public static Cache begin(String query) {
        if (!enabled || query==null || query.length()>256) return null;
        try {
            Directory d=LOCAL.get();
            Cache[] all=d.all;
            Locale locale=Locale.getDefault();
            int oldest=0;
            long now=++d.clock;
            for(int i=0;i<all.length;i++) {
                Cache c=all[i];
                if(c==null || c.locale!=locale) return all[i]=new Cache(query,locale,now);
                if(query.equals(c.query)) {c.last=now;return c;}
                if(c.last<all[oldest].last)oldest=i;
            }
            // Only scan on a directory miss. A colliding hash must not
            // permanently exclude two frequently repeated requests.
            for(int slot=0;slot<d.pending.length;slot++) if(query.equals(d.pending[slot])) {
                d.pending[slot]=null;
                return all[oldest]=new Cache(query,locale,now);
            }
            d.pending[d.cursor++ & 63]=query;
        } catch (RuntimeException | LinkageError e) {
            enabled=false;
            Agent.log("System name cache disabled: "+e);
        }
        return null;
    }

    public static boolean match(String query,String name,Cache c,int index) {
        Locale locale=Locale.getDefault();
        if(c==null || c.locale!=locale || index<0 || index>=2048 || name.length()>256)
            return original(query,name,locale);
        boolean result;
        if(name==c.names[index]) {
            result=c.results[index];
            if(!validate)return result;
            hits.increment();
        } else {
            result=c.lower.equals(name.toLowerCase(locale));
            c.names[index]=name;
            c.results[index]=result;
            if(!validate)return result;
        }
        boolean expected=original(query,name,locale);
        checked.increment();
        if(result!=expected) {
            mismatches.increment();
            enabled=false;
            Agent.log("System name mismatch. Original retained, cache disabled.");
        }
        return expected;
    }
    private static boolean original(String query,String name,Locale locale) {
        String key=name.toLowerCase(locale);
        return query.toLowerCase(locale).equals(key);
    }
}
