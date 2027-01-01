package parallelsector;

public class PacingTest {
    private static void require(boolean ok) {if(!ok)throw new AssertionError();}
    public static void main(String[] args) throws Exception {
        Class.forName("com.genir.renderer.overrides.Sync",false,PacingTest.class.getClassLoader()).getDeclaredMethods();
        require(FramePacing.enabled);
        long t=-9_000_000_000L,ms=FramePacing.MS;
        int cap=Integer.parseInt(args[0]);
        require(FramePacing.limit==cap);
        var budget=new FramePacing.Budget();
        require(!budget.precise(t));
        budget.observe(t,8*ms);
        require(!budget.precise(t));
        budget.observe(t,12*ms);
        for(int i=0;i<cap;i++)require(budget.precise(t+i*ms));
        require(!budget.precise(t+cap*ms));
        require(budget.precise(t+1000*ms));
        require(!budget.precise(t+4000*ms));
        budget.observe(t+4000*ms,ms);
        require(!budget.precise(t+4000*ms));
        long start=System.nanoTime();
        FramePacing.waitOne(start);
        require(System.nanoTime()-start>=ms);
        for(long amount:new long[]{0,1,2,50}) {
            Thread.currentThread().interrupt();
            try {FramePacing.delay(amount);throw new AssertionError("did not interrupt");}
            catch(InterruptedException expected) {require(!Thread.currentThread().isInterrupted());}
        }
        Thread.currentThread().interrupt();
        try {FramePacing.waitOne(System.nanoTime());throw new AssertionError("did not interrupt");}
        catch(InterruptedException expected) {require(!Thread.currentThread().isInterrupted());}
        try {FramePacing.delay(-1);throw new AssertionError("negative sleep accepted");}
        catch(IllegalArgumentException expected) {}
        System.out.println("Frame pacing OK");
    }
}
