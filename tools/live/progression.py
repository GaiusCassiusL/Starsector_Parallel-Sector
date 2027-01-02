"""Count only intervals bounded by two active, advancing observations.
Report coverage drops for gaps, pauses, dialogs and non-advancing battles."""
from pathlib import Path
import csv
import re
import argparse
from math import hypot, isfinite
from hashlib import sha256


def fingerprint(path):
    digest=sha256()
    with path.open("rb") as source:
        for block in iter(lambda:source.read(1024*1024),b""):
            digest.update(block)
    return digest.hexdigest()


def measure(path):
    text=path.read_text(encoding="utf-8")
    if "failed" in text or not re.search(r"end (CampaignState|CombatState) frames=",text):
        raise ValueError("Missing completed trial "+str(path.parent.name))
    wall=active=hyper=paused=gaps=0
    travel=0.0
    max_fleets=max_ships=max_projectiles=max_missiles=0
    last=None
    for line in text.splitlines():
        m=re.match(r"TRIAL (\d+) frame=(\d+) ",line)
        if not m: continue
        kv=dict(re.findall(r"(\w+)=(\S+)",line))
        t=int(m[1])
        campaign="time" in kv
        clock=int(kv["time"]) if campaign else float(kv["elapsed"])
        if kv["paused"] not in ("true","false") or not isfinite(clock):raise ValueError("Invalid clock sample")
        stopped=kv["paused"]=="true"
        in_hyper=kv.get("hyper")=="true"
        position=(float(kv["x"]),float(kv["y"])) if in_hyper else None
        if position and not all(map(isfinite,position)):raise ValueError("Invalid hyperspace coordinates")
        max_fleets=max(max_fleets,int(kv.get("fleets",0)))
        max_ships=max(max_ships,int(kv.get("ships",0)))
        max_projectiles=max(max_projectiles,int(kv.get("projectiles",0)))
        max_missiles=max(max_missiles,int(kv.get("missiles",0)))
        if last:
            dt=t-last[0]
            if dt<=0 or int(m[2])<=last[6]:raise ValueError("Nonmonotonic observation")
            wall+=dt
            if dt>5000 or campaign!=last[4]:gaps+=dt
            elif stopped or last[2] or clock<=last[1]:paused+=dt
            else:
                active+=dt
                if last[3] and in_hyper:
                    hyper+=dt
                    travel+=hypot(position[0]-last[5][0],position[1]-last[5][1])
        last=t,clock,stopped,in_hyper,campaign,position,int(m[2])
    if active==0:raise ValueError("No measured progression")
    return [path.parent.name,wall/1000,active/1000,hyper/1000,paused/1000,gaps/1000,
            max_fleets,max_ships,max_projectiles,max_missiles,round(travel,2)]


def verify(core,root,label,expected):
    if not re.fullmatch(r"r[78]-[a-z0-9-]+",label):raise ValueError(label)
    if fingerprint(core/(label+".jar"))!=expected:
        raise ValueError("Different agent "+label)
    text=(core/(label+"-stderr.txt")).read_text(encoding="utf-8",errors="replace")
    opts=(core/(label+".txt")).read_text(encoding="utf-8-sig").splitlines()
    folder=root/label
    request="-javaagent:"+label+".jar="+label+".properties"
    scenario="-javaagent:Scenario.jar"
    if (opts.count("-Dps.direct="+label)!=1 or opts.count(request)!=1 or opts.count(scenario)!=1
            or opts.index(request)!=opts.index(scenario)+1):
        raise ValueError("Missing direct markers "+label)
    config=fingerprint(core/(label+".properties"))
    profiles=[p.stem for p in Path(__file__).resolve().parents[2].glob("*.properties") if fingerprint(p)==config]
    if len(profiles)!=1: raise ValueError("Unidentified configuration "+label)
    if re.search(r"^TRIAL .+ failed|^Exception in thread|^CPU failed|^\[Parallel Sector\] .*(?:disabled|Skipped |Skip unknown|Startup skipped|mismatches=[1-9]|Falling back)",text,re.M):
        raise ValueError("Runtime failure "+label)
    rollbacks=set(re.findall(r"Atomic transformer pipeline rolled back (\S+)",text))
    if rollbacks-{"org/dark/shaders/util/TextureData"}:raise ValueError("Unexpected rollback "+label)
    for name,prefix in (("trial","TRIAL "),("agent","[Parallel Sector]")):
        lines=[s for s in text.splitlines() if s.startswith(prefix)]
        if not lines or (folder/(name+".log")).read_text(encoding="utf-8").splitlines()!=lines:
            raise ValueError("Evidence does not match "+label)
    version="0.8.0" if label.startswith("r8-") else "0.7.0"
    if f"Parallel Sector {version} | Starsector 0.98.5a-RC10" not in text: raise ValueError("Version "+label)
    hashes=[]
    for suffix in ("frames.csv","gc.log"):
        hashes.append(fingerprint(folder/suffix))
        if hashes[-1]!=fingerprint(core/(label+"-"+suffix)):
            raise ValueError("Raw evidence "+label)
    return [profiles[0],expected,config,fingerprint(core/"Scenario.jar"),*hashes]


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("evidence",type=Path)
    cli.add_argument("output",type=Path)
    cli.add_argument("labels",nargs="+")
    cli.add_argument("--core",type=Path,help="Check the release JAR, launch, error logs and evidence before counting")
    args=cli.parse_args()
    if len(set(args.labels))!=len(args.labels):raise ValueError("Duplicate trial")
    if not all(re.fullmatch(r"[a-z0-9_-]+",label) for label in args.labels):raise ValueError("Trial label")
    rows=[measure(args.evidence/label/"trial.log") for label in args.labels]
    columns="trial sampled_s active_s hyper_s paused_or_static_s gaps_s fleets ships projectiles missiles hyper_sampled_distance".split()
    if args.core:
        digest=fingerprint(Path(__file__).resolve().parents[2]/"dist/ParallelSector.jar")
        columns.extend("profile agent_sha256 profile_sha256 harness_sha256 frames_sha256 gc_sha256".split())
        for row in rows:row.extend(verify(args.core,args.evidence,row[0],digest))
        if len({row[-2] for row in rows})!=len(rows):raise ValueError("Duplicate frame sequence")
    with args.output.open("w",encoding="utf-8",newline="") as file:
        out=csv.writer(file)
        out.writerow(columns)
        out.writerows(rows)
    print("Observed advancing intervals (seconds)",round(sum(r[2] for r in rows),3))
