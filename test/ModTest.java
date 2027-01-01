import java.lang.invoke.*;
import java.net.*;
import java.util.*;
import java.nio.file.*;
import parallelsector.*;

public class ModTest {
    static final class Custom extends ArrayList<Object> {
        int copies;
        @Override public Object get(int index) {throw new AssertionError("unexpected indexed access");}
        @Override public Object[] toArray() {copies++;return super.toArray();}
    }
    static void wrappedLists() {
        for(int wanted:new int[]{0,1,7}) {
            var src=new Custom();
            Object head=new Object(),tail=new Object();
            src.add(head);src.add(tail);
            var selector=new FleetSelection(wanted);
            List<?> wrapper=Collections.unmodifiableList(src);
            selector.lookup(new Object());
            selector.addAll(selector.observe(wrapper));
            if(src.copies!=1 || selector.size()!=2 || selector.get(wanted==1?1:0)!=(wanted==1?tail:head))
                throw new AssertionError("Wrapped list semantics");
        }
        System.out.println("Wrapped list OK");
    }
    static Object allocate(Class<?> type) throws Exception {
        var unsafe=Class.forName("sun.misc.Unsafe");
        var field=unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return unsafe.getMethod("allocateInstance",Class.class).invoke(field.get(null),type);
    }
    static void fleets() {
        var random=new Random(48129);
        long entries=0;
        for (int trial=0;trial<8000;trial++) {
            int wanted=random.nextInt(150);
            var compact=new FleetSelection(wanted);
            var full=new ArrayList<Object>();
            for (int i=random.nextInt(50);i>0;i--) {
                List<Object> list=new ArrayList<>();
                for (int n=random.nextInt(7);n>0;n--)
                    list.add(random.nextBoolean() ? new Object() : null);
                list=switch (random.nextInt(4)) {
                    case 0 -> Collections.unmodifiableList(list);
                    case 1 -> new LinkedList<>(list);
                    case 2 -> Arrays.asList(list.toArray());
                    default -> list;
                };
                entries+=list.size();
                if (compact.addAll(list)!=full.addAll(list)) throw new AssertionError("addAll");
            }
            if(compact.size()!=full.size() || compact.isEmpty()!=full.isEmpty())throw new AssertionError("size");
            int actual=wanted<full.size()?wanted:0;
            if (!full.isEmpty() && compact.get(actual)!=full.get(actual)) throw new AssertionError("index "+actual);
        }
        System.out.println("Fleet oracle OK: 8000 selections over "+entries+" inputs");
    }
    public static void main(String[] args) throws Throwable {
        wrappedLists();
        fleets();
        var paths=Arrays.stream(args).map(p->{
            try {return Path.of(p).toUri().toURL();} catch(Exception e) {throw new IllegalArgumentException(e);}
        }).toArray(URL[]::new);
        try (var loader=new URLClassLoader(paths,ModTest.class.getClassLoader())) {
            for (String n:List.of("roiderUnion.hullmods.PhasenetTowScriptAdder",
                    "data.kaysaar.aotd.tot.events.AoTDTradeDemandEvent")) {
                var target=Class.forName(n,false,loader);
                System.out.println("Mod entry "+n+" methods="+target.getDeclaredMethods().length);
            }
            Class<?> type=Class.forName("data.kaysaar.aotd.tot.scripts.commoditydata.AoTDAdditionalProdData",false,loader);
            var receiver=allocate(type);
            var parent=type.getSuperclass().getSuperclass();
            var access=MethodHandles.privateLookupIn(parent,MethodHandles.lookup())
                .findVarHandle(parent,"flatMods",LinkedHashMap.class);
            var original=MethodHandles.publicLookup().findVirtual(type,"getSources",MethodType.methodType(List.class)).bindTo(receiver);
            var rnd=new Random(87651);
            long references=0;
            for(int iteration=0;iteration<10000;iteration++) {
                LinkedHashMap<String,Object> entries=new LinkedHashMap<>();
                if (iteration%5!=0) for (int n=rnd.nextInt(40);n>0;n--) {
                    entries.put("source"+rnd.nextInt(17),null);
                    if (n==3) entries.put(null,null);
                }
                access.set(receiver,iteration%10==0 ? null : entries);
                List<?> expected=(List<?>)original.invokeExact();
                if (DemandSources.isEmpty(receiver)!=expected.isEmpty())throw new AssertionError("empty shortcut");
                Collection<?> actual=DemandSources.view(receiver);
                if (actual==null || actual.size()!=expected.size()) throw new AssertionError("Missing source view");
                int i=0;
                for (Object value:actual) if(value!=expected.get(i++))throw new AssertionError("ordered sources");
                if(DemandSources.check(receiver,expected)!=expected)throw new AssertionError("original list lost");
                references+=i;
            }
            if (DemandSources.view(new Object())!=null || DemandSources.view(null)!=null)
                throw new AssertionError("source failover");
            System.out.println("Demand oracle OK: 10000 maps, ordered keys="+references);
        }
    }
}
