package parallelsector;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class Safety {
    private static void require(boolean condition) {
        if (!condition) throw new AssertionError();
    }
    public static void main(String[] args) throws Exception {
        var loader=Agent.class.getClassLoader();
        var hooks=new Hooks();
        try(var in=loader.getResourceAsStream(Hooks.AUTO+".class")) {
            byte[] bytes=in.readAllBytes();
            require(Agent.matches(Hooks.AUTO,bytes));
            bytes[bytes.length-1]^=1;
            require(hooks.transform(loader,Hooks.AUTO,null,null,bytes)==null);
            require(hooks.transform(loader,"not/game/Class",null,null,bytes)==null);
        }
        int[][] one={{1,0},{0,1}}, alias={one[0],new int[2]};
        require(!Weather.compute(one,alias,0,2));
        require(!Weather.compute(one,one,0,2));
        require(!Weather.compute(one,new int[1][1],0,1));
        require(!Weather.compute(one,new int[2][2],1,Integer.MIN_VALUE));
        if (Weather.validate) {
            int[][] out=new int[2][2];
            require(!Weather.compute(one,out,0,2));
            require(Arrays.deepEquals(out,new int[2][2]));
            Weather.check(out); // Deliberate discrepancy, the original would contain 2.
            require(Weather.mismatches.sum()==1 && !Weather.enabled && out[0][0]==0);
        } else {
            var field=Weather.class.getDeclaredField("pool");
            field.setAccessible(true);
            ExecutorService pool=(ExecutorService)field.get(null);
            pool.shutdown();
            int[][] in=new int[1100][1100],out=new int[1100][1100];
            in[100][54]=1;
            require(!Weather.compute(in,out,0,in.length) && !Weather.enabled);
            require(Arrays.deepEquals(out,new int[1100][1100]));
        }
        System.out.println("Safety OK: unknown bytes, alias, dimensions, cursor, injected failure");
    }
}
