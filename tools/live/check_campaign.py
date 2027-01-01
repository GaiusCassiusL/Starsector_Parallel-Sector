"""Validate direct campaign trial coverage and compute paired changes.

Run from the project root after generating CampaignFPS.csv. No game needed.
"""
from pathlib import Path
import csv
import re
import sys
from statistics import mean

evidence,summary=map(Path,sys.argv[1:])
with summary.open(encoding="utf-8") as f:
    samples=[r for r in csv.DictReader(f) if r["from_s"]=="10" and r["to_s"]=="130"]
baseline=None
groups={}
engine={"com/fs/starfarer/api/impl/campaign/terrain/HyperspaceAutomaton","com/fs/starfarer/campaign/CampaignEngine"}
extras={"com/fs/util/container/repo/ObjectRepository","data/kaysaar/aotd/tot/events/AoTDTradeDemandEvent",
        "roiderUnion/hullmods/PhasenetTowScriptAdder"}
for row in samples:
    label=row["trial"]
    if not re.fullmatch("rate-[abc][1-9]",label): raise ValueError(label)
    group=label[5]
    log_root=evidence/label
    trial=(log_root/"trial.log").read_text(encoding="utf-8")
    if "failed" in trial or "fast forward" in trial or "end CampaignState" not in trial:
        raise ValueError("Expected a completed normal speed trial "+label)
    active=re.findall(r"frame=1 paused=(\w+) time=(-?\d+) hyper=(\w+) fleets=(\d+)",trial)
    if len(active)!=1:raise ValueError("Missing starting state "+label)
    if baseline is None:baseline=active[0]
    if active[0]!=baseline:raise ValueError("Starting states differ "+label)
    if int(row["paused_samples"]) or int(row["game_clock_units_per_s"])<=0:raise ValueError("Check campaign progress "+label)
    agent=log_root/"agent.log"
    text=agent.read_text(encoding="utf-8") if agent.exists() else ""
    if group=="a":
        if text.strip():raise ValueError("Control has agent log data "+label)
    else:
        if any(x in text for x in ("Skipped","Skip unknown","disabled","profile=true","Startup skipped")):
            raise ValueError("Agent warning "+label)
        if not all(x in text for x in ("weather=parallel","Angles=off grid=off systems=cache","validated=0 mismatches=0 fallback=0")):
            raise ValueError("Unexpected settings or fallback "+label)
        if group=="c" and "roider=select fleetViews=live demandSources=view" not in text:
            raise ValueError("Unexpected adapter mode "+label)
        hooks=set(re.findall(r"\[Parallel Sector\] Verified (\S+)",text))
        if hooks!=(engine|extras if group=="c" else engine):raise ValueError("Hook coverage "+label)
    groups.setdefault("c3" if label=="rate-c3" else group,[]).append(row)
for g,values in groups.items():
    def avg(key):return mean(float(row[key]) for row in values)
    control=mean(float(row["avg_fps"]) for row in groups["a"])
    print(g,"n",len(values),"delta_pct",round((avg("avg_fps")/control-1)*100,3),
          *(k+"="+str(round(avg(k),4)) for k in ("avg_fps","low_1","low_0.1","mean_ms","main_cpu_ms",
            "p95_ms","p99_ms","max_ms","over_16.67_ms","over_50_ms")))
if not {"a","b","c"}<=groups.keys():raise ValueError("Incomplete campaign groups")
print("Checked",len(samples),"campaign windows with matching initial clock and fleet count.")
