package parallelsector;

import java.lang.management.*;
import java.util.*;
import jdk.jfr.*;

public final class Metrics {
    static final int RENDER=0, CAMPAIGN=1, COMBAT=2, ECONOMY=3, LOCATION=4, AI=5, COLLISION=6;
    static final ThreadMXBean CPU = ManagementFactory.getThreadMXBean();
    private static final ThreadLocal<Metrics> LOCAL = ThreadLocal.withInitial(Metrics::new);
    private static Recording recording;
    private static boolean cpuTime;

    @Name("parallelsector.Frame") @Label("Simulation loop") @StackTrace(false)
    static final class Frame extends Event {
        String state;
        long wallNs, cpuNs, renderNs, campaignNs, combatNs, economyNs, locationNs, aiNs, collisionNs, scriptNs;
        int scriptCalls, fleetDecisions;
        int visibility, sensors, distances, repeatedPairs, weatherCalls, weatherColumns;
        long weatherNs;
    }
    @Name("parallelsector.Script") @Label("Campaign script totals") @StackTrace(false)
    static final class Script extends Event {
        String type, source;
        long wallNs, calls, maxNs;
    }
    static void start(int mib) throws Exception {
        cpuTime=CPU.isCurrentThreadCpuTimeSupported() && CPU.isThreadCpuTimeEnabled();
        FlightRecorder.register(Frame.class);
        FlightRecorder.register(Script.class);
        recording=new Recording(Configuration.getConfiguration("profile"));
        recording.setName("ParallelSector");
        recording.setMaxSize(mib*1024L*1024);
        recording.setDumpOnExit(true);
        recording.setDestination(Agent.dir.resolve("session.jfr").toAbsolutePath());
        recording.enable(Frame.class).withoutStackTrace();
        recording.enable(Script.class).withoutStackTrace();
        recording.start();
        Agent.log("Recording "+recording.getDestination());
    }
    private final long[] start=new long[7], total=new long[7];
    private final Map<Class<?>,Script> byType=new IdentityHashMap<>();
    private final Script[] stack=new Script[32];
    private final long[] scriptStarts=new long[32];
    private long last, lastCpu, scriptNs;
    private int scriptCalls, decisions, depth, frames;
    private String state;
    private final Object[] left=new Object[3], right=new Object[3];
    private final int[] calls=new int[3];
    private int repeats,weatherCalls,weatherColumns;
    private long weatherStart,weatherNs;

    private static void disable(Throwable e) {
        if (Agent.profile) { Agent.profile=false; Agent.log("Timers disabled: "+e); }
    }
    public static void frame(Object owner) {
        if (!Agent.profile) return;
        try { LOCAL.get().tick(owner.getClass().getName()); } catch (Throwable e) { disable(e); }
    }
    private void tick(String current) {
        long now=System.nanoTime(), cpu=cpuTime?CPU.getCurrentThreadCpuTime():-1;
        if (last!=0 && current.equals(state)) {
            var event=new Frame();
            event.state=state;
            event.wallNs=now-last;
            event.cpuNs=cpu<0 || lastCpu<0 ? -1 : cpu-lastCpu;
            event.renderNs=total[RENDER];
            event.campaignNs=total[CAMPAIGN];
            event.combatNs=total[COMBAT];
            event.economyNs=total[ECONOMY];
            event.locationNs=total[LOCATION];
            event.aiNs=total[AI];
            event.collisionNs=total[COLLISION];
            event.scriptNs=scriptNs;
            event.scriptCalls=scriptCalls;
            event.fleetDecisions=decisions;
            event.visibility=calls[0];
            event.sensors=calls[1];
            event.distances=calls[2];
            event.repeatedPairs=repeats;
            event.weatherNs=weatherNs;
            event.weatherCalls=weatherCalls;
            event.weatherColumns=weatherColumns;
            event.commit();
        }
        if (frames++%60==0 || !current.equals(state)) {
            for (Script s : byType.values()) if (s.calls>0) {
                s.commit();
                s.calls=s.wallNs=s.maxNs=0;
            }
        }
        state=current;
        last=now;
        lastCpu=cpu;
        scriptNs=depth=scriptCalls=decisions=0;
        weatherNs=weatherCalls=weatherColumns=repeats=0;
        Arrays.fill(calls,0);
        Arrays.fill(left,null);
        Arrays.fill(right,null);
        Arrays.fill(total,0);
    }
    public static void query(Object a,Object b,int kind) {
        if (!Agent.profile) return;
        try {
            var m=LOCAL.get();
            if (m.calls[kind]++>0 && m.left[kind]==a && m.right[kind]==b) m.repeats++;
            m.left[kind]=a;
            m.right[kind]=b;
        } catch (Throwable e) { disable(e); }
    }
    public static void weatherStart(int start,int limit,int width) {
        if (!Agent.profile) return;
        try {
            var m=LOCAL.get();
            m.weatherColumns+=Math.max(0,Math.min(limit,width)-start);
            m.weatherCalls++;
            m.weatherStart=System.nanoTime();
        } catch (Throwable e) { disable(e); }
    }
    public static void weatherEnd() {
        if (!Agent.profile) return;
        try {
            var m=LOCAL.get();
            m.weatherNs+=System.nanoTime()-m.weatherStart;
        } catch (Throwable e) { disable(e); }
    }
    public static void begin(int slot) {
        if (!Agent.profile) return;
        try { LOCAL.get().start[slot]=System.nanoTime(); } catch (Throwable e) { disable(e); }
    }
    public static void end(int slot) {
        if (!Agent.profile) return;
        try {
            var m=LOCAL.get();
            m.total[slot]+=System.nanoTime()-m.start[slot];
            if (slot==AI) m.decisions++;
        } catch (Throwable e) { disable(e); }
    }
    private static Script describe(Class<?> type) {
        var s=new Script();
        s.type=type.getName();
        s.source="unknown";
        try {
            var cs=type.getProtectionDomain().getCodeSource();
            if (cs!=null && cs.getLocation()!=null) {
                String path=cs.getLocation().getPath().replace('\\','/');
                int pos=path.lastIndexOf("/mods/");
                s.source=path.substring(pos<0?path.lastIndexOf('/')+1:pos+6);
            }
        } catch (SecurityException ignored) { }
        return s;
    }
    public static void scriptBegin(Object receiver,float amount) {
        if (!Agent.profile || receiver==null) return;
        try {
            var m=LOCAL.get();
            int i=m.depth++;
            if (i<m.stack.length) {
                m.stack[i]=m.byType.computeIfAbsent(receiver.getClass(),Metrics::describe);
                m.scriptStarts[i]=System.nanoTime();
            }
        } catch (Throwable e) { disable(e); }
    }
    public static void scriptEnd() {
        if (!Agent.profile) return;
        try {
            var m=LOCAL.get();
            if (m.depth==0 || --m.depth>=m.stack.length) return;
            long elapsed=System.nanoTime()-m.scriptStarts[m.depth];
            var s=m.stack[m.depth];
            s.calls++;
            s.wallNs+=elapsed;
            s.maxNs=Math.max(s.maxNs,elapsed);
            if (m.depth==0) m.scriptNs+=elapsed;
            m.scriptCalls++;
        } catch (Throwable e) { disable(e); }
    }
}

