"""Verify that N JVMs form a genuine chain of loads and independent saves."""
from pathlib import Path
import csv
from hashlib import sha256
import re
import sys

core,out=map(Path,sys.argv[1:3])
labels=sys.argv[3:]
if len(labels)<3 or len(labels)!=len(set(labels)):raise ValueError("Need three or more fresh JVMs")
rows=[]
builds=set()
prior=None
used=set()
for i,label in enumerate(labels):
    if not re.fullmatch(r"r[78]-[a-z0-9-]+",label): raise ValueError("Unexpected trial")
    args=(core/(label+".txt")).read_text(encoding="utf-8-sig").splitlines()
    slot,=[s.removeprefix("-Dps.load=") for s in args if s.startswith("-Dps.load=")]
    if slot in used or (prior is not None and slot!=prior):raise ValueError("Broken save chain")
    used.add(slot)
    builds.add((sha256((core/(label+".jar")).read_bytes()).hexdigest(),
                sha256((core/(label+".properties")).read_bytes()).hexdigest()))
    text=(core/(label+"-stderr.txt")).read_text(encoding="utf-8",errors="replace")
    if re.search(r"^TRIAL .+ failed|^\[Parallel Sector\] .*(?:disabled|Skipped |Skip unknown|mismatches=[1-9])",text,re.M):
        raise ValueError("Runtime failure")
    trial=[s for s in text.splitlines() if s.startswith("TRIAL ")]
    if not any(" loaded" in s for s in trial) or not any(" end CampaignState frames=" in s for s in trial):
        raise ValueError("No completed load")
    clocks=[int(v) for v in re.findall(r"^TRIAL \d+ frame=\d+ paused=\w+ time=(-?\d+)",text,re.M)]
    if len(clocks)<3 or clocks[0]>=clocks[-1]:raise ValueError("No clock progression")
    if rows and (clocks[0]<last or clocks[0]-last>2*(last-penultimate)):raise ValueError("Clock gap")
    delta=clocks[0]-last if rows else ""
    penultimate,last=clocks[-2:]
    size=""
    wrote=[s for s in trial if " wrote new slot " in s]
    if i+1<len(labels):
        msg,=wrote
        if "-Dps.save=true" not in args: raise ValueError("Unexpected write")
        prior=msg.split()[-1]
        if not re.fullmatch("save_ps_roundtrip_[0-9]+",prior) or prior in used:raise ValueError("Unsafe slot")
        path=core.parent/"saves"/prior
        size=sum(p.stat().st_size for p in (path/"campaign.xml",path/"campaign.zip") if p.is_file())
        if not size or not (path/"descriptor.xml").stat().st_size: raise ValueError("Missing save files")
    elif wrote or "-Dps.save=true" in args: raise ValueError("Expected readback only")
    restores=sum(s.endswith(" restored Continue") for s in trial)
    rows.append([label,bool(i),clocks[-1]-clocks[0],delta,size,restores])
if len(builds)!=1: raise ValueError("Build changed")
with out.open("w",encoding="utf-8",newline="") as stream:
    w=csv.writer(stream)
    w.writerow("trial loaded_preceding_save observed_clock_advance gap_since_last_observation new_campaign_bytes preference_restores".split())
    w.writerows(rows)
print("Verified",len(rows)-1,"round trips")
