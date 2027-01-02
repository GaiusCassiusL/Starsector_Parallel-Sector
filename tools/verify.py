"""Parallel Sector integration runner. Pass the game root, never starsector-core."""
from pathlib import Path
import argparse
import csv
import hashlib
import os
import re
import shutil
import subprocess
import tempfile

root = Path(__file__).resolve().parent.parent
parser = argparse.ArgumentParser()
parser.add_argument("game", type=Path)
parser.add_argument("--jdk", type=Path)
parser.add_argument("--chain", action="store_true", help="Reproduce the observed Windows RC10 agent chain")
parser.add_argument("--pack", action="store_true", help="Check pinned Roider Union and AoTD mod adapters")
parser.add_argument("--benchmark", action="store_true")
parser.add_argument("--lookup-benchmark", action="store_true",help="Compare system-name lookup with the Windows agent chain")
parser.add_argument("--mod-benchmark", action="store_true",help="Replay the two optional mod call sites with the Windows launcher agents")
parser.add_argument("--campaign-benchmark", action="store_true",help="Replay relation, system ID and orbit lookups")
parser.add_argument("--grids", type=Path, help="Optional directory created by grids.py")
parser.add_argument("--steps", type=int, default=1200)
args = parser.parse_args()
if args.campaign_benchmark and not (args.chain and args.pack):
    parser.error("--campaign-benchmark needs --chain and --pack")
if args.lookup_benchmark and not args.chain:
    parser.error("--lookup-benchmark needs --chain")
if args.mod_benchmark and not (args.chain and args.pack):
    parser.error("--mod-benchmark needs --chain and --pack")
game = args.game.resolve()
core = game / "starsector-core"
jdk = (args.jdk or game / "jdk-28+29").resolve()
java = str(jdk / "bin" / "java")
javac = str(jdk / "bin" / "javac")
jar = root / "dist" / "ParallelSector.jar"
grids = sorted(args.grids.resolve().glob("*.grid")) if args.grids else []
if args.grids and not grids:
    parser.error("No .grid files")
work = root / "work"
work.mkdir(exist_ok=True)
out = Path(tempfile.mkdtemp(dir=work, prefix="verify-"))
print("Results:", out, flush=True)
for i in range(2):
    subprocess.run([java, "Build.java"], check=True, cwd=root)
    digest = hashlib.sha256(jar.read_bytes()).hexdigest()
    if i and previous != digest:
        raise RuntimeError("Build output changed")
    previous = digest
print("Repeat build sha256", digest, flush=True)
if os.name=="nt":
    subprocess.run(["pwsh","-NoProfile","-File",str(root/"test"/"LauncherTest.ps1"),"-Fixture",str(out/"launcher")],check=True)
classes = out / "classes"
classes.mkdir()
cp = os.pathsep.join(map(str, [classes, jar, core / "*"]))
subprocess.run([javac, "-encoding", "UTF-8", "-cp", cp, "-d", classes, *sorted((root / "test").glob("*.java"))], check=True)
platform = "windows" if os.name == "nt" else "linux"
base = ["--enable-native-access=ALL-UNNAMED", "-Djava.library.path="+str(core / "native" / platform),
        "-XX:+UseShenandoahGC", "-Dsteps="+str(args.steps)]
def option(mode):
    if mode=="original": return []
    if mode=="bare": return ["-javaagent:"+str(jar)]
    return ["-javaagent:"+str(jar)+"="+str(root / (mode+".properties"))]

def execute(label, opts, cwd=out):
    log = out / (label+".log")
    with log.open("wb") as f:
        result = subprocess.run([java,*opts], cwd=cwd, stdout=f, stderr=subprocess.STDOUT)
    text = log.read_text(encoding="utf-8",errors="replace")
    if result.returncode or label!="unknown-version" and re.search(r"\[ERROR\]|\[Parallel Sector\] (Skipped |Startup skipped|Unrecognized|Profiling unavailable|Timers disabled)",text):
        raise RuntimeError(f"Failure in {label}, see {log}\n{text[-1200:]}")
    # Equivalence and GridTest load an untouched comparison copy in another loader.
    for target in re.findall(r"\[Parallel Sector\] Skip unknown class or loader: (\S+)",text):
        oracle=target.endswith("/HyperspaceAutomaton") and label.startswith(("parallelsector.Safety-","Equivalence-"))
        oracle|=target.endswith("/G$o") and label.startswith(("GridTest-","chain-"))
        if not oracle: raise RuntimeError(f"Unexpected skip of {target} in {label}")
    if "Safety" not in label and re.search(r"mismatches=[1-9]|\[Parallel Sector\] .*(disabled|mismatch\.)",text):
        raise RuntimeError(f"Validation failed, see {log}")
    print("OK",label,flush=True)
    return text

