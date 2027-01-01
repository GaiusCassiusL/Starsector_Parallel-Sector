package parallelsector;

import java.util.*;
import java.util.concurrent.atomic.LongAdder;

/** Compare the result of reusing a private snapshot with the original result.
 * Never call a commodity getter twice, even in validation. */
public final class MarketLists {
    static boolean enabled,validate;
    private static final LongAdder lists=new LongAdder(),items=new LongAdder(),failures=new LongAdder();
    static void configure(String mode) {
        enabled=!mode.equals("off");
        validate=mode.equals("validate");
        if(validate) Runtime.getRuntime().addShutdownHook(new Thread(() ->
            Agent.log("Market lists validated="+lists.sum()+" items="+items.sum()+" mismatches="+failures.sum()),
            "PS market lists"));
    }
    public static void compare(List<?> original,List<?> candidate) {
        int n=original.size();
        boolean same=n==candidate.size();
        if(same) for(int i=0;i<n;i++) if(original.get(i)!=candidate.get(i)) {same=false;break;}
        if(!same) {
            failures.increment();
            if(failures.sum()==1)Agent.log("Market list mismatch. Original retained.");
        }
        lists.increment();
        items.add(n);
    }
}
