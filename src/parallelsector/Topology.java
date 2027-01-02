package parallelsector;

import java.lang.foreign.*;
import java.nio.file.Path;
import java.util.*;
import static java.lang.foreign.ValueLayout.*;

/** Read-only CPU set information. The OS retains control over affinity and priorities. */
final class Topology {
    record Plan(int logical, int cores, int fastCores, int classes, int weather, int fleetThreshold,
                int minProjectiles, int maxStrip, boolean detected) {}
    static Plan plan=new Plan(1,1,1,1,0,16,32,6,false);
    static boolean adaptive;
    static Plan choose(int logical,int cores,int fast,int classes,boolean detected) {
        int usable=Math.max(1,Math.min(logical,cores));
        int speed=Math.min(usable,Math.max(1,fast));
        // Keep space for rendering, the main thread and VM services. Large
        // synchronous weather updates can use two workers on larger machines.
        int weather=logical<4 || usable<3 ? 0 : usable>=12 && speed>=6 ? 2 : 1;
        boolean wide=usable>=8 && speed>=4;
        return new Plan(logical,usable,speed,classes,weather,wide?16:32,wide?32:96,wide?2:1,detected);
    }
    static Plan decode(MemorySegment data,int logical) {
        var seen=new HashMap<Integer,Integer>();
        for(long offset=0;offset<data.byteSize();) {
            if(data.byteSize()-offset<8)throw new IllegalArgumentException("Truncated CPU set");
            int n=data.get(JAVA_INT_UNALIGNED,offset);
            if(n<8 || n>data.byteSize()-offset)throw new IllegalArgumentException("CPU set size");
            if(data.get(JAVA_INT_UNALIGNED,offset+4)==0) {
                if(n<20)throw new IllegalArgumentException("Short CPU record");
                int group=Short.toUnsignedInt(data.get(JAVA_SHORT_UNALIGNED,offset+12));
                int index=Byte.toUnsignedInt(data.get(JAVA_BYTE,offset+15));
                int efficiency=Byte.toUnsignedInt(data.get(JAVA_BYTE,offset+18));
                int flags=Byte.toUnsignedInt(data.get(JAVA_BYTE,offset+19));
                if((flags&6)!=2)seen.merge((group<<8)|index,efficiency,Math::max);
            }
            offset+=n;
        }
        if(seen.isEmpty())throw new IllegalStateException("No CPU sets");
        int max=Collections.max(seen.values());
        return choose(logical,seen.size(),Collections.frequency(seen.values(),max),
                      new HashSet<>(seen.values()).size(),true);
    }
    static Plan detect(int logical) {
        if(System.getProperty("os.name","").startsWith("Windows") && ADDRESS.byteSize()==8 &&
                Topology.class.getModule().isNativeAccessEnabled()) {
            try(var arena=Arena.ofConfined()) {
                var lib=SymbolLookup.libraryLookup(Path.of(System.getenv("SystemRoot"),"System32","kernel32.dll"),arena);
                var read=Linker.nativeLinker().downcallHandle(lib.find("GetSystemCpuSetInformation").orElseThrow(),
                           FunctionDescriptor.of(JAVA_INT,ADDRESS,JAVA_INT,ADDRESS,ADDRESS,JAVA_INT));
                var used=arena.allocate(JAVA_INT);
                var info=arena.allocate(256*1024,8);
                int ok=(int)read.invokeExact(info,(int)info.byteSize(),used,MemorySegment.NULL,0);
                if(ok!=0)return decode(info.asSlice(0,used.get(JAVA_INT,0)),logical);
            } catch(Throwable ignored) { /* Fall back to the JVM limit. */ }
        }
        // Avoid assuming that SMT siblings are physical cores.
        return choose(logical,Math.max(1,(logical+1)/2),Math.max(1,(logical+1)/2),1,false);
    }
    static int configure(int logical,boolean auto,int count) {
        plan=detect(logical);
        adaptive=auto && plan.weather()>0;
        return auto?plan.weather():count;
    }
}
