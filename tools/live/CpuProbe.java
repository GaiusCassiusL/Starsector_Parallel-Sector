package benchmark;

import java.lang.classfile.*;
import java.lang.constant.*;
import java.lang.foreign.*;
import java.lang.instrument.*;
import java.lang.invoke.MethodHandle;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.*;
import java.security.ProtectionDomain;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import static java.lang.constant.ConstantDescs.*;

/** Diagnostic JVM only. Sample logical processors at real job entry and read
 * per-thread CPU deltas over the active trial. Never used for timed comparisons. */
public final class CpuProbe implements ClassFileTransformer {
    private static final Map<String,String> sites=Map.of(
        "parallelsector/OrbitBatch$Job","compute",
        "parallelsector/CombatBatch$Job","compute",
        "parallelsector/MarketBatch$Job","compute",
        "parallelsector/FleetSearch$Job","calculate",
        "parallelsector/Weather$Ahead","run",
        "benchmark/Trial","frame");
    private static final ThreadMXBean mx=ManagementFactory.getThreadMXBean();
    private static final Map<Long,Long> before=new HashMap<>();
    private static final Map<Long,Record> records=new ConcurrentHashMap<>();
    private static final ThreadLocal<Record> local=ThreadLocal.withInitial(()->{
        Thread t=Thread.currentThread();
        Record rec=new Record(t.threadId(),t.getName());
        records.put(rec.id,rec);
        return rec;
    });
    private static class Record {
        final String name;
        final long id;
        long mask,samples;
        Record(long id,String name){this.id=id;this.name=name;}
    }
    private static MethodHandle cpu;
    private static long start;
    private static volatile boolean active;
    public static void premain(String arg,Instrumentation inst) {
        if(!Files.isRegularFile(Path.of("../isolated-ps-lab")) || !mx.isThreadCpuTimeEnabled() ||
            Runtime.getRuntime().availableProcessors()>64)throw new IllegalStateException("Expected the Windows RC10 lab");
        var lib=SymbolLookup.libraryLookup(Path.of(System.getenv("SystemRoot"),"System32","kernel32.dll"),Arena.global());
        cpu=Linker.nativeLinker().downcallHandle(lib.find("GetCurrentProcessorNumber").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT));
        inst.addTransformer(new CpuProbe());
    }
    public static void sample() {
        if(!active)return;
        Record rec=local.get();
        try {
            int index=(int)cpu.invokeExact();
            if(index>=0 && index<64) {
                rec.mask|=1L<<index;
                rec.samples++;
            }
        } catch(Throwable e) {
            active=false;
            System.err.println("CPU failed "+e);
        }
    }
    public static void marker(String msg) {
        if(msg.startsWith("starting ") && !active) {
            for(long id:mx.getAllThreadIds())before.put(id,mx.getThreadCpuTime(id));
            start=System.nanoTime();
            active=true;
        } else if(msg.startsWith("end ") && active) {
            long ns=System.nanoTime()-start;
            active=false;
            for(Record r:records.values()) {
                long initial=before.getOrDefault(r.id,0L);
                long current=mx.getThreadCpuTime(r.id);
                if(initial<0 || current<initial || r.samples<1)continue;
                System.err.println("CPU thread="+r.name+" wallNs="+ns+" cpuNs="+(current-initial)+
                    " samples="+r.samples+" mask="+Long.toUnsignedString(r.mask,16));
            }
        }
    }
    public byte[] transform(ClassLoader l,String name,Class<?> type,ProtectionDomain pd,byte[] bytes) {
        if(name==null || !sites.containsKey(name) || type!=null || l!=CpuProbe.class.getClassLoader())return null;
        ClassDesc helper=ClassDesc.of("benchmark.CpuProbe");
        var cf=ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(ClassHierarchyResolver.ofResourceParsing(l).cached()));
        int[] hits={0};
        var result=cf.transformClass(cf.parse(bytes),(b,e)->{
            if(e instanceof MethodModel method && method.methodName().equalsString(sites.get(name))) {
                hits[0]++;
                b.transformMethod(method,MethodTransform.transformingCode(new CodeTransform() {
                    public void atStart(CodeBuilder cb){cb.invokestatic(helper,"sample",MTD_void);}
                    public void accept(CodeBuilder cb,CodeElement el){cb.with(el);}
                }));
            } else if(e instanceof MethodModel method && name.equals("benchmark/Trial") &&
                    method.methodName().equalsString("log")) {
                hits[0]++;
                b.transformMethod(method,MethodTransform.transformingCode(new CodeTransform() {
                    public void atStart(CodeBuilder cb) {
                        cb.aload(0).invokestatic(helper,"marker",MethodTypeDesc.of(CD_void,CD_String));
                    }
                    public void accept(CodeBuilder cb,CodeElement el){cb.with(el);}
                }));
            } else b.with(e);
        });
        if(hits[0]!=(name.equals("benchmark/Trial")?2:1) || !cf.verify(result).isEmpty()) {
            System.err.println("CPU failed "+name);
            return null;
        }
        System.err.println("CPU hook="+name);
        return result;
    }
}
