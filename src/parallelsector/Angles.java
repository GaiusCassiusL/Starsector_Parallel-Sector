package parallelsector;

import java.util.concurrent.atomic.LongAdder;

/** Fast path only for finite angles in (-360,360). The original float addition
 * intentionally rounds, so returning an already-positive input directly is wrong. */
public final class Angles {
    static boolean enabled, validate;
    private static final LongAdder compared=new LongAdder(), mismatches=new LongAdder();

    static void configure(String mode) {
        enabled=!mode.equals("off");
        validate=mode.equals("validate");
        if (validate) Runtime.getRuntime().addShutdownHook(new Thread(() ->
            Agent.log("Angles validated="+compared.sum()+" mismatches="+mismatches.sum()),"PS angle statistics"));
    }
    public static float bounded(float angle) {
        float y=angle+360f;
        // nextDown(360f) + 360f can round all the way to 720.
        return y>=720f ? 0f : y>=360f ? y-360f : y;
    }
    public static float check(float original,float angle) {
        if (Math.abs(angle)<360f) {
            float candidate=bounded(angle);
            compared.increment();
            if (Float.floatToRawIntBits(candidate)!=Float.floatToRawIntBits(original)) {
                mismatches.increment();
                if (mismatches.sum()==1) Agent.log("Angle mismatch at "+angle+": "+candidate+" vs "+original);
            }
        }
        return original;
    }
}
