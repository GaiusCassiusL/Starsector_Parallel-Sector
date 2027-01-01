import com.fs.starfarer.api.impl.campaign.terrain.HyperspaceAutomaton;
import java.util.*;
import java.lang.reflect.Method;

public class Stress {
    public static void main(String[] args) throws Exception {
        int w=1642,h=1042;
        var auto=new HyperspaceAutomaton(w,h,1.5f,2.5f);
        Method save=Replay.TYPE.getDeclaredMethod("writeReplace"),load=Replay.TYPE.getDeclaredMethod("readResolve");
        save.setAccessible(true);load.setAccessible(true);
        int rolls=0;
        int frames=Integer.getInteger("steps",1200);
        for (int step=0;step<frames;step++) {
            int[][] before=(int[][])Replay.CELLS.get(auto);
            float days=switch(step%400) {
                case 0,1 -> 1.1f;
                case 30,31,32,33 -> 0f;
                default -> step%100<70 ? .003f : .05f;
            };
            auto.advance(days);
            if (before!=Replay.CELLS.get(auto)) rolls++;
            if (step%400==220) {
                int[][] current=(int[][])Replay.CELLS.get(auto), next=(int[][])Replay.NEXT.get(auto);
                int cursor=(int)Replay.COLUMN.get(auto);
                save.invoke(auto);
                Replay.CELLS.set(auto,(int[][])null);
                Replay.NEXT.set(auto,(int[][])null);
                load.invoke(auto);
                if (!Arrays.deepEquals(current,(int[][])Replay.CELLS.get(auto)) ||
                    !Arrays.deepEquals(next,(int[][])Replay.NEXT.get(auto)) || cursor!=(int)Replay.COLUMN.get(auto))
                    throw new AssertionError("weather roundtrip at "+step);
            }
        }
        if (rolls==0) throw new AssertionError("no rollover");
        System.out.println("Weather lifecycle OK: "+frames+" steps, "+rolls+" buffer swaps");
    }
}
