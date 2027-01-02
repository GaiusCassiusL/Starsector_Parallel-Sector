"""Validate a direct comparison before deleting the isolated copy. No game or save names in output."""
import argparse
import csv
from hashlib import sha256
from pathlib import Path
import re
from fps import extract

LEGACY7="7ca995dc64873003d782da40b961d2c561f5b687b2cafaf59b736d1c4727b087"

def digest(file):
    return sha256(file.read_bytes()).hexdigest()

def audit(core,evidence,group,start,stop,reference):
    label,profile=group.split("=")
    if not all(re.fullmatch(r"[a-z0-9_-]+",v) for v in (label,profile)):
        raise ValueError("Unsafe label or profile")
    args=(core/(label+".txt")).read_text(encoding="utf-8-sig").splitlines()
    ours="-javaagent:"+label+".jar="+label+".properties"
    control=profile=="original"
    if args.count(ours)!=int(not control) or args.count("-javaagent:Scenario.jar")!=1 or args.count("-Dps.direct="+label)!=1:
        raise ValueError("Agent order or count "+label)
    if not control and args.index(ours)!=args.index("-javaagent:Scenario.jar")+1:
        raise ValueError("Unexpected agent order")
    norm=[s.replace(label+"-gc.log","trial-gc.log") for s in args if s not in (ours,"-Dps.direct="+label)]
    trial=(evidence/label/"trial.log").read_text(encoding="utf-8")
    log=core/(label+"-stderr.txt")
    lines=log.read_text(encoding="utf-8",errors="replace").splitlines()
    messages=[s for s in lines if s.startswith("[Parallel Sector]")]
    status="\n".join(messages)
    if sorted(s for s in lines if s.startswith("DIRECT "))!=[
        "DIRECT com/fs/starfarer/BaseGameState markers=1","DIRECT com/fs/starfarer/combat/CombatState markers=1"]:
        raise ValueError("Missing direct timing markers "+label)
    if trial.splitlines()!=[s for s in lines if s.startswith("TRIAL ")]:
        raise ValueError("Trial log does not match "+label)
    for stem in ("frames.csv","gc.log"):
        if digest(core/(label+"-"+stem))!=digest(evidence/label/stem):
            raise ValueError("Measurement copy does not match "+label)
    if messages and (label.startswith(("r7-","r8-")) or profile in ("balanced","balanced-shadow","combat","combat-shadow","timer")):
        if (evidence/label/"agent.log").read_text(encoding="utf-8").splitlines()!=messages:
            raise ValueError("Agent log does not match "+label)
    if bool(messages)==control or re.search(r"Skipped|Skip unknown|disabled|mismatches=[1-9]|profile=true|Startup skipped|fallback=[1-9]",status):
        raise ValueError("Agent coverage or error "+label)
    stats=extract(evidence,label,start,stop)[0]
    campaign="end CampaignState" in trial
    state=re.findall(r"frame=1 paused=(\w+) time=(-?\d+) hyper=(\w+) fleets=(\d+)",trial)
    if campaign and (len(state)!=1 or stats[-3]!=0 or int(stats[-2])<=0 or
                     ("-Dps.fastForward=true" in args)!=("requested campaign fast forward" in trial)):
        raise ValueError("Campaign progression "+label)
    if not campaign and ("end CombatState" not in trial or "paused=false ships=" not in trial):
        raise ValueError("Combat progression "+label)
    for key,item in [("settings",norm),("state",state),("campaign",campaign)]:
        if reference.setdefault(key,item)!=item:
            raise ValueError("Different "+key+" for "+label)
    jar=config=""
    if not control:
        jar=digest(core/(label+".jar"))
        config=digest(core/(label+".properties"))
        role="previous" if profile=="previous" else "agent"
        if label.startswith("r8-"):
            if jar==LEGACY7: role="legacy7"
            version="0.7.0" if role=="legacy7" else "0.8.0"
            if f"Parallel Sector {version} | Starsector 0.98.5a-RC10" not in status:
                raise ValueError("Unexpected agent version "+label)
            rollbacks=set(re.findall(r"Atomic transformer pipeline rolled back (\S+)","\n".join(lines)))
            if rollbacks-{"org/dark/shaders/util/TextureData"}:raise ValueError("Patch conflict "+label)
        if jar=="1bf0cd5a775087815fafc36e49490284e653b33ac3a8e6df3fdda65a76478266":
            role="legacy6"
        if reference.get("batchComparison") and profile=="paced":
            if jar!="2492d3f5c3109d15367000d5aff81dbd22617859148962858f040ebab384670f":
                raise ValueError("Expected archived 0.5.0 paced for "+label)
            role="legacy5"
        if reference.get("fleetComparison") and profile=="paced" and jar=="860dd42cc4401590e924f14b1e7b4c0446968c54bf150b03dd4d816d7310cfac":
            role="legacy4"
        if role=="previous" and jar!="708022998e3eaa4418745e800bc4c73012b166bfa6b11a69e29a2768a4ab483c":
            raise ValueError("Not the archived 0.3.0 build")
        if reference.setdefault(role,jar)!=jar or reference.setdefault("profile:"+profile,config)!=config:
            raise ValueError("Mixed builds or profile versions "+label)
        if config!=digest(Path(__file__).resolve().parents[2]/(profile+".properties")):
            raise ValueError("Profile is mislabeled "+label)
        settings=dict(line.strip().split("=",1) for line in (core/(label+".properties")).read_text().splitlines()
                      if line.strip() and not line.lstrip().startswith(("#","!")))
        targets={"weather":"api/impl/campaign/terrain/HyperspaceAutomaton","systems":"campaign/CampaignEngine",
                 "grid":"combat/E/G$o","angles":"api/util/Misc","marketLists":"campaign/econ/Market",
                 "relationKeys":"campaign/FactionManager","entityDispatch":"campaign/BaseCampaignEntity",
                 "systemIds":"campaign/StarSystem",
                 "fleetSearch":"campaign/ai/TacticalModule",
                 "fleetBuffers":"campaign/fleet/CampaignFleet",
                 "marketBatch":"campaign/econ/reach/CommodityMarketData$o",
                 "framePacing":"com/genir/renderer/overrides/Sync",
                 "roider":"roiderUnion/hullmods/PhasenetTowScriptAdder","fleetViews":"com/fs/util/container/repo/ObjectRepository",
                 "demandSources":"data/kaysaar/aotd/tot/events/AoTDTradeDemandEvent"}
        expected={name if key in ("framePacing","roider","fleetViews","demandSources") else "com/fs/starfarer/"+name
                  for key,name in targets.items() if settings.get(key,"off") not in ("off","false")}
        if settings.get("adaptiveScheduling")=="true" and "detected=true] adaptive=true" not in status:
            raise ValueError("Topology detection "+label)
        if (label.startswith("r8-") and role=="agent" and settings.get("adaptiveScheduling")=="true"
                and settings.get("marketLists","off")!="off" and settings.get("systemIds","off")!="off"):
            expected.add("com/fs/starfarer/campaign/econ/reach/ReachEconomy")
            if campaign:
                for patch in ("economyGroupIndexReachEconomy","fleetSensorSelection","emptyMemoryAdvanceFastPath",
                              "hyperspacePointGroups","fleetEncounterGeometry"):
                    if not any("APPLIED "+patch+" to " in line for line in lines):
                        raise ValueError("Missing launcher patch "+patch)
                if not re.search(r"Fleet schedule scheduled=[1-9]\d* claimed=[1-9]\d*",status):
                    raise ValueError("No advanced fleet scheduling "+label)
                rates=re.search(r"Orbit rates hits=([1-9]\d*) checked=(\d+)",status)
                if not rates or settings.get("orbitBatch")=="validate" and rates[1]!=rates[2]:
                    raise ValueError("Orbit rate coverage "+label)
                if settings.get("marketLists")=="validate" and not re.search(r"Location index checked=[1-9]\d* mismatches=0",status):
                    raise ValueError("Location index coverage "+label)
        if settings.get("marketBatch","off")!="off" and campaign:
            if not re.search(r"Market batches=[1-9]\d* .* hostile=[1-9]\d* ",status):
                raise ValueError("No market work "+label)
            if settings.get("marketBatch")=="validate" and not re.search(r"Market batches=.* checked=[1-9]\d* ",status):
                raise ValueError("Missing market comparisons "+label)
        if settings.get("projectileSweeps")=="true" and not campaign and "Sweep batches=" not in status:
            raise ValueError("Missing projectile sweep statistics "+label)
        if settings.get("fleetSearch","off")!="off":
            expected.add("com/fs/starfarer/campaign/BaseCampaignEntity")
            if campaign and not re.search(r"Fleet search submitted=[1-9]\d* .* hits=[1-9]\d* checked=\d+ accepted=[1-9]\d* ",status):
                raise ValueError("Missing tactical worker hits "+label)
        if settings.get("campaignLoops")=="true":
            expected.update(("com/fs/starfarer/campaign/rules/Memory","com/fs/starfarer/loading/specs/HullVariantSpec"))
        if settings.get("orbitBatch","off")!="off":
            expected.update(("com/fs/starfarer/campaign/CampaignEngine","com/fs/starfarer/campaign/CircularOrbit",
                             "com/fs/starfarer/prototype/Utils"))
            if campaign and not re.search(r"Orbit batches issued=[1-9]\d* .* hits=[1-9]\d* ",status):
                raise ValueError("No orbit hits "+label)
        if settings.get("combatBatch","off")!="off":
            expected.update(("com/fs/starfarer/combat/E/A","com/fs/starfarer/combat/E/G"))
            if not campaign and not re.search(r"Combat batches issued=[1-9]\d* .* hits=[1-9]\d* ",status):
                raise ValueError("No combat hits "+label)
        if settings.get("preciseTimer")=="true" and ("High resolution limiter timer available" not in status
                or "Falling back to standard limiter" in status):
            raise ValueError("Unexpected timer fallback "+label)
        actual=re.findall(r"\[Parallel Sector\] Verified (\S+)",status)
        if sorted(expected)!=sorted(actual): raise ValueError("Unexpected hooks for "+label)
        if campaign and settings.get("weatherLookahead")=="true":
            if not re.search(r"Weather lookahead issued=\d+ hits=[1-9]\d* ",status):
                raise ValueError("No accepted worker results "+label)
    return [label,profile,jar,config,digest(core/"Scenario.jar"),digest(evidence/label/"frames.csv")]

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    for name in ("core","evidence","output"): parser.add_argument(name,type=Path)
    parser.add_argument("start",type=int)
    parser.add_argument("stop",type=int)
    parser.add_argument("groups",nargs="+",help="label=profile")
    args=parser.parse_args()
    ref={"fleetComparison":any(g.endswith(("=fleet","=fleet-shadow")) for g in args.groups)}
    ref["batchComparison"]=any(g.endswith(("=balanced","=balanced-shadow")) for g in args.groups)
    if any(g.startswith(("r7-","r8-")) for g in args.groups) or any(g.endswith(("=balanced","=balanced-shadow","=combat","=combat-shadow","=timer")) for g in args.groups):
        ref["agent"]=digest(Path(__file__).resolve().parents[2]/"dist"/"ParallelSector.jar")
    rows=[audit(args.core,args.evidence,g,args.start,args.stop,ref) for g in args.groups]
    shadow_only=len(rows)==1 and rows[0][1] in ("balanced-shadow","combat-shadow","adaptive-shadow","sweep-shadow")
    if (len({r[0] for r in rows})!=len(rows) or not any(r[2] and r[2]==ref.get("agent") for r in rows) or
        not (shadow_only or any(r[1]=="original" for r in rows) or ref.get("previous") or ref.get("legacy4") or ref.get("legacy5") or ref.get("legacy6") or ref.get("legacy7")) or
        ref.get("agent") in (ref.get("previous"),ref.get("legacy4"),ref.get("legacy5"),ref.get("legacy6"),ref.get("legacy7"))):
        raise ValueError("Expected distinct controls and candidates")
    with args.output.open("w",newline="",encoding="utf-8") as f:
        writer=csv.writer(f)
        writer.writerow("trial profile agent_sha256 profile_sha256 harness_sha256 frames_sha256".split())
        writer.writerows(rows)
    print("Verified separate shadow run" if shadow_only else f"Verified {len(rows)} trials with matching arguments and one candidate build")
