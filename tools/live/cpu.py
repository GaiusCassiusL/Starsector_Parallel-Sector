"""Reduce a separate Windows probe trial to CPU times and processor observations."""
import csv
from pathlib import Path
import sys
import re

if len(sys.argv)!=3:raise SystemExit("cpu.py diagnostic-stderr.txt output.csv")
path,out=map(Path,sys.argv[1:])
text=path.read_text(encoding="utf-8",errors="replace")
if re.search(r"^CPU failed|^TRIAL .* failed|^\[Parallel Sector\] .*(?:disabled|Skipped |Skip unknown|mismatches=[1-9])",text,re.M):
    raise ValueError("Probe failure")
if len(re.findall(r"^TRIAL \d+ end (?:CombatState|CampaignState) frames=\d+",text,re.M))!=1:
    raise ValueError("Incomplete trial")
rows=[]
names=set()
times=set()
for name,wall,cpu,n,mask in re.findall(
        r"^CPU thread=(main|PS-[\w-]+) wallNs=(\d+) cpuNs=(\d+) samples=(\d+) mask=([0-9a-f]+)$",text,re.M):
    if name in names:raise ValueError("Duplicate thread name")
    names.add(name)
    times.add(wall)
    cpu,wall,mask=int(cpu),int(wall),int(mask,16)
    if not mask or wall<1 or int(n)<1:raise ValueError(name)
    rows.append([name,round(wall/1e9,3),round(cpu/1e9,5),round(100*cpu/wall,4),
                 int(n),mask.bit_count()," ".join(str(i) for i in range(64) if mask>>i&1)])
if len(times)!=1 or "main" not in names or len(rows)<2:
    raise ValueError("Missing active threads")
rows.sort(key=lambda r:-r[2])
with out.open("w",encoding="utf-8",newline="") as f:
    writer=csv.writer(f)
    writer.writerow("thread wall_s cpu_s percent_one_cpu observations logical_cpus_seen cpu_numbers".split())
    writer.writerows(rows)
for name,_,seconds,pct,n,cores,_ in rows:
    print(f"{name}  {seconds:.4f} CPU s  {pct:.3f}% of one logical CPU  {n} entries on {cores} CPUs")
