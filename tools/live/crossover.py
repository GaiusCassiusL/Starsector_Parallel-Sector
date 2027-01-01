"""Compare interleaved campaign helpers with their fallback paths in a single game."""
import csv
from pathlib import Path
import re
from statistics import mean,median
import sys
from fps import extract

root,output=map(Path,sys.argv[1:3])
label=sys.argv[3]
trial=(root/label/"trial.log").read_text(encoding="utf-8")
agent=(root/label/"agent.log").read_text(encoding="utf-8")
blocks=re.findall(r"crossover block=(\d+) active=(true|false) elapsed_ns=(\d+)",trial)
if len(blocks)!=20 or "fast forward" in trial or "end CampaignState" not in trial:
    raise ValueError("Need 20 normal-speed campaign blocks")
if re.search(r"disabled|mismatch\.|mismatches=[1-9]|Skip|profile=true",agent):
    raise ValueError("Unexpected module state")
extras="crossover group=extras" in trial
if extras and not all(("Verified "+name) in agent for name in (
        "com/fs/starfarer/campaign/FactionManager","com/fs/starfarer/campaign/BaseCampaignEntity",
        "com/fs/starfarer/campaign/StarSystem","com/fs/starfarer/campaign/econ/Market",
        "com/fs/util/container/repo/ObjectRepository","roiderUnion/hullmods/PhasenetTowScriptAdder",
        "data/kaysaar/aotd/tot/events/AoTDTradeDemandEvent")):
    raise ValueError("Missing extra modules")
if not all(s in agent for s in ("weather=parallel","Angles=off grid=off systems=cache",
                              "marketLists=compact" if extras else "marketLists=off",
                              "Verified com/fs/starfarer/campaign/CampaignEngine",
                              "Verified com/fs/starfarer/api/impl/campaign/terrain/HyperspaceAutomaton")):
    raise ValueError("Missing campaign configuration")
rows=[]
for i,(block,active,t) in enumerate(blocks):
    start=25+10*i
    if int(block)!=i or (active=="true")!=(i%4 in (1,2)) or not start*1e9<=int(t)<(start+1)*1e9:
        raise ValueError("Missed switch or wrong order")
    # Leave one second at both ends for switch boundary, JIT and reseeding.
    row=extract(root,label,start+1,start+9)[0]
    if row[-3]!=0 or int(row[-2])<=0: raise ValueError("No campaign progress")
    rows.append([i,active,*row[1:12],*row[-2:]])
with output.open("w",newline="",encoding="utf-8") as f:
    writer=csv.writer(f)
    writer.writerow("block active from_s to_s intervals avg_fps low_1 low_0.1 mean_ms p95_ms p99_ms max_ms main_cpu_ms game_clock_units_per_s peak_sampled_fleets".split())
    writer.writerows(rows)
for flag in ("false","true"):
    group=[r for r in rows if r[1]==flag]
    print(flag,*(round(mean(r[k] for r in group),3) for k in (5,6,7,8,9,10,11,12,13)))
gains=[]
for i in range(0,len(rows),2):
    a,b=sorted(rows[i:i+2],key=lambda r:r[1])
    gains.append(100*(b[5]/a[5]-1))
print("Pairs",len(gains),"positive",sum(v>0 for v in gains),"median paired percent",round(median(gains),3))
