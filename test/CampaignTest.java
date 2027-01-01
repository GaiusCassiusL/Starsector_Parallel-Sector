import java.lang.classfile.*;
import java.lang.constant.*;
import java.lang.invoke.*;
import java.lang.reflect.*;
import java.util.*;
import com.fs.starfarer.api.campaign.*;
import static java.lang.constant.ConstantDescs.*;

public class CampaignTest {
    static final String PKG="com.fs.starfarer.campaign.";
    static final List<String> calls=new ArrayList<>();
    public static SectorEntityToken first,second;
    public static Object light;

    static void relations() throws Exception {
        Class<?> manager=Class.forName(PKG+"FactionManager");
        Object instance=manager.getConstructor().newInstance();
        var method=manager.getMethod("getRelation",String.class,String.class);
        var field=manager.getDeclaredField("relations");
        field.setAccessible(true);
        if(method.invoke(instance,null,"a")!=null || method.invoke(instance,"b",null)!=null)
            throw new AssertionError("null handling");
        for(Map<String,Object> table:List.<Map<String,Object>>of(new HashMap<>(),new LinkedHashMap<>())) {
            field.set(instance,table);
            for(String id:List.of("a","Aa","BB","$","a_b","日本","a".repeat(129),"")) {
                Object x=method.invoke(instance,id,"target");
                if(table.get(id+"_target")!=x || table.get("target_"+id)!=x ||
                        x!=method.invoke(instance,new String(id),"target") ||
                        x!=method.invoke(instance,"target",id))
                    throw new AssertionError("key or identity");
                table.remove(id+"_target");
                if(x==method.invoke(instance,id,"target")) throw new AssertionError("stale relation");
            }
            if(method.invoke(instance,"a_b","c")!=method.invoke(instance,"a","b_c"))
                throw new AssertionError("alias");
        }
        var seen=new IdentityHashMap<Object,Boolean>();
        field.set(instance,new HashMap<String,Object>() {
            public Object get(Object key) {seen.put(key,true);return super.get(key);}
        });
        for(int i=0;i<10;i++) method.invoke(instance,"a","target");
        if(seen.size()!=10) throw new AssertionError("custom map saw reused keys");
    }

    public static SectorEntityToken focus() {
        calls.add("focus");
        return Collections.frequency(calls,"focus")==1 ? first : second;
    }
    public static void advance(float time) {calls.add("advance");}
    public static void setLight(SectorEntityToken token,java.awt.Color color) {light=token;calls.add("light");}

    // Create a subclass of the real engine with stateful overrides, without linking
    // the Java compiler against any implementation class or obfuscated type.
    static Class<?> custom() throws Exception {
        ClassDesc self=CampaignTest.class.describeConstable().orElseThrow();
        var token=SectorEntityToken.class.describeConstable().orElseThrow();
        var get=MethodTypeDesc.of(token);
        var set=MethodTypeDesc.of(CD_void,token,ClassDesc.of("java.awt.Color"));
        var tick=MethodTypeDesc.of(CD_void,CD_float);
        byte[] bytes=ClassFile.of().build(ClassDesc.of("TestEntity"),b->b
            .withSuperclass(ClassDesc.of(PKG+"CustomCampaignEntity"))
            .withMethodBody("getOrbitFocus",get,ClassFile.ACC_PUBLIC,
                c->c.invokestatic(self,"focus",get).areturn())
            .withMethodBody("advanceEvenIfPaused",tick,ClassFile.ACC_PUBLIC,
                c->c.fload(1).invokestatic(self,"advance",tick).return_())
            .withMethodBody("setLightSource",set,ClassFile.ACC_PUBLIC,
                c->c.aload(1).aload(2).invokestatic(self,"setLight",set).return_()));
        return MethodHandles.lookup().defineClass(bytes);
    }
    static void put(Class<?> type,Object target,String field,Object value) throws Exception {
        var f=type.getDeclaredField(field);
        f.setAccessible(true);
        f.set(target,value);
    }

