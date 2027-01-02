package benchmark;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.mission.*;
import com.fs.starfarer.api.fleet.*;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.impl.campaign.procgen.StarAge;
import java.lang.management.ManagementFactory;
import java.util.*;
import java.nio.file.*;
import java.util.prefs.Preferences;

public class Trial {
    static final String direct=System.getProperty("ps.direct");
    static final long duration=Long.getLong("ps.duration",55L);
    static final boolean vanilla=Boolean.getBoolean("ps.vanilla");
    static final boolean crossover=Boolean.getBoolean("ps.crossover");
    static final int extra=Integer.getInteger("ps.extraFleets",0);
    static final long[] timestamps=direct==null ? null : new long[Math.toIntExact((duration+2)*(duration>600 ? 360 : 1000))];
    static final long[] cpu=direct==null?null:new long[timestamps.length];
    static final java.lang.management.ThreadMXBean mx=ManagementFactory.getThreadMXBean();
    static int frames;
    static long start,previous;
    static boolean begun,failed;
    static final long[][] delays=new long[12][5];
    // Observe the original positive and zero waits in the crossover without changing the delay.
    public static void delay(long millis) throws InterruptedException {
        long before=System.nanoTime();
        Thread.sleep(millis);
        long elapsed=System.nanoTime()-before;
        int block=Crossover.current;
        if(block<0 || block>=20 || before-start>=225_000_000_000L) return;
        int bucket=(int)Math.min(5,millis)+(Crossover.expected?6:0);
        long[] row=delays[bucket];
        row[0]++;
        row[1]+=millis;
        row[2]+=elapsed;
        if(elapsed-millis*1_000_000L>5_000_000L)row[3]++;
        row[4]=Math.max(row[4],elapsed);
    }
    static java.lang.reflect.Field fastForward;
    static ContinueSlot campaignContinue;
    static void log(String s){System.err.println("TRIAL "+ManagementFactory.getRuntimeMXBean().getUptime()+" "+s);}
    public static void frame(Object state) {
        if (failed) return;
        try {
            String name=state.getClass().getSimpleName();
            if (name.equals("TitleScreenState")) {
                if (!begun && ++frames==120) {
                    begun=true;
                    frames=0;
                    if (vanilla || System.getProperty("ps.load")!=null) {
                        campaignContinue=new ContinueSlot(Preferences.userRoot().node("/com/fs/starfarer"),saves());
                        if (vanilla) newSector(state);
                        else load(state);
                        campaignContinue.restore();
                    } else battle(state);
                }
            } else if (begun && (name.equals("CombatState") || name.equals("CampaignState"))) {
                long now=System.nanoTime();
                if (++frames==1) {
                    start=now;
                    log("starting "+name);
                }
                if (direct!=null) {
                    timestamps[frames-1]=now-start;
                    cpu[frames-1]=mx.isCurrentThreadCpuTimeSupported()?mx.getCurrentThreadCpuTime():-1;
                }
                if(crossover && name.equals("CampaignState")) Crossover.update(now-start);
                if (name.equals("CombatState")) {
                    var engine=Global.getCombatEngine();
                    if (frames==5) {
                        state.getClass().getMethod("setAutopilot",boolean.class).invoke(state,true);
                        engine.setPaused(false);
                    }
                    if (now-previous>3_000_000_000L) {
                        previous=now;
                        log("frame="+frames+" elapsed="+engine.getTotalElapsedTime(false)+" paused="+engine.isPaused()
                            +" ships="+engine.getShips().size()+" missiles="+engine.getMissiles().size()+" projectiles="+engine.getProjectiles().size());
                    }
                } else {
                    var sector=Global.getSector();
                    if (frames==14 && extra!=0) addFleets(extra);
                    if (frames==15) sector.setPaused(false);
                    if (vanilla && !sector.isPaused() && frames>=16 && frames%15==1)
                        sector.getPlayerFleet().setMoveDestination(17000f,-12000f);
                    if (Boolean.getBoolean("ps.fastForward") && !sector.isPaused() && frames>=16) {
                        if (fastForward==null) {
                            fastForward=state.getClass().getDeclaredField("fastForward");
                            fastForward.setAccessible(true);
                            log("requested campaign fast forward, configured multiplier="+
                                Global.getSettings().getFloat("campaignSpeedupMult"));
                        }
                        fastForward.setBoolean(state,true);
                    }
                    if (now-previous>3_000_000_000L) {
                        previous=now;
                        // Autosaves can change Continue outside explicit load/save calls.
                        if (campaignContinue!=null) campaignContinue.restore();
                        var fleet=sector.getPlayerFleet();
                        log("frame="+frames+" paused="+sector.isPaused()+" time="+sector.getClock().getTimestamp()
                            +" hyper="+fleet.isInHyperspace()+" fleets="+sector.getCurrentLocation().getFleets().size()
                            +" x="+fleet.getLocation().x+" y="+fleet.getLocation().y);
                    }
                }
                if (now-start>duration*1_000_000_000L) {
                    if(Boolean.getBoolean("ps.extras"))for(int i=0;i<delays.length;i++) {
                        var d=delays[i];
                        if(d[0]>0)log("wait active="+(i>=6)+" bucket="+i%6+" calls="+d[0]+
                            " requested_ms="+d[1]+" actual_ns="+d[2]+" over5="+d[3]+" max_ns="+d[4]);
                    }
                    log("end "+name+" frames="+frames);
                    if (name.equals("CampaignState") && Boolean.getBoolean("ps.save")) {
                        save(state);
                    }
                    if (campaignContinue!=null) campaignContinue.restore();
                    if (direct!=null) writeTimes();
                    System.exit(0);
                }
            }
        } catch(Throwable e) {
            failed=true;
            try { if (campaignContinue!=null) campaignContinue.restore(); }
            catch(Exception cleanup) { e.addSuppressed(cleanup); }
            log("failed");e.printStackTrace();System.exit(2);
        }
    }
    // Stress fixture only. Use the copied sector and never persist this scenario.
    static void addFleets(int n) throws Exception {
        if(n<1 || n>256 || vanilla || Boolean.getBoolean("ps.save") || System.getProperty("ps.load")==null)
            throw new IllegalArgumentException("Expected a disposable stress trial");
        saves();
        var sector=Global.getSector();
        var location=sector.getCurrentLocation();
        var player=sector.getPlayerFleet();
        var center=player.getLocation();
        int before=location.getFleets().size();
        for(int i=0;i<n;i++) {
            var f=com.fs.starfarer.api.impl.campaign.fleets.FleetFactoryV3.createEmptyFleet("independent","patrolMedium",null);
            f.setName("Parallel Sector test "+i);
            for(String variant:List.of("eagle_Assault","condor_Attack","hammerhead_Balanced","hammerhead_Balanced"))
                f.getFleetData().addFleetMember(variant).getRepairTracker().setCR(0.7f);
            f.getFleetData().syncIfNeeded();
            f.getCargo().addSupplies(300);
            f.getCargo().addFuel(300);
            f.getCargo().addCrew(600);
            location.addEntity(f);
            double a=i*2.399963229728653, r=1400+140*Math.sqrt(i);
            f.setLocation(center.x+(float)(Math.cos(a)*r),center.y+(float)(Math.sin(a)*r));
            f.addAssignment(com.fs.starfarer.api.campaign.FleetAssignment.ORBIT_PASSIVE,player,40f);
        }
        log("added stress fleets="+n+" ships="+(n*4)+" initial="+before);
    }
    // Test JVM only. Alternate the specified campaign helpers in one warmed session.
    // Never re-enable a module after an unexpected failure or mismatch.
    static final class Crossover {
        static int current=-1;
        static boolean expected=true;
        static void update(long elapsed) throws Exception {
            if(elapsed<25_000_000_000L) return;
            int block=(int)((elapsed-25_000_000_000L)/10_000_000_000L);
            if(current==block || block>=20) return;
            if(block!=current+1) throw new IllegalStateException("Missed a window");
            boolean next=block%4==1 || block%4==2;
            boolean extras=Boolean.getBoolean("ps.extras");
            for(String type:extras ? List.of("RelationKeys","SystemIds","Agent","FleetSelection","FleetViews","DemandSources")
                                     : List.of("Weather","SystemNames")) {
                var flag=Class.forName("parallelsector."+type).getDeclaredField(type.equals("Agent")?"entityDispatch":"enabled");
                flag.setAccessible(true);
                if(flag.getBoolean(null)!=expected)throw new IllegalStateException("Unexpected state "+type);
                flag.setBoolean(null,next);
            }
            expected=next;
            current=block;
            if(block==0) log("crossover group="+(extras?"extras":"campaign"));
            log("crossover block="+current+" active="+next+" elapsed_ns="+elapsed);
        }
    }
    static void writeTimes() throws Exception {
        if(!direct.matches("[a-z0-9_-]+")) throw new IllegalArgumentException("Bad trial label");
        try (var file=Files.newBufferedWriter(Path.of(direct+"-frames.csv"),StandardOpenOption.CREATE_NEW)) {
            file.write("end_ns,interval_ns,cpu_ns\n");
            for(int i=1;i<frames;i++)
                file.write(timestamps[i]+","+(timestamps[i]-timestamps[i-1])+","+
                    (cpu[i]<0 || cpu[i-1]<0 ? -1 : cpu[i]-cpu[i-1])+"\n");
        }
    }
    static void battle(Object state) throws Exception {
        var type=Class.forName("com.fs.starfarer.title.C.for");
        var api=(MissionDefinitionAPI)type.getConstructor().newInstance();
        api.initFleet(FleetSide.PLAYER,"Blue",FleetGoal.ATTACK,false,5);
        api.initFleet(FleetSide.ENEMY,"Red",FleetGoal.ATTACK,true,5);
        for (var side:List.of(FleetSide.PLAYER,FleetSide.ENEMY)) {
            for(int i=0;i<5;i++) {
                api.addToFleet(side,"eagle_Assault",FleetMemberType.SHIP,i==0);
                api.addToFleet(side,"condor_Attack",FleetMemberType.SHIP,false);
                api.addToFleet(side,"hammerhead_Balanced",FleetMemberType.SHIP,false);
            }
        }
        api.initMap(-5500,5500,-4000,4000);
        api.getContext().enemyDeployAll=true;
        api.getContext().setStandoffRange(4200);
        api.addPlugin(new BaseEveryFrameCombatPlugin(){
            @Override public void init(CombatEngineAPI engine){
                try {
                    engine.getClass().getMethod("setPreDeploy",boolean.class).invoke(engine,true);
                    log("mission init");
                } catch (Exception e) {e.printStackTrace();}
            }
        });
        state.getClass().getMethod("missionAccepted",type).invoke(state,api);
        log("battle requested");
    }
    static Path saves() throws Exception {
        var saves=Path.of(vanilla?"../vanilla-saves":"../saves").toRealPath();
        var configured=Path.of(System.getProperty("com.fs.starfarer.settings.paths.saves")).toRealPath();
        if (!configured.equals(saves) || !saves.getParent().equals(Path.of("..").toRealPath()))
            throw new IllegalArgumentException("Expected copied saves directory");
        return saves;
    }
    // The engine persists Continue even when using a non-default save folder.
    static final class ContinueSlot {
        final Preferences prefs;
        final Path directory;
        String previous;
        ContinueSlot(Preferences prefs,Path directory) {
            this.prefs=prefs;
            this.directory=directory;
            previous=prefs.get("continue",null);
        }
        void restore() throws Exception {
            var value=prefs.get("continue",null);
            if (Objects.equals(value,previous)) return;
            if (value==null) { previous=null; return; }
            Path current=Path.of(value);
            if (!Files.isDirectory(current) || !directory.equals(current.toRealPath().getParent())) {
                // Respect a new selection made outside this lab.
                previous=value;
                return;
            }
            if (!value.equals(prefs.get("continue",null))) return;
            if (previous==null) prefs.remove("continue");
            else prefs.put("continue",previous);
            prefs.flush();
            log("restored Continue");
        }
    }
    static void save(Object state) throws Exception {
        Path target=Files.createTempDirectory(saves(),"save_ps_roundtrip_");
        var sector=Global.getSector();
        sector.setPaused(true);
        sector.getClass().getMethod("setSaveDirName",String.class).invoke(sector,target.getFileName().toString());
        var gm=Class.forName("com.fs.starfarer.campaign.save.CampaignGameManager");
        log("saving independent slot");
        var error=gm.getMethod("o00000",Class.forName("com.fs.starfarer.campaign.CampaignEngine$o")).invoke(null,state);
        if (error!=null) throw new IllegalStateException(error.toString());
        if (!Files.isRegularFile(target.resolve("descriptor.xml")) ||
           !(Files.isRegularFile(target.resolve("campaign.xml")) || Files.isRegularFile(target.resolve("campaign.zip"))))
            throw new IllegalStateException("Save did not complete");
        log("wrote new slot "+target.getFileName());
    }
    static void load(Object state) throws Exception {
        var saves=saves();
        Path slot=saves.resolve(System.getProperty("ps.load")).toRealPath();
        if (!slot.getParent().equals(saves))
            throw new IllegalArgumentException("Expected an isolated save copy");
        Class.forName("com.fs.starfarer.campaign.CampaignEngine").getMethod("resetInstance").invoke(null);
        var field=state.getClass().getDeclaredField("session");
        field.setAccessible(true);
        var campaign=((Map<?,?>)field.get(state)).get("campaign state in session");
        var gm=Class.forName("com.fs.starfarer.campaign.save.CampaignGameManager");
        log("loading isolated copy");
        var error=gm.getMethod("o00000",String.class,Class.forName("com.fs.starfarer.campaign.G"),
            Class.forName("com.fs.starfarer.campaign.CampaignEngine$o")).invoke(null,slot.toString(),campaign,campaign);
        if(error!=null) throw new IllegalStateException(error.toString());
        state.getClass().getMethod("goToState",String.class).invoke(state,"Campaign State");
        log("loaded");
    }
    static void newSector(Object state) throws Exception {
        saves();
        if (!Path.of(System.getProperty("com.fs.starfarer.settings.paths.mods")).toRealPath()
                .equals(Path.of("../vanilla").toRealPath())) throw new IllegalStateException("Use empty mods directory");
        Class.forName("com.fs.starfarer.campaign.CampaignEngine").getMethod("resetInstance").invoke(null);
        var field=state.getClass().getDeclaredField("session");
        field.setAccessible(true);
        var campaign=((Map<?,?>)field.get(state)).get("campaign state in session");
        var type=Class.forName("com.fs.starfarer.campaign.save.OOoO");
        var data=(CharacterCreationData)type.getConstructor().newInstance();
        data.setSeed(4871723L);
        data.setSeedString("MN-4871723");
        data.setSectorAge(StarAge.ANY);
        data.setSectorSize("normal");
        data.getPerson().setName(new FullName("Test","Pilot",FullName.Gender.MALE));
        data.getPerson().setPortraitSprite("graphics/portraits/portrait_hegemony01.png");
        data.setStartingLocationName("hyperspace");
        data.getStartingCoordinates().set(11500f,-12000f);
        data.addStartingFleetMember("hammerhead_Balanced",FleetMemberType.SHIP);
        data.addStartingFleetMember("dram_Light",FleetMemberType.SHIP);
        data.getStartingCargo().addCrew(90);
        data.getStartingCargo().addSupplies(100);
        data.getStartingCargo().addFuel(240);
        data.getStartingCargo().getCredits().set(30000);
        data.setDone(true);
        var gm=Class.forName("com.fs.starfarer.campaign.save.CampaignGameManager");
        log("creating vanilla campaign");
        var error=gm.getMethod("o00000",type,Class.forName("com.fs.starfarer.campaign.CampaignState"))
            .invoke(null,data,campaign);
        if(error!=null) throw new IllegalStateException(error.toString());
        state.getClass().getMethod("goToState",String.class).invoke(state,"Campaign State");
        log("created vanilla campaign");
    }
}
