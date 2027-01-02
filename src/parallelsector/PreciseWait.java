package parallelsector;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.concurrent.atomic.LongAdder;
import static java.lang.foreign.ValueLayout.*;

/** Isolated per-wait Windows timer. The system-wide timer resolution is left alone. */
final class PreciseWait {
    static volatile PreciseWait instance;
    static final LongAdder waits=new LongAdder(),longWaits=new LongAdder(),nanos=new LongAdder(),multi=new LongAdder();
    final MethodHandle create,arm,waitFor,close;

    private PreciseWait() {
        if(!System.getProperty("os.name","").startsWith("Windows") || ADDRESS.byteSize()!=8 ||
                !PreciseWait.class.getModule().isNativeAccessEnabled()) throw new UnsupportedOperationException("Windows x64 with native access required");
        var k=SymbolLookup.libraryLookup(Path.of(System.getenv("SystemRoot"),"System32","kernel32.dll"),Arena.global());
        var linker=Linker.nativeLinker();
        create=linker.downcallHandle(k.find("CreateWaitableTimerExW").orElseThrow(),
            FunctionDescriptor.of(ADDRESS,ADDRESS,ADDRESS,JAVA_INT,JAVA_INT));
        arm=linker.downcallHandle(k.find("SetWaitableTimer").orElseThrow(),
            FunctionDescriptor.of(JAVA_INT,ADDRESS,ADDRESS,JAVA_INT,ADDRESS,ADDRESS,JAVA_INT));
        waitFor=linker.downcallHandle(k.find("WaitForSingleObject").orElseThrow(),
            FunctionDescriptor.of(JAVA_INT,ADDRESS,JAVA_INT));
        close=linker.downcallHandle(k.find("CloseHandle").orElseThrow(),FunctionDescriptor.of(JAVA_INT,ADDRESS));
    }

    static void enable() {
        try {
            var timer=new PreciseWait();
            timer.once(1);
            instance=timer;
            Agent.log("High resolution limiter timer available");
            Runtime.getRuntime().addShutdownHook(new Thread(()->Agent.log("Limiter timer waits="+waits.sum()+
                " over6ms="+longWaits.sum()+" elapsedNs="+nanos.sum()+" multiMs="+multi.sum()),"PS timer statistics"));
        } catch(Throwable ex) { instance=null; Agent.log("Using standard limiter waits: "+ex); }
    }

    private void once(long millis) throws Throwable {
        // CREATE_WAITABLE_TIMER_HIGH_RESOLUTION, SYNCHRONIZE | TIMER_MODIFY_STATE.
        MemorySegment h=(MemorySegment)create.invokeExact(MemorySegment.NULL,MemorySegment.NULL,2,0x100002);
        if(h.address()==0) throw new IllegalStateException("CreateWaitableTimerExW");
        try(var arena=Arena.ofConfined()) {
            var due=arena.allocate(JAVA_LONG);
            due.set(JAVA_LONG,0,-10_000L*millis); // relative, in units of 100 ns
            if((int)arm.invokeExact(h,due,0,MemorySegment.NULL,MemorySegment.NULL,0)==0)
                throw new IllegalStateException("SetWaitableTimer");
            if((int)waitFor.invokeExact(h,20)!=0) throw new IllegalStateException("WaitForSingleObject");
        } finally {
            if((int)close.invokeExact(h)==0) throw new IllegalStateException("CloseHandle");
        }
    }

    void delay(long millis) throws InterruptedException {
        if(Thread.interrupted()) throw new InterruptedException();
        long start=System.nanoTime();
        try { once(millis); }
        catch(Throwable ex) {
            instance=null;
            Agent.log("Falling back to standard limiter waits: "+ex);
            // A wait or handle close can fail after the deadline. Only pay
            // for any time left on this request, then use the normal path
            // on future frames.
            finishFailedWait(start,millis,Thread::sleep);
            return;
        }
        FramePacing.waitMinimum(start,millis*FramePacing.MS);
        long elapsed=System.nanoTime()-start;
        waits.increment();
        if(millis>1)multi.increment();
        nanos.add(elapsed);
        if(elapsed>6_000_000L)longWaits.increment();
    }

    interface Fallback { void sleep(long millis,int nanos) throws InterruptedException; }

    static void finishFailedWait(long start,long millis,Fallback fallback) throws InterruptedException {
        finishFailedWait(start,millis,System.nanoTime(),fallback);
    }
    static void finishFailedWait(long start,long millis,long now,Fallback fallback) throws InterruptedException {
        if(Thread.interrupted())throw new InterruptedException();
        long remaining=millis*FramePacing.MS-(now-start);
        if(remaining>0)fallback.sleep(remaining/FramePacing.MS,(int)(remaining%FramePacing.MS));
    }
}