def run(name, mode, params=(),tag=""):
    label=name+"-"+mode+tag
    text=execute(label,[*base,*option(mode),"-cp",cp,name,*params])
    if mode!="original" and "Safety" not in name and name!="ProfileTest" and "[Parallel Sector] Verified" not in text:
        raise RuntimeError("Expected transformation missing: "+label)
    return text

def report(label,cwd):
    file=max(cwd.glob("parallel-sector/*/session.jfr"), key=lambda p:p.stat().st_mtime_ns)
    return execute(label,["-jar",jar,file],cwd)

for mode in ("optimized","validate"):
    run("Equivalence",mode,grids)
    run("GridTest","grid" if mode=="optimized" else mode)
    run("AnglesTest","angles" if mode=="optimized" else mode)
    run("parallelsector.Safety",mode)
run("Stress","validate")
for mode in ("ahead","ahead-validate"):
    text=execute("lookahead-"+mode,[*base,*option(mode),"-cp",cp,"parallelsector.LookAhead"])
    counts=re.search(r"lookahead issued=\d+ hits=(\d+) cells=\d+ stale=(\d+) late=(\d+)",text)
    if not counts or "Lookahead OK" not in text or not all(int(x)>=n for x,n in zip(counts.groups(),(1,3,1))):
        raise RuntimeError("Missing hit, stale input or late worker coverage")
    run("Equivalence",mode,grids)
run("Stress","ahead-validate")
run("ProfileTest","profile")
summary=report("profile-report",out)
if "120 loop intervals" not in summary or "script calls 120" not in summary:
    raise RuntimeError("Incomplete JFR profile")
execute("unknown-version",[*option("profile"),"-cp",os.pathsep.join(map(str,[classes,jar])),"ProfileTest"])
if "Unrecognized engine" not in (out/"unknown-version.log").read_text():
    raise RuntimeError("No version skip")

