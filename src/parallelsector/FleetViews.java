package parallelsector;

import java.lang.invoke.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.atomic.*;

/**
 * Only for Roider's private ordered fleet selection. A view is the exact
 * original unmodifiable wrapper backed by the live repository list.
 * ObjectRepository replaces its class-list map on readResolve and empties
 * the map on clear. Both transitions invalidate all cached views.
 */
public final class FleetViews {
    static final String REPO="com/fs/util/container/repo/ObjectRepository";
    static final String BASE="com/fs/starfarer/campaign/BaseLocation";
    static final String SYSTEM="com/fs/starfarer/campaign/StarSystem";
    static volatile boolean enabled,repositoryHook,knownBase,knownSystem;
    static boolean validate;
    private static final LongAdder checked=new LongAdder(), hits=new LongAdder(),
        misses=new LongAdder(),failures=new LongAdder();
    private static final AtomicLong changes=new AtomicLong();
    private static final ThreadLocal<Slots> LOCAL=ThreadLocal.withInitial(Slots::new);
    private static final Class<?> VIEW=Collections.unmodifiableList(new ArrayList<>()).getClass();
    private static volatile Access binding;
    private record Access(Class<?> system,Class<?> repository,MethodHandle getObjects,MethodHandle fleets) {}
    private static final class Slots {
        Entry[] values=new Entry[128];
    }
    private static final class Entry {
        final WeakReference<Object> repository;
        final WeakReference<List<?>> view;
        final long version;
        Entry(Object repo,List<?> values,long version) {
            this.repository=new WeakReference<>(repo);
            this.view=new WeakReference<>(values);
            this.version=version;
        }
    }
    private final Slots slots;
    private int position=-1;
    private List<?> expected;
    private Object currentRepo;
    private long version;

    FleetViews() { slots=LOCAL.get(); }

    static void configure(String mode) {
        enabled=!mode.equals("off");
        validate=mode.equals("validate");
        if(validate) Runtime.getRuntime().addShutdownHook(new Thread(() ->
            Agent.log("Roider views checked="+checked.sum()+" hits="+hits.sum()+" misses="+misses.sum()+
                " invalidations="+changes.get()+" mismatches="+failures.sum()),"PS fleet view statistics"));
    }

    // Called only from the two pinned repository invalidation sites.
    public static void invalidate() {changes.incrementAndGet();}

    private static Access resolve() throws ReflectiveOperationException {
        var loader=FleetViews.class.getClassLoader();
        var base=Class.forName(BASE.replace('/','.'),false,loader);
        var system=Class.forName(SYSTEM.replace('/','.'),false,loader);
        var repo=Class.forName(REPO.replace('/','.'),false,loader);
        var get=MethodHandles.publicLookup().findVirtual(base,"getObjects",MethodType.methodType(repo));
        var fleet=Class.forName("com.fs.starfarer.api.campaign.CampaignFleetAPI",false,loader);
        var lists=MethodHandles.publicLookup().findVirtual(repo,"getList",MethodType.methodType(List.class,Class.class));
        var fleets=MethodHandles.insertArguments(lists,1,fleet).asType(MethodType.methodType(List.class,Object.class));
        return binding=new Access(system,repo,get.asType(MethodType.methodType(Object.class,Object.class)),fleets);
    }

    List<?> lookup(Object location) {
        currentRepo=null;
        expected=null;
        if (!enabled || !knownBase || !knownSystem || !repositoryHook || location==null || ++position>=8192)
            return null;
        try {
            var access=binding;
            if (access==null) access=resolve();
            if (location.getClass()!=access.system) return null;
            Object repo=(Object)access.getObjects.invokeExact(location);
            if(repo==null || repo.getClass()!=access.repository) return null;
            if (position>=slots.values.length) slots.values=Arrays.copyOf(slots.values,slots.values.length*2);
            var entry=slots.values[position];
            version=changes.get();
            if(entry!=null && entry.version==version && entry.repository.refersTo(repo)) {
                var list=entry.view.get();
                if(list!=null) {
                    if(!validate) return list;
                    hits.increment();
                    expected=list;
                    return null;
                }
            }
            if(validate) misses.increment();
            currentRepo=repo;
        } catch (Throwable e) {
            enabled=false;
            Agent.log("Fleet view lookup disabled: "+e);
        }
        return null;
    }

    void observe(List<?> actual) {
        if(!enabled) return;
        try {
            if (expected!=null) {
                boolean same=expected.size()==actual.size();
                if(same) for(int i=0;i<actual.size();i++) {
                    if(actual.get(i)!=expected.get(i)) {same=false;break;}
                }
                checked.increment();
                if(!same) {
                    enabled=false;
                    failures.increment();
                    Agent.log("Roider fleet view mismatch. Original retained, views disabled.");
                }
            } else if(currentRepo!=null && actual!=null && actual.getClass()==VIEW && version==changes.get()) {
                // Check the backing list once, on admission. Wrapper type alone is insufficient.
                List<?> backing=(List<?>)binding.fleets.invokeExact(currentRepo);
                if (backing!=null && backing.getClass()==ArrayList.class)
                    slots.values[position]=new Entry(currentRepo,actual,version);
            }
        } catch (Throwable e) {
            enabled=false;
            Agent.log("Fleet view observation disabled: "+e);
        } finally { currentRepo=null;expected=null; }
    }
}
