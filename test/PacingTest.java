package parallelsector;

public class PacingTest {
    private static void require(boolean ok) {if(!ok)throw new AssertionError();}
    static void topology() {
        require(Topology.choose(2,2,2,1,false).weather()==0);
        for(int siblings=1;siblings<=2;siblings++){
            var four=Topology.choose(4*siblings,4,4,1,true);
            require(four.weather()==1 && four.fleetThreshold()==32 && four.minProjectiles()==96);
            var eight=Topology.choose(8*siblings,8,8,1,true);
            require(eight.weather()==1 && eight.fleetThreshold()==16 && eight.minProjectiles()==32);
        }
        var hybrid=Topology.choose(12,8,4,2,true);
        require(hybrid.weather()==1 && hybrid.fleetThreshold()==16 && hybrid.minProjectiles()==32);
        var limited=Topology.choose(8,8,2,2,true);
        require(limited.weather()==1 && limited.fleetThreshold()==32 && limited.minProjectiles()==96);
        require(Topology.choose(24,24,8,2,true).weather()==2);
        require(Topology.choose(6,24,8,2,true).cores()==6);
        // Two SMT threads per core, multiple groups and one core allocated elsewhere.
        var data=java.lang.foreign.MemorySegment.ofArray(new byte[20*8]);
        for(int i=0;i<8;i++) {
            int p=i*20;
            data.set(java.lang.foreign.ValueLayout.JAVA_INT_UNALIGNED,p,20);
            data.set(java.lang.foreign.ValueLayout.JAVA_BYTE,p+12,(byte)(i/4));
            data.set(java.lang.foreign.ValueLayout.JAVA_BYTE,p+15,(byte)(i/2%2));
            data.set(java.lang.foreign.ValueLayout.JAVA_BYTE,p+18,(byte)(i<4?1:0));
            data.set(java.lang.foreign.ValueLayout.JAVA_BYTE,p+19,(byte)(i>=6?2:0));
        }
        var plan=Topology.decode(data,8);
        require(plan.cores()==3 && plan.fastCores()==2 && plan.classes()==2 && plan.weather()==1);
        try {Topology.decode(data.asSlice(0,159),8);throw new AssertionError("short topology");}
        catch(IllegalArgumentException expected) {}
    }
    public static void main(String[] args) throws Exception {
        topology();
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
        PreciseWait.finishFailedWait(System.nanoTime()-30*ms,4,(m,n)->{
            throw new AssertionError("timer failure repeated an expired wait");
        });
        long[] slept={0};
        PreciseWait.Fallback recorder=(m,n)->slept[0]=m*ms+n;
        PreciseWait.finishFailedWait(t,4,t+2*ms+1,recorder);
        require(slept[0]==2*ms-1);
        PreciseWait.finishFailedWait(Long.MAX_VALUE-ms,2,Long.MIN_VALUE,recorder);
        require(slept[0]==ms-1);
        Thread.currentThread().interrupt();
        try {PreciseWait.finishFailedWait(System.nanoTime()-20*ms,1,recorder);
             throw new AssertionError("lost interrupt after timer failure");}
        catch(InterruptedException expected) {require(!Thread.currentThread().isInterrupted());}
        System.out.println("Frame pacing OK");
    }
}