def chain():
    # Reconstruct only the observed chain from copies. No game launcher, mods
    # directory links, installed cache, game logs, save path or AFAP snapshot reused.
    lab=out/"lab"
    dest=lab/"starsector-core"
    dest.mkdir(parents=True)
    (lab/"saves").mkdir()
    (lab/"screenshots").mkdir()
    def copy(rel):
        target=lab/rel
        target.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(game/rel,target)
    for part in ("starsector-core","mikohime","mikohime/configurator/shared/java28","mikohime/windows"):
        for src in (game/part).glob("*"):
            if src.suffix.lower() in (".jar",".dll"):
                copy(src.relative_to(game))
    afap="mods/AFAP-0.5.0-rc1"
    spp="mods/StarsectorPrepatcher-0.25.0-rc1"
    nex="mods/Nexerelin-0.12.3d/jars/ExerelinCore.jar"
    for rel in [afap+"/agent/AFAPAgent.jar", afap+"/mod_info.json", afap+"/afap.properties",
                spp+"/agent/StarsectorPrepatcherAgent.jar",spp+"/jars/StarsectorPrepatcherBootstrap.jar",
                spp+"/mod_info.json",spp+"/prepatcher.properties",nex]:
        copy(rel)
    if re.search(r"(?m)^cacheDir=.+$", (lab/afap/"afap.properties").read_text()):
        raise ValueError("Refusing to reuse an external AFAP cache")
    (lab/"mods/enabled_mods.json").write_text('{"enabledMods":["afap","starsector_prepatcher"]}')
    lines=(game/"Miko_Simple.txt").read_text(encoding="utf-8-sig").splitlines()
    opens=[s for s in lines if re.fullmatch(r"--add-opens=[\w./]+=ALL-UNNAMED",s)]
    cp_line=next(s for s in lines if s.startswith("-classpath ")).split(" ",1)[1].strip().split(";")
    for dep in cp_line:
        path=(dest/dep).resolve()
        if not path.is_relative_to(lab) or not path.is_file():
            raise ValueError("Classpath outside lab or missing: "+dep)
    classpath=os.pathsep.join([*cp_line,str(classes),str(jar),"../"+nex])
    agents=["-javaagent:../mikohime/configurator/shared/java28/logging.jar",
        "-javaagent:fr-resource-cache-agent.jar=gameRoot=.,installRoot=..,cacheDir=../fr-resource-cache,flushDelaySeconds=30,maxFileSize=1048576",
        "-javaagent:fr.jar","-javaagent:../"+afap+"/agent/AFAPAgent.jar"]
    for mode in ("original","bare","ParallelSector","validate","optimized","profile","measured"):
        label="chain-"+mode
        text=execute(label,[*opens,"--enable-native-access=ALL-UNNAMED","-Djava.library.path=../mikohime/windows",
            "-DinspectEntities=true","-Dsteps="+str(args.steps),*agents,*option(mode),
            *(["-DtestNames=true"] if mode not in ("original","profile") else []),
            "-javaagent:../"+spp+"/agent/StarsectorPrepatcherAgent.jar",
            "-Dcom.fs.starfarer.settings.paths.mods=../mods","-Dcom.fs.starfarer.settings.paths.saves=../saves",
            "-Dcom.fs.starfarer.settings.paths.logs=.","-cp",classpath,"Chain"],dest)
        patches=sorted(re.findall(r"\bAPPLIED ([^:\n]+):",text))
        if mode=="original":
            control=patches
        if not patches or patches!=control or "Chain OK" not in text or "System lookup OK" not in text:
            raise RuntimeError("Prepatcher difference: "+label)
        print(len(patches),"Prepatcher applications, matched",flush=True)
        if mode in ("validate","profile","measured"):
            summary=report(label+"-report",dest)
            if "ReinitScreenScript" not in summary or "script calls 240" not in summary:
                raise RuntimeError("Missing script attribution")
        if mode!="original":
            expected={"bare":2,"ParallelSector":2,"validate":11,"optimized":2,"profile":9,"measured":9}[mode]
            if text.count("[Parallel Sector] Verified ")!=expected:
                raise RuntimeError("Instrumentation coverage changed: "+label)
            if mode in ("bare","ParallelSector") and not all(s in text for s in (
                    "weather=parallel profile=false", "Weather lookahead=true marketLists=off",
                    "Angles=off grid=off systems=cache roider=off fleetViews=off demandSources=off",
                    "Verified com/fs/starfarer/campaign/CampaignEngine", "Verified com/fs/starfarer/api/impl/campaign/terrain/HyperspaceAutomaton")):
                raise RuntimeError("Unexpected campaign defaults")
    if args.pack:
        for profile in ("balanced-shadow","balanced","adaptive-shadow","adaptive"):
            text=execute("batches-"+profile,[*opens,"--enable-native-access=ALL-UNNAMED","-Dps.requireTimer=true",
                "-Djava.library.path=../mikohime/windows",*agents,*option(profile),
                "-javaagent:../"+spp+"/agent/StarsectorPrepatcherAgent.jar",
                "-Dcom.fs.starfarer.settings.paths.mods=../mods","-Dcom.fs.starfarer.settings.paths.saves=../saves",
                "-Dcom.fs.starfarer.settings.paths.logs=.","-cp",classpath,"BatchTest"],dest)
            if "Native timer verified" not in text or "Batch predictions OK" not in text or not all("Verified com/fs/starfarer/"+n in text
                    for n in ("campaign/rules/Memory","loading/specs/HullVariantSpec","campaign/CircularOrbit",
                              "campaign/CampaignEngine","prototype/Utils","combat/E/G","combat/E/A")):
                raise RuntimeError("Incomplete batch checks")
            if profile.startswith("adaptive") and not all(s in text for s in (
                    "Sweep predictions OK","Adaptive predictions OK","Market index OK",
                    "APPLIED economyGroupIndexReachEconomy to com/fs/starfarer/campaign/econ/reach/ReachEconomy",
                    "Verified com/fs/starfarer/campaign/econ/reach/ReachEconomy","Verified com/fs/starfarer/campaign/ai/TacticalModule",
                    "APPLIED fleetEncounterGeometry to com/fs/starfarer/campaign/BaseLocation",
                    "Verified com/fs/starfarer/campaign/econ/reach/CommodityMarketData$o",
                    "detected=true", "adaptive=true")):
                raise RuntimeError("Incomplete adaptive checks")
            if profile=="adaptive" and not all(s in text for s in ("Fleet loop snapshots OK",
                    "Verified com/fs/starfarer/campaign/fleet/CampaignFleet",
                    "APPLIED emptyMemoryAdvanceFastPath to com/fs/starfarer/campaign/rules/Memory",
                    "APPLIED hyperspacePointGroups to com/fs/starfarer/campaign/rules/Memory",
                    "APPLIED fleetSensorSelection to com/fs/starfarer/campaign/fleet/CampaignFleet")):
                raise RuntimeError("Missing fleet buffer checks")
        for mode in ("fleet-shadow","fleet","fault"):
            profile="fleet-shadow" if mode=="fault" else mode
            label="FleetSafety" if mode=="fault" else "search-"+mode
            text=execute(label,[*opens,"--enable-native-access=ALL-UNNAMED",
                "-Djava.library.path=../mikohime/windows",*agents,*option(profile),
                "-javaagent:../"+spp+"/agent/StarsectorPrepatcherAgent.jar",
                "-Dcom.fs.starfarer.settings.paths.mods=../mods","-Dcom.fs.starfarer.settings.paths.saves=../saves",
                "-Dcom.fs.starfarer.settings.paths.logs=.","-cp",classpath,"FleetSearchTest",mode],dest)
            if ("Fleet predictions OK" not in text or not all(
                    "Verified com/fs/starfarer/campaign/"+name in text for name in ("BaseCampaignEntity","ai/TacticalModule"))
                    or mode=="fault" and ("mismatches=1" not in text or "Fleet search disabled:" not in text)):
                raise RuntimeError("Missing fleet search coverage")
        for profile,budget in (("paced",20),("fast",60)):
            text=execute("frame-pacing-"+profile,[*opens,"--enable-native-access=ALL-UNNAMED",
                "-Djava.library.path=../mikohime/windows",*agents,*option(profile),
                "-javaagent:../"+spp+"/agent/StarsectorPrepatcherAgent.jar",
                "-Dcom.fs.starfarer.settings.paths.mods=../mods","-Dcom.fs.starfarer.settings.paths.saves=../saves",
                "-Dcom.fs.starfarer.settings.paths.logs=.","-cp",classpath,"parallelsector.PacingTest",str(budget)],dest)
            if "Frame pacing OK" not in text or "Verified com/genir/renderer/overrides/Sync" not in text:
                raise RuntimeError("Missing Fast Rendering wait tests")
        for mode in ("original","next-shadow","next"):
            text=execute("campaign-"+mode,[*opens,"--enable-native-access=ALL-UNNAMED",
                "-Djava.library.path=../mikohime/windows",*agents,*option(mode),
                "-javaagent:../"+spp+"/agent/StarsectorPrepatcherAgent.jar",
                "-Dcom.fs.starfarer.settings.paths.mods=../mods","-Dcom.fs.starfarer.settings.paths.saves=../saves",
                "-Dcom.fs.starfarer.settings.paths.logs=.","-cp",classpath,"CampaignTest"],dest)
            if ("Campaign calls OK" not in text or mode!="original" and not all(
                    "Verified com/fs/starfarer/campaign/"+name in text for name in ("BaseCampaignEntity","FactionManager","StarSystem"))
                    or mode=="next-shadow" and not re.search(r"System IDs checked=[1-9]\d* hits=[1-9]\d* mismatches=0",text)
                    or mode=="next-shadow" and not re.search(r"Relation keys checked=[1-9]\d* hits=[1-9]\d* mismatches=0",text)):
                raise RuntimeError("Missing campaign checks")
            patches=sorted(re.findall(r"\bAPPLIED ([^:\n]+):",text))
            if mode=="original":
                campaign_control=patches
            if not patches or patches!=campaign_control:
                raise RuntimeError("Campaign Prepatcher difference: "+mode)
            print(len(patches),"campaign Prepatcher applications, matched",flush=True)
        for mode in ("original","mod-shadow","mod-experiment"):
            text=execute("market-"+mode,[*opens,"--enable-native-access=ALL-UNNAMED",
                "-Djava.library.path=../mikohime/windows",*agents,*option(mode),
                "-javaagent:../"+spp+"/agent/StarsectorPrepatcherAgent.jar",
                "-Dcom.fs.starfarer.settings.paths.mods=../mods","-Dcom.fs.starfarer.settings.paths.saves=../saves",
                "-Dcom.fs.starfarer.settings.paths.logs=.","-cp",classpath,"MarketTest"],dest)
            if ("Market snapshot OK" not in text or mode!="original" and
                    "Verified com/fs/starfarer/campaign/econ/Market" not in text or
                    mode=="mod-shadow" and "Market lists validated=10" not in text):
                raise RuntimeError("Missing market snapshot coverage")
        for mode in ("mod-shadow","mod-experiment"):
            label="views-"+mode
            text=execute(label,[*opens,"--enable-native-access=ALL-UNNAMED",
                "-Djava.library.path=../mikohime/windows",*agents,*option(mode),
                "-javaagent:../"+spp+"/agent/StarsectorPrepatcherAgent.jar",
                "-Dcom.fs.starfarer.settings.paths.mods=../mods","-Dcom.fs.starfarer.settings.paths.saves=../saves",
                "-Dcom.fs.starfarer.settings.paths.logs=.","-cp",classpath,"FleetViewsTest",
                "validate" if mode=="mod-shadow" else "live"],dest)
            if "Live fleet views OK" not in text or "Verified com/fs/util/container/repo/ObjectRepository" not in text:
                raise RuntimeError("Missing repository and live view checks")
        if args.campaign_benchmark:
            rows=[]
            expected={}
            for i in range(3):
                for mode in (("original","next") if i%2==0 else ("next","original")):
                    text=execute(f"paths-{i}-{mode}",[*opens,"--enable-native-access=ALL-UNNAMED",
                        "-Djava.library.path=../mikohime/windows","-XX:+UseShenandoahGC",*agents,*option(mode),
                        "-javaagent:../"+spp+"/agent/StarsectorPrepatcherAgent.jar",
                        "-Dcom.fs.starfarer.settings.paths.mods=../mods","-Dcom.fs.starfarer.settings.paths.saves=../saves",
                        "-Dcom.fs.starfarer.settings.paths.logs=.","-cp",classpath,"CampaignBench"],dest)
                    values=[line.split(",")[1:] for line in text.splitlines() if line.startswith("PATH,")]
                    if [v[0] for v in values]!=["relation","systemId","orbit"]:
                        raise RuntimeError("Missing campaign benchmark")
                    if mode=="next" and not all("Verified com/fs/starfarer/campaign/"+name in text
                            for name in ("FactionManager","StarSystem","BaseCampaignEntity")):
                        raise RuntimeError("Missing campaign benchmark transformations")
                    for row in values:
                        if expected.setdefault(row[0],row[-1])!=row[-1]:raise RuntimeError("Campaign replay output changed")
                        rows.append([i,mode,*row])
            with (out/"CampaignBench.csv").open("w",newline="") as f:
                writer=csv.writer(f)
                writer.writerow(["sample","mode","path","median_ns","bytes_per_call","digest"])
                writer.writerows(rows)
        if args.mod_benchmark:
            rows=[]
            expected={}
            for i in range(3):
                text=execute(f"adapters-{i}",[*opens,"--enable-native-access=ALL-UNNAMED",
                    "-Djava.library.path=../mikohime/windows","-XX:+UseShenandoahGC",*agents,*option("mod-experiment"),
                    "-javaagent:../"+spp+"/agent/StarsectorPrepatcherAgent.jar",
                    "-Dcom.fs.starfarer.settings.paths.mods=../mods","-Dcom.fs.starfarer.settings.paths.saves=../saves",
                    "-Dcom.fs.starfarer.settings.paths.logs=.","-cp",classpath,"ModBench",str(i),*fixture],dest)
                values=[line.split(",")[1:] for line in text.splitlines() if line.startswith("BENCH,")]
                if len(values)!=5:raise RuntimeError("Missing mod comparison")
                for row in values:
                    if expected.setdefault(row[1],row[-1])!=row[-1]:raise RuntimeError("Mod replay output changed")
                rows.extend(values)
            with (out/"ModBench.csv").open("w",newline="") as f:
                writer=csv.writer(f)
                writer.writerow(["sample","fixture","mode","median_ns","p95_ns","bytes_per_pass","digest"])
                writer.writerows(rows)
    if args.lookup_benchmark or args.benchmark:
        rows=[]
        for i in range(3):
            for mode in (("systems","original") if i==1 else ("original","systems")):
                text=execute(f"systems-{i}-{mode}",[*opens,"--enable-native-access=ALL-UNNAMED",
                    "-Djava.library.path=../mikohime/windows","-XX:+UseShenandoahGC","-DbenchSystems=true",
                    *agents,*option(mode),"-javaagent:../"+spp+"/agent/StarsectorPrepatcherAgent.jar",
                    "-Dcom.fs.starfarer.settings.paths.mods=../mods","-Dcom.fs.starfarer.settings.paths.saves=../saves",
                    "-Dcom.fs.starfarer.settings.paths.logs=.","-cp",classpath,"SystemsTest"],dest)
                data=next(line.split(",") for line in text.splitlines() if line.startswith("500,"))
                if rows and data[-1]!=rows[0][-1]:
                    raise RuntimeError("System lookup output changed")
                if mode=="systems" and "Verified com/fs/starfarer/campaign/CampaignEngine" not in text:
                    raise RuntimeError("Missing lookup transformation")
                rows.append([i,mode,*data])
        with (out/"SystemsTest.csv").open("w",newline="") as f:
            writer=csv.writer(f)
            writer.writerow(["sample","mode","systems","median_ns","p95_ns","bytes_per_lookup","digest"])
            writer.writerows(rows)

