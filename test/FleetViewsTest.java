import java.lang.invoke.*;
import java.util.*;
import parallelsector.FleetSelection;
import com.fs.starfarer.api.campaign.*;

public class FleetViewsTest {
    static final ArrayList<Object> held=new ArrayList<>();
    static boolean shadow;
    static void check(StarSystemAPI location,boolean expectHit) {
        var selector=new FleetSelection(0);
        var cached=selector.lookup(location);
        var actual=location.getFleets();
        if (!shadow && (cached!=null)!=expectHit) throw new AssertionError("view hit expected="+expectHit);
        if (cached==null) cached=selector.observe(actual);
        if (!cached.equals(actual)) throw new AssertionError("different members");
        held.add(cached); // prevent weak references clearing during this test
        selector.addAll(cached);
        if (selector.size()!=actual.size() || (!actual.isEmpty() && selector.get(0)!=actual.toArray()[0]))
            throw new AssertionError("incorrect current selection");
    }
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Throwable {
        shadow=args[0].equals("validate");
        AnglesTest.initialize();
        var type=Class.forName("com.fs.starfarer.campaign.StarSystem");
        var base=Class.forName("com.fs.starfarer.campaign.BaseLocation");
        var repo=Class.forName("com.fs.util.container.repo.ObjectRepository");
        var objects=MethodHandles.privateLookupIn(base,MethodHandles.lookup()).findVarHandle(base,"objects",repo);
        var location=(StarSystemAPI)ModTest.allocate(type);
        var instance=repo.getConstructor().newInstance();
        objects.set(location,instance);
        check(location,false);
        check(location,true);
        var list=(List<Object>)repo.getMethod("getList",Class.class).invoke(instance,CampaignFleetAPI.class);
        list.add("first");
        check(location,true);
        list.add("last");
        list.remove(0);
        check(location,true);
        repo.getMethod("clear").invoke(instance);
        check(location,false);
        check(location,true);
        objects.set(location,repo.getConstructor().newInstance());
        check(location,false);
        check(location,true);
        var resolve=MethodHandles.privateLookupIn(repo,MethodHandles.lookup())
            .findVirtual(repo,"readResolve",MethodType.methodType(Object.class));
        resolve.invoke(instance);
        check(location,false);
        var customRepo=repo.getConstructor().newInstance();
        var lists=MethodHandles.privateLookupIn(repo,MethodHandles.lookup()).findVarHandle(repo,"lists",Map.class);
        var wrapped=new ModTest.Custom();
        wrapped.add("custom");
        ((Map<Object,Object>)lists.get(customRepo)).put(CampaignFleetAPI.class,wrapped);
        objects.set(location,customRepo);
        for(int i=0;i<2;i++) {
            var selector=new FleetSelection(0);
            if(selector.lookup(location)!=null) throw new AssertionError("Custom backing cached");
            selector.addAll(selector.observe(location.getFleets()));
            if(!"custom".equals(selector.get(0)) || wrapped.copies!=i+1)throw new AssertionError("Custom backing read");
        }
        if(new FleetSelection(0).lookup(new Object())!=null) throw new AssertionError("non-engine location");
        System.out.println("Live fleet views OK: initial, mutation, clear, replacement, readResolve");
    }
}