    static void orbits() throws Throwable {
        var base=Class.forName(PKG+"BaseCampaignEntity");
        var subject=(SectorEntityToken)ModTest.allocate(Class.forName(PKG+"CustomCampaignEntity"));
        first=(SectorEntityToken)ModTest.allocate(Class.forName(PKG+"CampaignPlanet"));
        second=subject;
        if(subject.getOrbitFocus()!=null)throw new AssertionError("null orbit");
        for(String type:List.of("CircularOrbit","CircularFleetOrbit")) {
            var orbitClass=Class.forName(PKG+type);
            Object orbit=ModTest.allocate(orbitClass);
            put(base,subject,"orbit",orbit);
            for(SectorEntityToken value:new SectorEntityToken[]{first,second,null}) {
                put(orbitClass,orbit,"focus",value);
                if(subject.getOrbitFocus()!=value) throw new AssertionError("stale focus");
            }
        }
        var get=MethodTypeDesc.of(SectorEntityToken.class.describeConstable().orElseThrow());
        var self=CampaignTest.class.describeConstable().orElseThrow();
        var code=ClassFile.of().build(ClassDesc.of("TestOrbit"),b->b
            .withSuperclass(ClassDesc.of(PKG+"CircularOrbit"))
            .withMethodBody("getFocus",get,ClassFile.ACC_PUBLIC,c->c.invokestatic(self,"focus",get).areturn()));
        Object custom=ModTest.allocate(MethodHandles.lookup().defineClass(code));
        Object proxy=Proxy.newProxyInstance(CampaignTest.class.getClassLoader(),new Class[]{OrbitAPI.class},
            (p,m,a)->{if(!m.getName().equals("getFocus"))throw new AssertionError(m);return focus();});
        for(Object orbit:List.of(custom,proxy)) {
            calls.clear();
            put(base,subject,"orbit",orbit);
            if(subject.getOrbitFocus()!=first || subject.getOrbitFocus()!=second ||
                    !calls.equals(List.of("focus","focus"))) throw new AssertionError("orbit callback");
        }
    }
    @SuppressWarnings("unchecked")
    static void lighting() throws Throwable {
        Class<?> system=Class.forName(PKG+"StarSystem"), location=Class.forName(PKG+"BaseLocation");
        Class<?> repo=Class.forName("com.fs.util.container.repo.ObjectRepository");
        Object instance=ModTest.allocate(system),objects=repo.getConstructor().newInstance();
        var old=Locale.getDefault();
        try {
            for(String id:List.of("IO","Megara","Aa","BB","ΣΟΣ","İiı","unchanged","X".repeat(257),"")) {
                put(system,instance,"baseName",id);
                for(Locale locale:List.of(Locale.ROOT,Locale.forLanguageTag("tr"),Locale.US)) {
                    Locale.setDefault(locale);
                    String expected=id.toLowerCase();
                    String one=((StarSystemAPI)instance).getId();
                    String two=((StarSystemAPI)instance).getId();
                    if(!expected.equals(one) || !one.equals(two) || (expected==id)!=(one==id)
                            || (one==two)!=(expected==id)) throw new AssertionError("system ID "+id);
                }
            }
        } finally {Locale.setDefault(old);}
        put(location,instance,"objects",objects);
        put(location,instance,"scripts",new ArrayList<>());
        Class<?> entity=Class.forName(PKG+"CampaignEntity"),base=Class.forName(PKG+"BaseCampaignEntity");
        var list=(List<Object>)repo.getMethod("getList",Class.class).invoke(objects,entity);
        var frame=Arrays.stream(location.getMethods()).filter(m->m.getName().equals("advanceEvenIfPaused")
            && m.getParameterCount()==2).findFirst().orElseThrow();
        Object indicator=ModTest.allocate(Class.forName(PKG+"util.A"));
        var fader=Class.forName("com.fs.graphics.util.Fader").getConstructor(float.class,float.class,float.class);
        for(String field:List.of("do","if")) put(indicator.getClass(),indicator,field,fader.newInstance(0f,.25f,.25f));
        Object subject=ModTest.allocate(custom());
        put(base,subject,"indicator",indicator);
        var loader=CampaignTest.class.getClassLoader();
        for(boolean override:new boolean[]{true,false}) {
            calls.clear();
            light=null;
            first=(PlanetAPI)Proxy.newProxyInstance(loader,new Class[]{PlanetAPI.class},
                (p,m,a)->{throw new AssertionError("used first result");});
            second=(PlanetAPI)Proxy.newProxyInstance(loader,new Class[]{PlanetAPI.class},
                (p,m,a)->switch(m.getName()) {
                    case "isStar" -> true;
                    case "getLightColorOverrideIfStar" -> null;
                    default -> throw new AssertionError(m);
                });
            Object fallback=Proxy.newProxyInstance(loader,new Class[]{entity},(p,m,a)->switch(m.getName()) {
                case "getIndicator" -> indicator;
                case "setContainingLocation" -> null;
                case "getMemoryWithoutUpdate" -> ((SectorEntityToken)subject).getMemoryWithoutUpdate();
                case "getOrbitFocus" -> focus();
                case "advanceEvenIfPaused" -> {advance((float)a[0]);yield null;}
                case "setLightSource" -> {setLight((SectorEntityToken)a[0],(java.awt.Color)a[1]);yield null;}
                default -> throw new AssertionError(m);
            });
            list.clear();
            list.add(null);
            list.add(override?subject:fallback);
            frame.invoke(instance,0f,null);
            if(light!=second || !calls.equals(List.of("focus","focus","light","advance")))
                throw new AssertionError("callback order "+calls);
        }
    }
    public static void main(String[] args) throws Throwable {
        AnglesTest.initialize();
        relations();
        orbits();
        lighting();
        System.out.println("Campaign calls OK");
    }
}
