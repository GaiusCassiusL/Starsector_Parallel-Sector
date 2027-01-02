package parallelsector;

import java.util.*;
import java.util.concurrent.atomic.LongAdder;

/**
 * Private builder for RC10 G$o, which only calls Set.addAll followed by iterator.
 * Each iterator owns its snapshot. No grid or entity reference goes into a worker.
 */
public final class CandidateSet extends AbstractSet<Object> {
    static volatile boolean enabled;
    private static boolean validate;
    private static final LongAdder compared=new LongAdder(), failures=new LongAdder(), delegated=new LongAdder();
    private static final ClassValue<Boolean> IDENTITY=new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) {
            try {
                return c.getMethod("equals",Object.class).getDeclaringClass()==Object.class &&
                    c.getMethod("hashCode").getDeclaringClass()==Object.class;
            } catch (ReflectiveOperationException | SecurityException | LinkageError e) { return false; }
        }
    };
    static void configure(String mode) {
        enabled=!mode.equals("off");
        validate=mode.equals("validate");
        if (validate) Runtime.getRuntime().addShutdownHook(new Thread(() ->
            Agent.log("Grid queries validated="+compared.sum()+" custom equality fallback="+delegated.sum()
                +" mismatches="+failures.sum()),"PS grid statistics"));
    }

    // Integer indices only. A table is checked out until iteration starts so
    // nested query constructors cannot overwrite one another's indices.
    private static final ThreadLocal<int[]> TABLE=new ThreadLocal<>();
    private int[] slots;
    private Object[] order;
    private int count,tag;
    private Class<?> lastIdentity;
    private boolean standard=!enabled;
    private LinkedHashSet<Object> reference=standard || validate ? new LinkedHashSet<>() : null;

    @Override public int size() { return standard ? reference.size() : count; }
    private void fallback() {
        if (reference==null) {
            reference=new LinkedHashSet<>();
            for (int i=0;i<count;i++) reference.add(order[i]);
        }
        standard=true;
        order=null;
        release();
        if (validate) delegated.increment();
    }
    private void release() {
        if (slots!=null) {
            if (slots.length<=16385) TABLE.set(slots);
            slots=null;
        }
    }
    private void index() {
        if (slots==null) {
            slots=TABLE.get();
            if (slots!=null) {
                TABLE.set(null);
            } else slots=new int[33];
        } else slots=new int[(slots.length-1)*2+1];
        // The last word holds the generation. The low bits in each bucket hold
        // the insertion index. Never clear a large prior query for each small one.
        int size=slots.length-1,mask=size-1;
        tag=slots[size]+size;
        if(tag==0) {Arrays.fill(slots,0);tag=size;}
        slots[size]=tag;
        for (int i=0;i<count;i++) {
            int hash=System.identityHashCode(order[i]);
            int p=(hash^(hash>>>16))&mask;
            while ((slots[p]&~mask)==tag) p=(p+1)&mask;
            slots[p]=tag|i;
        }
    }
    @Override public boolean add(Object item) {
        if (!standard && (item==null || item.getClass()!=lastIdentity)) {
            if(item==null || !IDENTITY.get(item.getClass()))fallback();
            else lastIdentity=item.getClass();
        }
        if (standard) return reference.add(item);
        if (validate) reference.add(item);
        int hash=System.identityHashCode(item);
        if (count<8) {
            for (int i=0;i<count;i++) if (order[i]==item) return false;
        } else {
            if (slots==null || count*2>=slots.length-1) index();
            int mask=slots.length-2, p=(hash^(hash>>>16))&mask;
            while ((slots[p]&~mask)==tag) {
                if (order[slots[p]&mask]==item) return false;
                p=(p+1)&mask;
            }
            slots[p]=tag|count;
        }
        if (order==null) order=new Object[8];
        else if (count==order.length) order=Arrays.copyOf(order,count*2);
        order[count++]=item;
        return true;
    }
    @Override public Iterator<Object> iterator() {
        release();
        if (standard) return reference.iterator();
        if (validate) {
            int i=0;
            boolean ok=reference.size()==count;
            if (ok) for (Object o:reference) if (o!=order[i++]) { ok=false; break; }
            if (!ok) {
                enabled=false;
                failures.increment();
                Agent.log("Grid iterator mismatch. Using LinkedHashSet.");
            }
            compared.increment();
            return reference.iterator();
        }
        if (count==0) return Collections.emptyIterator();
        return new Iterator<>() {
            int pos;
            public boolean hasNext() { return pos<count; }
            public Object next() {
                if (!hasNext()) throw new NoSuchElementException();
                return order[pos++];
            }
        };
    }
}
