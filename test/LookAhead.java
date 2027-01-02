package parallelsector;
import java.util.*;
import java.util.concurrent.*;

public class LookAhead {
    static void tick(int[][] src,int[][] dst,int from,int end) {
        int[][] expected=Arrays.stream(dst).map(int[]::clone).toArray(int[][]::new);
        for(int x=from;x<end;x++) for(int y=0;y<src[x].length;y++) {
            int n=0;
            for(int i=Math.max(0,x-1);i<=Math.min(src.length-1,x+1);i++)
                for(int j=Math.max(0,y-1);j<=Math.min(src[i].length-1,y+1);j++)
                    if((i!=x || j!=y) && src[i][j]==1)n++;
            int a=src[x][y];
            if(a==0 && n==2) expected[x][y]=1;
            if(a==1 || a==2) expected[x][y]=a==1 ? 2:0;
        }
        if (Weather.compute(src,dst,from,end)) {
            if(Weather.validate || !Arrays.deepEquals(expected,dst))throw new AssertionError("computed output");
        } else {
            if(!Weather.validate)throw new AssertionError("unplanned fallback");
            for(int i=from;i<end;i++) System.arraycopy(expected[i],0,dst[i],0,dst[i].length);
            Weather.check(dst);
        }
        if(!Weather.enabled)throw new AssertionError("disabled");
    }
    public static void main(String[] args)throws Exception {
        int[][] a=new int[90][24],b=new int[90][24];
        a[4][8]=a[4][9]=1;
        // Block the single worker to force a nonblocking miss.
        var field=Weather.class.getDeclaredField("pool");
        field.setAccessible(true);
        var pool=(ExecutorService)field.get(null);
        if(pool==null)throw new AssertionError("Expected one worker");
        var open=new CountDownLatch(1);
        var blocker=pool.submit(()->open.await(5,TimeUnit.SECONDS));
        try {
            tick(a,b,0,4);tick(a,b,4,8);
        } finally {open.countDown();}
        if(!blocker.get()) throw new AssertionError("caller waited for speculation");
        pool.submit(()->{}).get();
        tick(a,b,8,12); // hit
        a[11][2]=1; // stale left halo
        tick(a,b,12,16);
        pool.submit(()->{}).get();
        b[17][5]=73; // stale destination of a cell with no transition
        tick(a,b,16,20);
        pool.submit(()->{}).get();
        a[24][7]=2; // stale right halo
        tick(a,b,20,24);
        pool.submit(()->{}).get();
        tick(a,b,24,28);
        var rnd=new Random(23);
        for(int i=0;i<500;i++){
            int from=rnd.nextInt(89),end=Math.min(90,from+1+rnd.nextInt(12));
            a[rnd.nextInt(90)][rnd.nextInt(24)]=rnd.nextInt(4);
            b[from][0]=rnd.nextInt();
            tick(a,b,from,end);
        }
        if(Weather.mismatches.sum()!=0)throw new AssertionError("mismatch");
        var probe=new Weather.Ahead();
        probe.attempts=64;
        probe.submit(a,b,0,1,24);
        if(probe.cooldown!=512 || probe.running)throw new AssertionError("backoff");
        var s=new Weather.Scratch();
        if(!s.capture(a,b,0,1)) throw new AssertionError("capture");
        for(int i=0;i<512;i++)if(probe.take(s))throw new AssertionError("unexpected reuse");
        if(probe.cooldown!=0)throw new AssertionError("backoff did not expire");
        int[][] x=new int[90][24],y=new int[90][24];
        x[5][1]=1;x[5][2]=1;
        var windows=new Weather.Windows();
        var first=windows.select(x);
        if(first==windows.select(a) || first!=windows.select(x))throw new AssertionError("mixed grids");
        for(int k=0;k<40;k+=4) {
            tick(x,y,k,k+4);
            pool.submit(()->{}).get();
            tick(a,b,k,k+4);
            pool.submit(()->{}).get();
        }
        // Keep a blocked worker two consecutive strips behind. The earlier
        // prediction must survive a later submit until its inputs are checked.
        Topology.adaptive=true;
        Topology.plan=Topology.choose(24,24,8,2,true);
        var ahead=new Weather.Ahead();
        var scratch=new Weather.Scratch();
        var pair=new Weather.Ahead();
        if(!scratch.capture(x,y,0,4) || pair.take(scratch))throw new AssertionError("first strip");
        pair.submit(x,y,4,4,24);
        pool.submit(()->{}).get();
        if(pair.tile.width!=4 || !scratch.capture(x,y,4,8) || !pair.take(scratch))
            throw new AssertionError("pair miss");
        pair.submit(x,y,8,4,24);
        if(pair.attempts!=1 || !scratch.capture(x,y,8,12) || pair.take(scratch))
            throw new AssertionError("redundant prediction");
        pair.submit(x,y,12,4,24);
        pool.submit(()->{}).get();
        if(pair.tile.width!=16 || pair.attempts!=2)throw new AssertionError("longer run");
        var hold=new CountDownLatch(1);
        var waiting=pool.submit(()->hold.await(5,TimeUnit.SECONDS));
        try {
            for(int k=0;k<=12;k+=4) {
                if(!scratch.capture(x,y,k,k+4) || ahead.take(scratch))throw new AssertionError("blocked job");
                if(k==0) ahead.submit(x,y,4,4,24);
            }
            if(ahead.delay!=2)throw new AssertionError("missing lead");
        } finally {hold.countDown();}
        if(!waiting.get())throw new AssertionError("speculation waited");
        pool.submit(()->{}).get();
        ahead.submit(x,y,20,4,24);
        pool.submit(()->{}).get();
        if(ahead.tile.from!=28)throw new AssertionError("unexpected tile");
        ahead.submit(x,y,24,4,24);
        if(!scratch.capture(x,y,28,32) || !ahead.take(scratch))throw new AssertionError("lost forecast");
        if(!scratch.capture(x,y,0,4) || ahead.take(scratch) || ahead.delay!=0)
            throw new AssertionError("wrap");
        System.out.println("Lookahead OK");
    }
}
