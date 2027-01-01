"""Export only the per-module numbers from local validation session logs."""
import csv
import re
import sys
from pathlib import Path

root=Path(sys.argv[1])
target=Path(sys.argv[2])
names=("Angles","Grid queries","System names","Weather","Fleet selections","Demand sources","Roider views")
columns="validated checked mismatches hits misses calls cells parallel fallback invalidations lists empty keys".split()
rows=[]
for run in sys.argv[3:]:
    if not re.fullmatch(r"[a-z0-9_-]+",run):raise ValueError(run)
    log=(root/run/"agent.log").read_text(encoding="utf-8")
    trial=(root/run/"trial.log").read_text(encoding="utf-8")
    if "failed" in trial or not re.search(r"end (CombatState|CampaignState)",trial):raise ValueError("Incomplete "+run)
    count=0
    for module in names:
        lines=[s for s in log.splitlines() if "mismatches=" in s and module+" " in s]
        if not lines:continue
        if len(lines)!=1:raise ValueError("Repeated result "+module)
        values=dict(re.findall(r"(\w+)=(\d+)",lines[0]))
        if values.get("mismatches")!="0":raise ValueError("Mismatch in "+run+" "+module)
        count+=int(values.get("validated",values.get("checked",0)))
        rows.append([run,module,*[values.get(k,"") for k in columns]])
    if not count:raise ValueError("No comparisons in "+run)
with target.open("w",encoding="utf-8",newline="") as f:
    writer=csv.writer(f)
    writer.writerow(["trial","module",*columns])
    writer.writerows(rows)
print(len(rows),"module summaries")
