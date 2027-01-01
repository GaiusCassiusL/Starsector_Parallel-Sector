import java.lang.invoke.*;
import java.util.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;

public class MarketTest {
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Throwable {
        AnglesTest.initialize();
        var type=Class.forName("com.fs.starfarer.campaign.econ.Market");
        var product=Class.forName("com.fs.starfarer.campaign.econ.CommodityOnMarket");
        var market=(MarketAPI)ModTest.allocate(type);
        var specs=Class.forName("com.fs.starfarer.loading.SpecStore");
        var lookup=MethodHandles.privateLookupIn(specs,MethodHandles.lookup());
        var read=lookup.findStatic(specs,"new",MethodType.methodType(Map.class,Class.class));
        Map<String,Object> registry=(Map<String,Object>)read.invokeExact(Class.forName("com.fs.starfarer.loading.F"));
        var field=MethodHandles.privateLookupIn(type,MethodHandles.lookup()).findVarHandle(type,"commodityMap",Map.class);
        var calls=new ArrayList<Object>();
        var source=new HashMap<String,Object>() {
            @Override public Object get(Object id) {
                calls.add(id);
                if(calls.size()==1) registry.clear(); // must still finish the original snapshot
                return super.get(id);
            }
        };
        field.set(market,source);
        for(int n:new int[]{0,1,2,10,11,89,137,223,0,5}) {
            registry.clear();
            source.clear();
            calls.clear();
            var expected=new ArrayList<>();
            for(int i=0;i<n;i++) {
                String id="key"+((i*331)%257);
                Object obj=ModTest.allocate(product);
                expected.add(obj);
                source.put(id,obj);
                registry.put(id,null);
            }
            var keys=new ArrayList<>(registry.keySet());
            var result=market.getAllCommodities();
            if(result.getClass()!=ArrayList.class || result.size()!=n || !calls.equals(keys))
                throw new AssertionError("lookup count or order");
            for(int i=0;i<n;i++) if(result.get(i)!=expected.get(i))throw new AssertionError("identity");
            result.add(null);
            result.clear();
        }
        System.out.println("Market snapshot OK");
    }
}