if args.pack:
    mods=game/"mods"
    fixture=[mods/"Roider Union-2.3.2/jars/RoiderUnion.jar",
        mods/"zz AoTD - Theory of Toolbox - Scheduler Fork-2.0.2-spp3/jars/AoTDToolboxTheory.jar",
        mods/"Ashlib-2.3.1/jars/ashlib.jar"]
if args.chain:
    chain()
if args.pack:
    for mode in ("mod-shadow","mod-experiment","balanced-shadow","balanced"):
        text=run("ModTest",mode,fixture)
        if mode=="balanced-shadow" and not re.search(r"Direct market reads=[1-9]\d*",text):
            raise RuntimeError("No direct market reads in validation")
        if ("Demand oracle OK" not in text or "Fleet oracle OK" not in text or "Wrapped list OK" not in text or
                "Verified roiderUnion/hullmods/PhasenetTowScriptAdder" not in text or
                "Verified data/kaysaar/aotd/tot/events/AoTDTradeDemandEvent" not in text):
            raise RuntimeError("Missing pinned mod adapter coverage in "+mode)
if grids and (args.benchmark or args.lookup_benchmark):
    text=run("WorkerLoad","parallel",[grids[0]])
    lines=[s for s in text.splitlines() if s.startswith(("thread,","caller,","PS-weather-"))]
    (out/"WorkerLoad.csv").write_text("\n".join(lines)+"\n")
