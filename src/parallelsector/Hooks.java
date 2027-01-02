package parallelsector;

import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.lang.constant.*;
import java.lang.instrument.*;
import java.security.ProtectionDomain;
import java.util.*;
import static java.lang.constant.ConstantDescs.*;
import static parallelsector.Metrics.*;

final class Hooks implements ClassFileTransformer {
    static final String ROOT="com/fs/starfarer/", AUTO=ROOT+"api/impl/campaign/terrain/HyperspaceAutomaton";
    private static final String MISC=ROOT+"api/util/Misc";
    private static final String GRID=ROOT+"combat/E/G$o";
    private static final String ENGINE=ROOT+"campaign/CampaignEngine";
    private static final String FACTIONS=ROOT+"campaign/FactionManager", ENTITY=ROOT+"campaign/BaseCampaignEntity";
    private static final String SYNC="com/genir/renderer/overrides/Sync";
    private static final String ORBIT=ROOT+"campaign/CircularOrbit", FLEET_ORBIT=ROOT+"campaign/CircularFleetOrbit";
    private static final String MARKET=ROOT+"campaign/econ/Market";
    private static final String TOW="roiderUnion/hullmods/PhasenetTowScriptAdder";
    private static final String TRADE="data/kaysaar/aotd/tot/events/AoTDTradeDemandEvent";
    private static final String TACTICAL=ROOT+"campaign/ai/TacticalModule";
    private static final String FLEET=ROOT+"campaign/fleet/CampaignFleet", UTILS=ROOT+"prototype/Utils";
    private static final String PLUGIN=ROOT+"title/C/for$Oo";
    private static final ClassDesc TIMER=ClassDesc.of("parallelsector.Metrics");
    private static final MethodTypeDesc SLOT=MethodTypeDesc.of(CD_void,CD_int);
    private static final Set<String> TIMED=Set.of(ROOT+"BaseGameState",ROOT+"campaign/CampaignEngine",
        ROOT+"campaign/BaseCampaignEntity",ROOT+"campaign/fleet/CampaignFleet",
        ROOT+"combat/CombatState",ROOT+"combat/CombatEngine");

