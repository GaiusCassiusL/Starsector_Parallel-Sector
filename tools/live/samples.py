"""Extract main-thread sample counts in long frames from FrameSamples.java output."""
import csv
import re
from pathlib import Path
import sys

source,out=map(Path,sys.argv[1:])
regions=re.split(r"(?m)(?=^[\d.]+ to [\d.]+ seconds)",source.read_text(encoding="utf-8",errors="replace"))
calls={"economy":"com.fs.starfarer.campaign.econ.Economy.advance",
       "reach":"data.kaysaar.aotd.tot.scripts.economy.AoTDEconomyReachStepper.nextFrame",
       "commodity":"com.fs.starfarer.campaign.econ.reach.CommodityMarketData.<init>",
       "demand":"data.kaysaar.aotd.tot.events.AoTDTradeDemandEvent.getCandidates",
       "spec_lookup":"com.fs.starfarer.loading.SpecStore.o00000",
       "map_lookup":"java.util.HashMap.getNode"}
rows=[]
for region in regions:
    if not region.strip():continue
    match=re.match(r"^([\d.]+) to ([\d.]+) seconds +([\d.]+) ms +(\d+) main samples",region)
    if not match: raise ValueError("Unexpected sampling output")
    _,stack=region.split("\ninclusive\n")
    counts={name:int(count) for count,name in re.findall(r"(?m)^(\d+) (\S+)$",stack)}
    rows.append(["window" if not rows else "stall",*match.groups(),*[counts.get(name,"") for name in calls.values()]])
if len(rows)<2:raise ValueError("No stalls")
with out.open("w",encoding="utf-8",newline="") as f:
    w=csv.writer(f)
    w.writerow(["kind","from_s","to_s","ms","samples",*calls])
    w.writerows(rows)
