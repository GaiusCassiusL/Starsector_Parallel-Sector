import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.input.InputEventAPI;
import parallelsector.Metrics;
import java.lang.classfile.ClassFile;
import java.lang.constant.*;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Proxy;
import java.util.*;
import static java.lang.constant.ConstantDescs.*;

public class Dispatch extends BaseEveryFrameCombatPlugin {
    int count;
    final Thread owner=Thread.currentThread();
    public void advance(float amount,List<InputEventAPI> events) {
        if (amount!=.001f || !events.isEmpty() || owner!=Thread.currentThread()) throw new AssertionError();
        count++;
    }
    static Object proxy(Class<?> type) {
        return Proxy.newProxyInstance(Dispatch.class.getClassLoader(),new Class[]{type},
            (p,m,a) -> switch (m.getName()) {
                case "getCampaignUI" -> proxy(CampaignUIAPI.class);
                case "getClock" -> proxy(CampaignClockAPI.class);
                case "convertToDays" -> (float)a[0]/10f;
                case "isInNewGameAdvance","isShowingDialog" -> false;
                default -> throw new UnsupportedOperationException(m.toString());
            });
    }
    // A concrete receiver for the real abstract BaseCampaignEntity.runScripts.
    // No rendering, input window, real player, or campaign initialization required.
    static Object entity() throws Exception {
        var base=ClassDesc.of("com.fs.starfarer.campaign.BaseCampaignEntity");
        byte[] code=ClassFile.of().build(ClassDesc.of("ProbeEntity"),b->b.withSuperclass(base)
            .withMethodBody("<init>",MTD_void,ClassFile.ACC_PUBLIC,c->c.aload(0).ldc("test")
                .invokespecial(base,"<init>",MethodTypeDesc.of(CD_void,CD_String)).return_()));
        var type=MethodHandles.lookup().defineClass(code);
        // Only this headless fixture skips construction. Faction initialization requires
        // the entire resource loader. Supply just the scripts list used by runScripts.
        var unsafe=Class.forName("sun.misc.Unsafe");
        var singleton=unsafe.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        var instance=unsafe.getMethod("allocateInstance",Class.class).invoke(singleton.get(null),type);
        var scripts=type.getSuperclass().getDeclaredField("scripts");
        scripts.setAccessible(true);
        scripts.set(instance,new ArrayList<>());
        return instance;
    }
    public static void main(String[] args) throws Exception {
        AnglesTest.initialize();
        Global.setSector((SectorAPI)proxy(SectorAPI.class));
        var state=new Dispatch();
        var wrapper=Class.forName("com.fs.starfarer.title.C.for$Oo");
        var adapter=wrapper.getConstructor(EveryFrameCombatPlugin.class).newInstance(state);
        var dispatch=Arrays.stream(wrapper.getDeclaredMethods()).filter(m -> m.getParameterCount()==2
            && m.getParameterTypes()[0]==float.class).findFirst().orElseThrow();
        var input=dispatch.getParameterTypes()[1].getConstructor().newInstance();
        var entity=entity();
        var base=entity.getClass().getSuperclass();
        var tick=base.getDeclaredMethod("runScripts",float.class);
        tick.setAccessible(true);
        EveryFrameScript script=(EveryFrameScript)Class.forName("exerelin.campaign.ui.ReinitScreenScript")
            .getConstructor().newInstance();
        base.getMethod("addScript",EveryFrameScript.class).invoke(entity,script);
        for (int i=0;i<120;i++) {
            Metrics.frame(state);
            dispatch.invoke(adapter,.001f,input);
            tick.invoke(entity,.001f);
        }
        Metrics.frame(state);
        var f=script.getClass().getSuperclass().getDeclaredField("timer");
        f.setAccessible(true);
        float time=f.getFloat(script);
        if (state.count!=120 || Math.abs(time-.012f)>.000001f) throw new AssertionError("calls="+state.count+" timer="+time);
        System.out.println("Dispatch OK: combat callbacks="+state.count+" Nexerelin elapsed="+time);
    }
}

