import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import com.fs.starfarer.api.impl.campaign.terrain.RangeBlockerUtil;
import com.fs.starfarer.api.util.Misc;
import java.lang.reflect.Proxy;
import java.util.*;

public class AnglesTest {
    static volatile float sink;
    static void initialize() {
        Global.setSettings((SettingsAPI)Proxy.newProxyInstance(AnglesTest.class.getClassLoader(),
            new Class[]{SettingsAPI.class},(p,m,a)->switch(m.getName()){
                case "isInGame","getBoolean" -> false;
                case "getCurrentState" -> com.fs.starfarer.api.GameState.CAMPAIGN;
                case "getFloat" -> 1f;
                case "getInt" -> 1;
                case "getColor" -> java.awt.Color.WHITE;
                default -> throw new UnsupportedOperationException(m.toString());
            }));
    }
    static void check(float x) {
        float actual=Misc.normalizeAngle(x),expected=(x%360f+360f)%360f;
        if(Float.floatToIntBits(expected)!=Float.floatToIntBits(actual))
            throw new AssertionError("angle "+x+" got "+actual+" expected "+expected);
    }
    static float loop(float[] angles,RangeBlockerUtil blocker,int which) {
        float total=0;
        for(int i=0;i<angles.length;i++) {
            float x=angles[i];
            total+=switch(which) {
                case 0 -> Misc.normalizeAngle(x);
                case 1 -> Misc.getAngleDiff(x,90f);
                default -> blocker.getCurrMaxAt(x);
            };
        }
        return total;
    }
    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        initialize();
        var random=new Random(17);
        for(float x:new float[]{-0f,0f,360f,-360f,180f,-180f,Float.MAX_VALUE,Float.MIN_VALUE,
                Float.MIN_NORMAL,Float.NaN,Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY}) {
            check(x);check(Math.nextDown(x));check(Math.nextUp(x));
        }
        for(int i=0;i<1_000_000;i++) {
            check(Float.intBitsToFloat(random.nextInt()));
            check(random.nextFloat()*720f-360f);
        }
        float[] angles=new float[65536];
        for(int i=0;i<angles.length;i++) angles[i]=random.nextFloat()*360f;
        var blocker=new RangeBlockerUtil(720,1000f);
        var field=RangeBlockerUtil.class.getDeclaredField("limits");
        field.setAccessible(true);
        Arrays.fill((float[])field.get(blocker),1000f);
        blocker.block(25,60,500);
        blocker.sync();
        System.out.println("method,median_ns,p95_ns,hash");
        int which=0;
        for(String name:List.of("normalizeAngle","getAngleDiff","getCurrMaxAt")) {
            long[] times=new long[128];
            for (int i=-80;i<times.length;i++) {
                long start=System.nanoTime();
                sink=loop(angles,blocker,which);
                if(i>=0) times[i]=System.nanoTime()-start;
            }
            Arrays.sort(times);
            System.out.printf("%s,%.3f,%.3f,%08x%n",name,times[64]/(double)angles.length,times[121]/(double)angles.length,Float.floatToRawIntBits(sink));
            which++;
        }
    }
}



