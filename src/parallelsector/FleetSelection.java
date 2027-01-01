package parallelsector;

import java.util.*;
import java.util.concurrent.atomic.LongAdder;

/**
 * Replacement for the method-local concatenation inside one pinned Roider
 * dispatch. Only size, empty, addAll and get(index or 0) are reachable.
 * Only the pinned repository path can supply a trusted live view.
 */
public final class FleetSelection extends AbstractList<Object> {
    static volatile boolean enabled;
    private static boolean validate;
    private static final LongAdder checked=new LongAdder(), failures=new LongAdder(), locations=new LongAdder();
    private List<?> fromRepository;
    private final ArrayList<Object> original;
    private final int wanted;
    private final FleetViews views;
    private int total;
    private Object first,selected;

    static void configure(String mode) {
        enabled=!mode.equals("off");
        validate=mode.equals("validate");
        if (validate) Runtime.getRuntime().addShutdownHook(new Thread(() ->
            Agent.log("Fleet selections validated="+checked.sum()+" lists="+locations.sum()+
                " mismatches="+failures.sum()),"PS fleet selection statistics"));
    }
    public FleetSelection(int index) {
        wanted=index;
        views=FleetViews.enabled ? new FleetViews() : null;
        original=validate || !enabled ? new ArrayList<>() : null;
    }
    public List<?> lookup(Object location) {
        return fromRepository=views==null?null:views.lookup(location);
    }
    public List<?> observe(List<?> original) {
        if(views!=null) views.observe(original);
        return original;
    }
    @Override public boolean addAll(Collection<?> items) {
        boolean trusted=fromRepository!=null && items==fromRepository;
        fromRepository=null;
        if (original!=null && !enabled) return original.addAll(items);
        int offset=wanted-total;
        int n;
        // An unmodifiable, random-access wrapper may delegate get() to a mod.
        // Only exact ArrayLists or views supplied by our verified repository
        // lookup have ordinary indexed reads. All other lists get one toArray.
        if (items.getClass()==ArrayList.class || trusted) {
            List<?> list=(List<?>)items;
            n=list.size();
            if (n!=0) {
                if (total==0) first=list.get(0);
                if (offset>=0 && offset<n) selected=total==0 && offset==0 ? first : list.get(offset);
            }
            if (original!=null) original.addAll(items);
        } else {
            // Match ArrayList.addAll's toArray call exactly for exotic lists.
            Object[] copy=items.toArray();
            n=copy.length;
            if (n!=0) {
                if (total==0) first=copy[0];
                if (offset>=0 && offset<n) selected=copy[offset];
            }
            if (original!=null) Collections.addAll(original,copy);
        }
        total+=n;
        if (validate) locations.increment();
        return n!=0;
    }
    private void mismatch() {
        enabled=false;
        failures.increment();
        Agent.log("Fleet selection mismatch. Original retained, selector disabled.");
    }
    @Override public int size() {
        if (original==null) return total;
        if (enabled && original.size()!=total) mismatch();
        return original.size();
    }
    @Override public Object get(int index) {
        Objects.checkIndex(index,size());
        Object choice=index==0 ? first : selected;
        if (original!=null) {
            Object actual=original.get(index);
            if (enabled) {
                if (actual!=choice || index!=0 && index!=wanted) mismatch();
                checked.increment();
            }
            return actual;
        }
        if (index!=0 && index!=wanted) throw new IndexOutOfBoundsException("Unexpected selector index");
        return choice;
    }
}