    @Override public byte[] transform(ClassLoader loader,String name,Class<?> redefined,
                                      ProtectionDomain domain,byte[] bytes) {
        if (name==null || redefined!=null || !(Agent.profile && (TIMED.contains(name)
                || Agent.queries && TACTICAL.equals(name) || Agent.scripts && PLUGIN.equals(name))
                || AUTO.equals(name) && (Weather.enabled || Agent.profile) || MISC.equals(name) && Angles.enabled
                || ENGINE.equals(name) && SystemNames.enabled || GRID.equals(name) && CandidateSet.enabled
                || MARKET.equals(name) && MarketLists.enabled
                || ReachIndex.enabled && (ReachIndex.OWNER.equals(name) || ReachIndex.LIST_MAP.equals(name))
                || HotLoops.buffers && FLEET.equals(name)
                || HotLoops.enabled && (name.equals(HotLoops.MEMORY) || name.equals(HotLoops.VARIANT))
                || OrbitBatch.enabled && (name.equals(ORBIT) || name.equals(UTILS) || name.equals(ENGINE))
                || SweepBatch.enabled && (name.equals(SweepBatch.BASE) || name.equals(SweepBatch.MOVING))
                || CombatBatch.enabled && (name.equals(CombatHooks.SCAN) || name.equals(CombatHooks.SPACE))
                || FACTIONS.equals(name) && RelationKeys.enabled
                || SYNC.equals(name) && FramePacing.enabled
                || MarketBatch.enabled && (MarketBatch.TARGET.equals(name) || MarketBatch.FACTION.equals(name))
                || FleetSearch.enabled && (TACTICAL.equals(name) || FLEET.equals(name) || ENTITY.equals(name) || UTILS.equals(name))
                || FleetViews.SYSTEM.equals(name) && SystemIds.enabled
                || Agent.entityDispatch && (ENTITY.equals(name) || ORBIT.equals(name) || FLEET_ORBIT.equals(name))
                || FleetViews.enabled && (name.equals(FleetViews.REPO) || name.equals(FleetViews.BASE) || name.equals(FleetViews.SYSTEM))
                || FleetSelection.enabled && name.equals(TOW) || DemandSources.enabled &&
                    (name.equals(TRADE) || name.equals(DemandSources.DATA) || name.equals(DemandSources.BASE) ||
                        name.equals(DemandSources.TEMP)))) return null;
        try {
            boolean allowed=switch(name) {
                case TOW -> modLoader(loader,domain,"RoiderUnion.jar",FleetSelection.class);
                case SYNC -> loader==Agent.class.getClassLoader() && domain!=null &&
                    domain.getCodeSource()!=null && domain.getCodeSource().getLocation()!=null &&
                    domain.getCodeSource().getLocation().getProtocol().equals("file") &&
                    domain.getCodeSource().getLocation().getPath().endsWith("/fr.jar");
                case TRADE,DemandSources.DATA -> modLoader(loader,domain,"AoTDToolboxTheory.jar",DemandSources.class);
                default -> loader==Agent.class.getClassLoader();
            };
            if (!allowed || !Agent.matches(name,bytes)) {
                Agent.log("Skip unknown class or loader: "+name+(allowed ?
                    " sha256="+HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)) : ""));
                return null;
            }
            switch(name) {
                case DemandSources.BASE -> {DemandSources.baseKnown=true;return null;}
                case DemandSources.TEMP -> {DemandSources.tempKnown=true;return null;}
                case DemandSources.DATA -> {DemandSources.verified=new java.lang.ref.WeakReference<>(loader);return null;}
                case ORBIT -> { Agent.circularKnown=true; if(!OrbitBatch.enabled) return null; }
                case UTILS -> { FleetSearch.knownMath=true; if(!OrbitBatch.enabled) return null; }
                case FLEET -> { FleetSearch.knownFleet=true; if(!Agent.profile && !HotLoops.buffers) return null; }
                case FLEET_ORBIT -> { Agent.fleetOrbitKnown=true; return null; }
                case FleetViews.BASE -> { FleetViews.knownBase=true; return null; }
                case ReachIndex.LIST_MAP -> { ReachIndex.known=true; return null; }
                case MarketBatch.FACTION -> { MarketBatch.known=true; return null; }
                case FleetViews.SYSTEM -> { FleetViews.knownSystem=true; if(!SystemIds.enabled) return null; }
            }
            var cf=ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(
                ClassHierarchyResolver.ofResourceParsing(loader).cached()));
            var model=cf.parse(bytes);
            if (!model.thisClass().asInternalName().equals(name)) return null;
            byte[] result=switch(name) {
                case AUTO -> weather(cf,model);
                case MarketBatch.TARGET -> MarketBatch.hook(cf,model);
                case MISC -> angles(cf,model);
                case GRID -> grid(cf,model);
                case HotLoops.MEMORY -> HotLoops.memory(cf,model);
                case HotLoops.VARIANT -> HotLoops.variant(cf,model);
                case FLEET -> {
                    if(!HotLoops.buffers)yield timers(cf,model,name);
                    var updated=HotLoops.fleet(cf,model);
                    yield Agent.profile?timers(cf,cf.parse(updated),name):updated;
                }
                case ORBIT -> OrbitHooks.step(cf,model);
                case UTILS -> OrbitHooks.math(cf,model);
                case SweepBatch.BASE -> { SweepBatch.inspect(model); yield null; }
                case SweepBatch.MOVING -> { SweepBatch.movingKnown=true; yield null; }
                case CombatHooks.SCAN -> CombatHooks.scan(cf,model);
                case CombatHooks.SPACE -> CombatHooks.grid(cf,model);
                case MARKET -> marketLists(cf,model);
                case ReachIndex.OWNER -> ReachIndex.hook(cf,model);
                case FACTIONS -> relationKeys(cf,model);
                case SYNC -> framePacing(cf,model);
                case FleetViews.SYSTEM -> systemIds(cf,model);
                case ENTITY -> {
                    if(!Agent.entityDispatch && !FleetSearch.enabled) yield timers(cf,model,name);
                    var updated=Agent.entityDispatch ? dispatch(cf,model) : bytes;
                    if(FleetSearch.enabled) updated=FleetHooks.visibility(cf,cf.parse(updated));
                    yield Agent.profile ? timers(cf,cf.parse(updated),name) : updated;
                }
                case TACTICAL -> {
                    if(!FleetSearch.enabled) yield timers(cf,model,name);
                    var updated=FleetHooks.tactical(cf,model);
                    if(ProximityBatch.enabled) updated=ProximityBatch.hook(cf,cf.parse(updated));
                    yield Agent.profile && Agent.queries ? timers(cf,cf.parse(updated),name) : updated;
                }
                case TOW -> fleetSelector(cf,model);
                case FleetViews.REPO -> repository(cf,model);
                case TRADE -> demandSources(cf,model);
                case ENGINE -> {
                    if (!SystemNames.enabled && !OrbitBatch.enabled) yield timers(cf,model,name);
                    var updated=SystemNames.enabled ? names(cf,model) : bytes;
                    if(OrbitBatch.enabled)updated=OrbitHooks.frame(cf,cf.parse(updated));
                    yield Agent.profile ? timers(cf,cf.parse(updated),name) : updated;
                }
                default -> timers(cf,model,name);
            };
            if (result==null) return null;
            var problems=cf.verify(result);
            if (!problems.isEmpty()) throw new IllegalStateException(problems.getFirst());
            if(name.equals(HotLoops.VARIANT))HotLoops.variantKnown=true;
            if(name.equals(FLEET))HotLoops.fleetKnown=true;
            if(name.equals(FleetViews.SYSTEM))SystemIds.hooked=true;
            if(name.equals(FleetViews.REPO)) FleetViews.repositoryHook=true;
            if(name.equals(ENTITY) && FleetSearch.enabled) FleetSearch.knownEntity=true;
            if(name.equals(UTILS))OrbitBatch.mathKnown=true;
            if(name.equals(ENGINE))OrbitBatch.engineKnown=true;
            if(name.equals(ORBIT))OrbitBatch.orbitKnown=true;
            if(name.equals(CombatHooks.SCAN))CombatBatch.scanKnown=true;
            if(name.equals(CombatHooks.SPACE))CombatBatch.gridKnown=true;
            Agent.log("Verified "+name+" "+bytes.length+" -> "+result.length);
            return result;
        } catch (Throwable e) {
            Agent.log("Skipped "+name+": "+e);
            return null;
        }
    }

    private static byte[] framePacing(ClassFile cf,ClassModel model) {
        var helper=ClassDesc.of("parallelsector.FramePacing");
        int[] sites={0};
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("sync") && m.methodType().equalsString("()V"),
            (b,e)->{
                if(e instanceof InvokeInstruction i && i.opcode()==Opcode.INVOKESTATIC &&
                        i.owner().asInternalName().equals("java/lang/Thread") && i.name().equalsString("sleep")
                        && i.type().equalsString("(J)V")) {
                    sites[0]++;
                    b.invokestatic(helper,"delay",i.typeSymbol());
                } else b.with(e);
            }));
        if(sites[0]!=1)throw new IllegalStateException("Unexpected FR wait calls");
        return result;
    }

    private static byte[] systemIds(ClassFile cf,ClassModel model) {
        var helper=ClassDesc.of("parallelsector.SystemIds");
        int[] sites={0};
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("getId") && m.methodType().equalsString("()Ljava/lang/String;"),
            (b,e)->{
                if(e instanceof InvokeInstruction i && i.opcode()==Opcode.INVOKEVIRTUAL &&
                        i.owner().asSymbol().equals(CD_String) && i.name().equalsString("toLowerCase")
                        && i.type().equalsString("()Ljava/lang/String;")) {
                    sites[0]++;
                    b.invokestatic(helper,"lower",MethodTypeDesc.of(CD_String,CD_String));
                } else b.with(e);
            }));
        if(sites[0]!=1)throw new IllegalStateException("Unexpected system ID lookup");
        return result;
    }

    private static byte[] relationKeys(ClassFile cf,ClassModel model) {
        var owner=model.thisClass().asSymbol();
        var helper=ClassDesc.of("parallelsector.RelationKeys");
        var map=ClassDesc.of("java.util.Map");
        int[] sites=new int[2];
        boolean shadow=RelationKeys.validate;
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("getRelation") && m.methodType().equalsString(
                "(Ljava/lang/String;Ljava/lang/String;)L"+FACTIONS+"$Relation;"),
            new CodeTransform() {
                Label done;
                public void accept(CodeBuilder b,CodeElement e) {
                    if(e instanceof NewObjectInstruction n && n.className().asInternalName().equals("java/lang/StringBuilder")
                            && ++sites[0]==1 && !shadow) {
                        Label miss=b.newLabel();
                        done=b.newLabel();
                        b.aload(0).getfield(owner,"relations",map).aload(1).aload(2)
                            .invokestatic(helper,"lookup",MethodTypeDesc.of(CD_String,map,CD_String,CD_String))
                            .dup().ifnull(miss).goto_(done).labelBinding(miss).pop();
                    }
                    b.with(e);
                    if(e instanceof InvokeInstruction i && i.owner().asInternalName().equals("java/lang/StringBuilder")
                            && i.name().equalsString("toString") && ++sites[1]==1) {
                        if(shadow) b.aload(0).getfield(owner,"relations",map).aload(1).aload(2)
                            .invokestatic(helper,"check",MethodTypeDesc.of(CD_String,CD_String,map,CD_String,CD_String));
                        else b.labelBinding(done);
                    }
                }
            }));
        if(!Arrays.equals(sites,new int[]{3,3})) throw new IllegalStateException("Unexpected relation keys");
        return result;
    }

    // Preserve every callback, including subclasses overriding the base implementation.
    // Use a virtual call on ordinary entities and retain the interface path for others.
    private static byte[] dispatch(ClassFile cf,ClassModel model) {
        var agent=ClassDesc.of("parallelsector.Agent");
        int[] sites={0};
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("getOrbitFocus") && m.methodType().equalsString(
                "()Lcom/fs/starfarer/api/campaign/SectorEntityToken;"),
            (b,e)->{
                if(e instanceof InvokeInstruction i && i.opcode()==Opcode.INVOKEINTERFACE &&
                        i.owner().asInternalName().equals(ROOT+"api/campaign/OrbitAPI") && i.name().equalsString("getFocus")) {
                    sites[0]++;
                    Label fallback=b.newLabel(),done=b.newLabel();
                    b.getstatic(agent,"entityDispatch",CD_boolean).ifeq(fallback);
                    for(String name:List.of(ORBIT,FLEET_ORBIT)) {
                        var target=ClassDesc.of(name.replace('/','.'));
                        Label next=b.newLabel();
                        b.getstatic(agent,name.equals(ORBIT)?"circularKnown":"fleetOrbitKnown",CD_boolean).ifeq(next)
                            .dup().instanceOf(target).ifeq(next).checkcast(target)
                            .invokevirtual(target,"getFocus",i.typeSymbol()).goto_(done).labelBinding(next);
                    }
                    b.labelBinding(fallback).with(e).labelBinding(done);
                } else b.with(e);
            }));
        if(sites[0]!=1)throw new IllegalStateException("Unexpected orbit calls");
        return result;
    }

    private static byte[] repository(ClassFile cf,ClassModel model) {
        var helper=ClassDesc.of("parallelsector.FleetViews");
        int[] sites={0};
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("clear") && m.methodType().equalsString("()V") ||
                m.methodName().equalsString("readResolve") && m.methodType().equalsString("()Ljava/lang/Object;"),
            new CodeTransform(){
                public void atStart(CodeBuilder b) {
                    sites[0]++;
                    b.invokestatic(helper,"invalidate",MTD_void);
                }
                public void accept(CodeBuilder b,CodeElement e) {b.with(e);}
            }));
        if(sites[0]!=2)throw new IllegalStateException("Expected repository reset methods");
        return result;
    }

    private static boolean modLoader(ClassLoader loader,ProtectionDomain domain,String jar,Class<?> helper)
            throws ClassNotFoundException {
        if (loader==null || loader.getClass()!=java.net.URLClassLoader.class ||
                domain==null || domain.getCodeSource()==null) return false;
        var url=domain.getCodeSource().getLocation();
        return url!=null && url.getProtocol().equals("file") && url.getPath().endsWith("/"+jar) &&
            Class.forName(helper.getName(),false,loader)==helper;
    }

    private static byte[] fleetSelector(ClassFile cf,ClassModel model) {
        var select=ClassDesc.of("parallelsector.FleetSelection");
        var owner=model.thisClass().asSymbol();
        int[] sites=new int[5];
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("advance") && m.methodType().equalsString("(F)V"),
            (b,e)->{
                if (e instanceof NewObjectInstruction n && n.className().asInternalName().equals("java/util/ArrayList")) {
                    b.new_(select);
                    sites[0]++;
                } else if(e instanceof InvokeInstruction i && i.opcode()==Opcode.INVOKESPECIAL &&
                        i.owner().asInternalName().equals("java/util/ArrayList") && i.name().equalsString("<init>")
                        && i.type().equalsString("()V")) {
                    b.aload(0).getfield(owner,"index",CD_int)
                        .invokespecial(select,"<init>",MethodTypeDesc.of(CD_void,CD_int));
                    sites[1]++;
                } else if (FleetViews.enabled && e instanceof InvokeInstruction i
                        && i.owner().asInternalName().equals("com/fs/starfarer/api/campaign/LocationAPI")
                        && i.name().equalsString("getFleets") && i.type().equalsString("()Ljava/util/List;")) {
                    // Stack before and after: (builder, location) -> (builder, list).
                    int location=b.allocateLocal(TypeKind.REFERENCE);
                    Label done=b.newLabel();
                    var list=ClassDesc.of("java.util.List");
                    b.astore(location).checkcast(select).dup().aload(location)
                        .invokevirtual(select,"lookup",MethodTypeDesc.of(list,CD_Object))
                        .dup().ifnonnull(done).pop()
                        .dup().aload(location).with(e)
                        .invokevirtual(select,"observe",MethodTypeDesc.of(list,list))
                        .labelBinding(done);
                    sites[4]++;
                } else {
                    if(e instanceof InvokeInstruction i && i.owner().asInternalName().equals("java/util/List")) {
                        if(i.name().equalsString("addAll")) sites[2]++;
                        if(i.name().equalsString("get")) sites[3]++;
                    }
                    b.with(e);
                }
            }));
        if (!Arrays.equals(sites,new int[]{1,1,1,1,FleetViews.enabled?1:0}))
            throw new IllegalStateException("Unexpected fleet selector");
        return result;
    }

    private static byte[] marketLists(ClassFile cf,ClassModel model) {
        // RC10 local 1 is a fresh ArrayList of keys. The iterator has already
        // consumed element i when getCommodityData returns. set(i, value)
        // never changes size or invalidates the iterator. No cross-call cache.
        var list=ClassDesc.of("java.util.List");
        var array=ClassDesc.of("java.util.ArrayList");
        boolean shadow=MarketLists.validate;
        int[] sites=new int[4];
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("getAllCommodities") && m.methodType().equalsString("()Ljava/util/List;"),
            new CodeTransform() {
                int index,output;
                public void atStart(CodeBuilder b) {
                    index=b.allocateLocal(TypeKind.INT);
                    output=b.allocateLocal(TypeKind.REFERENCE);
                    b.iconst_0().istore(index);
                }
                public void accept(CodeBuilder b,CodeElement e) {
                    if(e instanceof StoreInstruction s && s.slot()==2 && s.typeKind()==TypeKind.REFERENCE) {
                        sites[0]++;
                        if(shadow) {
                            b.with(e).new_(array).dup().aload(1)
                                .invokespecial(array,"<init>",MethodTypeDesc.of(CD_void,ClassDesc.of("java.util.Collection")))
                                .astore(output);
                        } else b.pop().aload(1).dup().astore(output).with(e);
                    } else if(e instanceof InvokeInstruction i && i.owner().asInternalName().equals("java/util/List")
                            && i.name().equalsString("add") && i.type().equalsString("(Ljava/lang/Object;)Z")) {
                        sites[1]++;
                        if(shadow) b.dup2().with(e).pop();
                        // Discard the list operand, keep the one original lookup result.
                        b.swap().pop().aload(output).swap().iload(index).swap()
                            .invokeinterface(list,"set",MethodTypeDesc.of(CD_Object,CD_int,CD_Object))
                            .iinc(index,1); // original POP drops the replaced key
                    } else {
                        if(e instanceof InvokeInstruction i && i.name().equalsString("getCommodityData"))sites[2]++;
                        if(e instanceof ReturnInstruction r && r.opcode()==Opcode.ARETURN) {
                            sites[3]++;
                            if(shadow)b.dup().aload(output).invokestatic(ClassDesc.of("parallelsector.MarketLists"),
                                "compare",MethodTypeDesc.of(CD_void,list,list));
                        }
                        b.with(e);
                    }
                }
            }));
        if(!Arrays.equals(sites,new int[]{1,1,1,1}))throw new IllegalStateException("Unexpected market layout");
        return result;
    }

    private static byte[] demandSources(ClassFile cf,ClassModel model) {
        var helper=ClassDesc.of("parallelsector.DemandSources");
        var list=ClassDesc.of("java.util.List");
        int[] sites=new int[2];
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m->m.methodName().equalsString("getCandidates") && m.methodType().equalsString("(I)Ljava/util/List;"),
            new CodeTransform() {
              int local;
              Label empty;
              public void atStart(CodeBuilder b) {
                  if (DemandSources.validate) {
                      local=b.allocateLocal(TypeKind.LONG);
                      b.invokestatic(ClassDesc.of("java.lang.System"),"nanoTime",MethodTypeDesc.of(CD_long)).lstore(local);
                  }
              }
              public void accept(CodeBuilder b,CodeElement e) {
                if (DemandSources.validate && e instanceof ReturnInstruction r && r.opcode()==Opcode.ARETURN)
                    b.aload(0).lload(local).invokestatic(helper,"recordScan",MethodTypeDesc.of(CD_void,CD_Object,CD_long));
                if(e instanceof InvokeInstruction i && i.owner().asInternalName().equals(DemandSources.DATA)
                        && i.name().equalsString("getSources") && i.type().equalsString("()Ljava/util/List;")) {
                    sites[0]++;
                    if (DemandSources.validate) {
                        b.dup().with(e).invokestatic(helper,"check",MethodTypeDesc.of(list,CD_Object,list));
                    } else {
                        Label original=b.newLabel();
                        empty=b.newLabel();
                        b.dup().invokestatic(helper,"isEmpty",MethodTypeDesc.of(CD_boolean,CD_Object))
                            .ifeq(original).pop2().iconst_0().goto_(empty);
                        b.labelBinding(original).with(e);
                    }
                } else {
                    if(e instanceof InvokeInstruction i && i.owner().asInternalName().equals("java/util/Set")
                            && i.name().equalsString("addAll") && i.type().equalsString("(Ljava/util/Collection;)Z")) {
                        sites[1]++;
                        b.with(e);
                        if(!DemandSources.validate)b.labelBinding(empty);
                    } else b.with(e);
                }
              }
            }));
        if(!Arrays.equals(sites,new int[]{1,1}))throw new IllegalStateException("Unexpected demand scanner");
        return result;
    }

    private static byte[] names(ClassFile cf,ClassModel model) {
        var helper=ClassDesc.of("parallelsector.SystemNames");
        var cache=ClassDesc.of("parallelsector.SystemNames$Cache");
        int[] sites={0,0};
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m -> m.methodName().equalsString("getStarSystem") &&
                m.methodType().equalsString("(Ljava/lang/String;)Lcom/fs/starfarer/api/campaign/StarSystemAPI;"),
            new CodeTransform(){
                int local,index;
                public void atStart(CodeBuilder b) {
                    local=b.allocateLocal(TypeKind.REFERENCE);
                    index=b.allocateLocal(TypeKind.INT);
                    b.iconst_0().istore(index).aload(1).invokestatic(helper,"begin",MethodTypeDesc.of(cache,CD_String)).astore(local);
                }
                public void accept(CodeBuilder b,CodeElement e) {
                    if (e instanceof InvokeInstruction i && i.opcode()==Opcode.INVOKEVIRTUAL
                            && i.owner().asInternalName().equals("java/lang/String")
                            && i.name().equalsString("toLowerCase") && i.type().equalsString("()Ljava/lang/String;")) {
                        // Pass the raw immutable inputs to match. A null query
                        // bypasses equals, so retain the original key conversion.
                        if (sites[0]<2) {
                            var done=b.newLabel();
                            b.aload(1).ifnonnull(done).with(e).labelBinding(done);
                        }
                        sites[0]++;
                    } else if (e instanceof InvokeInstruction i && i.opcode()==Opcode.INVOKEVIRTUAL
                            && i.owner().asInternalName().equals("java/lang/String")
                            && i.name().equalsString("equals") && i.type().equalsString("(Ljava/lang/Object;)Z")) {
                        b.aload(local).iload(index).invokestatic(helper,"match",
                            MethodTypeDesc.of(CD_boolean,CD_String,CD_String,cache,CD_int)).iinc(index,1);
                        sites[1]++;
                    } else b.with(e);
                }
            }));
        if (!Arrays.equals(sites,new int[]{3,1})) throw new IllegalStateException("Unexpected getStarSystem layout");
        return result;
    }

    private static byte[] grid(ClassFile cf,ClassModel model) {
        var set=ClassDesc.of("parallelsector.CandidateSet");
        int[] sites={0,0};
        var result=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m -> m.methodName().equalsString("<init>") && m.methodType().equalsString("(L"+ROOT+"combat/E/G;IIII)V"),
            (b,e) -> {
                if (e instanceof NewObjectInstruction n && n.className().asInternalName().equals("java/util/LinkedHashSet")) {
                    b.new_(set);
                    sites[0]++;
                } else if (e instanceof InvokeInstruction i && i.opcode()==Opcode.INVOKESPECIAL
                        && i.owner().asInternalName().equals("java/util/LinkedHashSet") && i.name().equalsString("<init>")) {
                    b.invokespecial(set,"<init>",MTD_void);
                    sites[1]++;
                } else b.with(e);
            }));
        if (sites[0]!=1 || sites[1]!=1) throw new IllegalStateException("Unexpected grid iterator");
        return result;
    }

    private static byte[] angles(ClassFile cf,ClassModel model) {
        var helper=ClassDesc.of("parallelsector.Angles");
        var unary=MethodTypeDesc.of(CD_float,CD_float);
        return cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m -> m.methodName().equalsString("normalizeAngle") && m.methodType().equalsString("(F)F"),
            new CodeTransform() {
                public void atStart(CodeBuilder b) {
                    if (Angles.validate) return;
                    Label original=b.newLabel();
                    b.fload(0).invokestatic(ClassDesc.of("java.lang.Math"),"abs",unary)
                        .loadConstant(360f).fcmpg().ifge(original);
                    b.fload(0).invokestatic(helper,"bounded",unary).freturn().labelBinding(original);
                }
                public void accept(CodeBuilder b,CodeElement e) {
                    if (Angles.validate && e instanceof ReturnInstruction r && r.opcode()==Opcode.FRETURN)
                        b.fload(0).invokestatic(helper,"check",MethodTypeDesc.of(CD_float,CD_float,CD_float));
                    b.with(e);
                }
            }));
    }

    private static byte[] weather(ClassFile cf,ClassModel model) {
        ClassDesc owner=model.thisClass().asSymbol(), grid=CD_int.arrayType(2);
        ClassDesc helper=ClassDesc.of("parallelsector.Weather");
        int[] sites={0,0};
        // RC10 computes its own (unclamped) maxColumn in local 3. Keep that arithmetic,
        // interval lookup, all early returns and the original loop for fallback/validation.
        var bytes=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m -> m.methodName().equalsString("updateCells") && m.methodType().equalsString("(F)V"),
            (b,e) -> {
                b.with(e);
                if (e instanceof StoreInstruction s && s.slot()==3 && s.typeKind()==TypeKind.INT) {
                    sites[0]++;
                    if (Agent.profile) b.aload(0).getfield(owner,"currentColumn",CD_int)
                        .iload(3).aload(0).getfield(owner,"cells",grid).arraylength()
                        .invokestatic(TIMER,"weatherStart",MethodTypeDesc.of(CD_void,CD_int,CD_int,CD_int));
                    if (!Weather.enabled) return;
                    Label original=b.newLabel();
                    b.aload(0).invokevirtual(CD_Object,"getClass",MethodTypeDesc.of(CD_Class))
                        .ldc(owner).if_acmpne(original);
                    b.aload(0).getfield(owner,"cells",grid).aload(0).getfield(owner,"next",grid)
                        .aload(0).getfield(owner,"currentColumn",CD_int).iload(3)
                        .invokestatic(helper,"compute",MethodTypeDesc.of(CD_boolean,grid,grid,CD_int,CD_int))
                        .ifeq(original);
                    b.aload(0).iload(3).putfield(owner,"currentColumn",CD_int);
                    if (Agent.profile) b.invokestatic(TIMER,"weatherEnd",MTD_void);
                    b.return_();
                    b.labelBinding(original);
                }
                if (e instanceof FieldInstruction f && f.opcode()==Opcode.PUTFIELD && f.name().equalsString("currentColumn")) {
                    sites[1]++;
                    if (Weather.validate) b.aload(0).getfield(owner,"next",grid)
                        .invokestatic(helper,"check",MethodTypeDesc.of(CD_void,grid));
                    if (Agent.profile) b.invokestatic(TIMER,"weatherEnd",MTD_void);
                }
            }));
        if (sites[0]!=1 || sites[1]!=1) throw new IllegalStateException("Unexpected updateCells layout");
        return bytes;
    }

    private static byte[] timers(ClassFile cf,ClassModel model,String name) {
        int[] hooks={0};
        var changed=cf.transformClass(model,ClassTransform.transformingMethodBodies(
            m -> switch (m.methodName().stringValue()) {
                case "traverse","advance","advanceInner","advanceEvenIfPaused","runScripts","super" -> true;
                default -> false;
            }, (b,e) -> {
                if (e instanceof InvokeInstruction call) {
                    String target=call.owner().asInternalName(), method=call.name().stringValue();
                    String desc=call.type().stringValue();
                    if (PLUGIN.equals(name) && target.equals(ROOT+"api/combat/EveryFrameCombatPlugin")
                            && method.equals("advance") && desc.equals("(FLjava/util/List;)V")) {
                        int list=b.allocateLocal(TypeKind.REFERENCE);
                        b.astore(list).dup2().invokestatic(TIMER,"scriptBegin",MethodTypeDesc.of(CD_void,CD_Object,CD_float));
                        b.aload(list).with(e).invokestatic(TIMER,"scriptEnd",MTD_void);
                        hooks[0]++;
                        return;
                    }
                    if (TACTICAL.equals(name)) {
                        int kind=switch(method) {
                            case "getVisibilityLevelTo" -> 0;
                            case "getMaxSensorRangeToDetect" -> 1;
                            case "getDistance" -> 2;
                            default -> -1;
                        };
                        if (kind>=0 && desc.startsWith("(L"+ROOT+"api/campaign/SectorEntityToken;")) {
                            b.dup2().loadConstant(kind).invokestatic(TIMER,"query",
                                MethodTypeDesc.of(CD_void,CD_Object,CD_Object,CD_int));
                            hooks[0]++;
                        }
                    }
                    if (Agent.scripts && target.equals(ROOT+"api/EveryFrameScript") && method.equals("advance")
                            && desc.equals("(F)V") && call.opcode()==Opcode.INVOKEINTERFACE) {
                        b.dup2().invokestatic(TIMER,"scriptBegin",MethodTypeDesc.of(CD_void,CD_Object,CD_float));
                        b.with(e).invokestatic(TIMER,"scriptEnd",MTD_void);
                        hooks[0]++;
                        return;
                    }
                    int slot=-1;
                    if (method.equals("render") && ((target.equals(ROOT+"BaseGameState") && desc.equals("(F)V"))
                            || (target.equals(ROOT+"combat/CombatEngine") && desc.equals("(Z)V")))) {
                        b.aload(0).invokestatic(TIMER,"frame",MethodTypeDesc.of(CD_void,CD_Object));
                        slot=RENDER;
                    } else if (method.equals("advance")) {
                        slot=switch(target) {
                            case ROOT+"BaseGameState" -> CAMPAIGN;
                            case ROOT+"combat/CombatEngine" -> COMBAT;
                            case ROOT+"campaign/econ/Economy" -> ECONOMY;
                            case ROOT+"campaign/BaseLocation",ROOT+"campaign/Hyperspace" -> LOCATION;
                            case ROOT+"api/campaign/ai/CampaignFleetAIAPI" -> AI;
                            default -> -1;
                        };
                    } else if (target.equals(ROOT+"combat/E/A") && method.equals("o00000")
                            && desc.equals("(Lcom/fs/util/container/repo/ObjectRepository;F)V")) slot=COLLISION;
                    if (slot>=0) {
                        b.loadConstant(slot).invokestatic(TIMER,"begin",SLOT).with(e);
                        b.loadConstant(slot).invokestatic(TIMER,"end",SLOT);
                        hooks[0]++;
                        return;
                    }
                }
                b.with(e);
            }));
        Agent.log(name+" timing sites="+hooks[0]);
        return hooks[0]==0 ? null : changed;
    }
}
