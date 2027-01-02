package benchmark;
import java.lang.classfile.*;
import java.lang.constant.*;
import java.lang.instrument.*;
import java.security.ProtectionDomain;
import java.nio.file.*;
import java.lang.classfile.instruction.InvokeInstruction;
import java.util.HexFormat;
import java.security.MessageDigest;
import java.util.Set;
import static java.lang.constant.ConstantDescs.*;

// Test-only. Observe the agent's frame marker on the simulation thread.
public class Scenario implements ClassFileTransformer {
    static final Set<String> inspected=Set.of("com/fs/starfarer/campaign/StarSystem",
        "com/fs/starfarer/campaign/econ/reach/CommodityMarketData",
        "com/fs/starfarer/campaign/econ/reach/CommodityMarketData$o",
        "com/fs/starfarer/campaign/econ/CommodityOnMarket",
        "com/fs/starfarer/campaign/FactionManager$Relation",
        "com/fs/starfarer/api/campaign/RepLevel",
        "com/fs/starfarer/combat/entities/Missile","com/fs/starfarer/combat/entities/Ship",
        "com/fs/starfarer/combat/CombatEngine",
        "com/fs/starfarer/campaign/ai/TacticalModule",
        "com/genir/renderer/overrides/Sync",
        "com/fs/starfarer/combat/E/A","com/fs/starfarer/combat/E/G","com/fs/starfarer/combat/entities/BallisticProjectile",
        "com/fs/starfarer/combat/entities/BaseEntity","com/fs/starfarer/combat/entities/MovingRay",
        "com/fs/starfarer/loading/specs/HullVariantSpec","com/fs/starfarer/loading/SpecStore",
        "com/fs/starfarer/prototype/Utils","com/fs/starfarer/campaign/CampaignClock",
        "com/fs/starfarer/campaign/BaseLocation","com/fs/starfarer/campaign/BaseCampaignEntity",
        "com/fs/starfarer/campaign/FactionManager","com/fs/starfarer/campaign/Faction",
        "com/fs/starfarer/campaign/CircularOrbit","com/fs/starfarer/campaign/CircularFleetOrbit",
        "com/fs/starfarer/campaign/CampaignPlanet","com/fs/starfarer/campaign/CampaignTerrain",
        "com/fs/starfarer/campaign/CustomCampaignEntity","com/fs/starfarer/campaign/fleet/CampaignFleet",
        "com/fs/starfarer/campaign/fleet/FleetData","com/fs/starfarer/campaign/rules/Memory",
        "com/fs/starfarer/api/impl/campaign/shared/PlayerActivityTracker",
        "com/fs/starfarer/api/impl/campaign/shared/ReputationChangeTracker",
        "com/fs/starfarer/campaign/econ/Submarket","com/fs/starfarer/campaign/econ/Economy",
        "data/scripts/everyFrames/niko_MPC_satelliteFleetProximityChecker",
        "data/scripts/everyFrames/niko_MPC_entityStatusChecker",
        "com/fs/starfarer/api/util/Misc","com/fs/starfarer/api/impl/campaign/CoreScript",
        "data/kaysaar/aotd/tot/events/AoTDColonyDemandShockEvent",
        "com/fs/util/container/repo/ObjectRepository","com/fs/starfarer/campaign/econ/Market",
        "com/fs/starfarer/api/combat/MutableStat","com/fs/starfarer/api/combat/MutableStatWithTempMods",
        "roiderUnion/hullmods/PhasenetTowScriptAdder",
        "data/kaysaar/aotd/tot/events/AoTDTradeDemandEvent",
        "data/kaysaar/aotd/tot/scripts/commoditydata/AoTDAdditionalProdData",
        "data/kaysaar/aotd/tot/scripts/commoditydata/AoTDSupplyDemandData");
    static final boolean direct=System.getProperty("ps.direct")!=null;
    public static void premain(String arg,Instrumentation inst) throws Exception {
        if (!Files.isRegularFile(Path.of("../isolated-ps-lab")) ||
            !Path.of("").toRealPath().endsWith(Path.of("work/live/starsector-core")))
            throw new IllegalStateException("Run only in an isolated test copy");
        inst.addTransformer(new Scenario());
    }
    public byte[] transform(ClassLoader loader,String name,Class<?> type,ProtectionDomain pd,byte[] bytes) {
        if (name==null) return null;
        if (inspected.contains(name)) {
            try {
                String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                System.err.println("PROBE "+name+" "+hash+" "+loader.getClass().getName()+" "+pd.getCodeSource().getLocation().getPath());
            } catch (Exception e) {e.printStackTrace();}
        }
        if(direct && Boolean.getBoolean("ps.extras") && name.equals("com/genir/renderer/overrides/Sync")) {
            var cf=ClassFile.of();
            int[] sites={0};
            var measured=cf.transformClass(cf.parse(bytes),ClassTransform.transformingMethodBodies(
                m->m.methodName().equalsString("sync") && m.methodType().equalsString("()V"),(b,e)->{
                    if(e instanceof InvokeInstruction call && call.owner().asInternalName().equals("java/lang/Thread")
                            && call.name().equalsString("sleep") && call.type().equalsString("(J)V")) {
                        sites[0]++;
                        b.invokestatic(ClassDesc.of("benchmark.Trial"),"delay",MethodTypeDesc.of(CD_void,CD_long));
                    } else b.with(e);
                }));
            System.err.println("DELAY observer sites="+sites[0]);
            return sites[0]==1?measured:null;
        }
        if (direct) {
            boolean base=name.equals("com/fs/starfarer/BaseGameState");
            if (!base && !name.equals("com/fs/starfarer/combat/CombatState")) return null;
            String owner=base?name:"com/fs/starfarer/combat/CombatEngine";
            var cf=ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(ClassHierarchyResolver.ofResourceParsing(loader).cached()));
            int[] count={0};
            var result=cf.transformClass(cf.parse(bytes),ClassTransform.transformingMethodBodies(
                m->m.methodName().equalsString("traverse"),(b,e)->{
                    if (e instanceof InvokeInstruction call && call.name().equalsString("render")
                            && call.type().equalsString(base?"(F)V":"(Z)V")
                            && call.owner().asInternalName().equals(owner)) {
                        count[0]++;
                        b.aload(0).invokestatic(ClassDesc.of("benchmark.Trial"),"frame",MethodTypeDesc.of(CD_void,CD_Object));
                    }
                    b.with(e);
                }));
            System.err.println("DIRECT "+name+" markers="+count[0]);
            return count[0]==1?result:null;
        }
        if (!"parallelsector/Metrics".equals(name)) return null;
        var cf=ClassFile.of();
        return cf.transformClass(cf.parse(bytes),ClassTransform.transformingMethodBodies(
            m -> m.methodName().equalsString("frame"),new CodeTransform(){
                public void atStart(CodeBuilder b){
                    b.aload(0).invokestatic(ClassDesc.of("benchmark.Trial"),"frame",MethodTypeDesc.of(CD_void,CD_Object));
                }
                public void accept(CodeBuilder b,CodeElement e){b.with(e);}
            }));
    }
}