if args.benchmark:
    def table(name, modes, matcher, params, labels):
        results=[]
        for i,(p,label) in enumerate(zip(params,labels)):
            for mode in modes[i%len(modes):]+modes[:i%len(modes)]:
                text=run(name,mode,p,"-"+label)
                rows=[line.split(",") for line in text.splitlines() if re.match(matcher,line)]
                if len(rows)<2:
                    raise RuntimeError("No CSV for "+name)
                header=rows[0]
                if mode==modes[i%len(modes)]:
                    hashes=[row[-1] for row in rows[1:]]
                if hashes!=[row[-1] for row in rows[1:]]:
                    raise RuntimeError("Output digest changed")
                results.extend([[label,mode,*row] for row in rows[1:]])
        with (out/(name+".csv")).open("w",newline="") as f:
            writer=csv.writer(f)
            writer.writerow(["sample","mode",*header])
            writer.writerows(results)
    table("Replay",["original","serial","parallel"],r"^(width,|\d+,)",
          [[g] for g in grids] or [[]],[g.stem for g in grids] or ["synthetic"])
    table("GridBench",["original","grid"],r"^(objects,|\d+,)",[[]]*3,["0","1","2"])
    table("AnglesTest",["original","angles"],r"^(method|normalizeAngle|getAngleDiff|getCurrMaxAt),",[[]]*3,["0","1","2"])
print("All checks passed:",out)
