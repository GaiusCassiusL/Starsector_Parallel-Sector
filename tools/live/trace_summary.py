"""Compare two recorded diagnostic windows and retain only aggregate, path-free evidence."""
from pathlib import Path
from hashlib import sha256
import csv
import re
import subprocess
import sys
from audit import LEGACY7
from fps import extract

project=Path(__file__).resolve().parents[2]
core,evidence,out=map(Path,sys.argv[1:4])
labels=sys.argv[4:]
if len(labels)!=2 or labels[0]==labels[1] or any(not re.fullmatch(r'r8-[a-z0-9-]+',s) for s in labels):
    raise ValueError("Supply two distinct trace labels")
def digest(file):
    with file.open("rb") as stream:
        return sha256(stream.read()).hexdigest()
def describe(name,folder):
    return subprocess.run(["java",str(project/"tools"/(name+".java")),str(folder),"10","210"],
                          capture_output=True,check=True).stdout.decode("utf-8",errors="replace")
rows=[]
baseline=None
for label,expected in zip(labels,[LEGACY7,digest(project/"dist/ParallelSector.jar")]):
    prefix=core/label
    folder=evidence/label
    args=prefix.with_suffix(".txt").read_text(encoding="utf-8-sig").splitlines()
    if (digest(prefix.with_suffix(".jar"))!=expected or
            digest(prefix.with_suffix(".properties"))!=digest(project/"adaptive.properties") or
            args.count("-javaagent:"+label+".jar="+label+".properties")!=1 or
            args.count("-Dps.direct="+label)!=1 or
            digest(prefix.with_suffix(".jfr"))!=digest(folder/"session.jfr") or
            digest(core/(label+"-frames.csv"))!=digest(folder/"frames.csv")):
        raise ValueError("Mismatched trace inputs")
    norm=([s.replace(label,"TRIAL") for s in args],digest(prefix.with_suffix(".jfc")))
    if baseline is None:baseline=norm
    if baseline!=norm:raise ValueError("Different launcher settings")
    trial=(folder/"trial.log").read_text(encoding="utf-8")
    if "end CampaignState" not in trial or "failed" in trial:raise ValueError("Incomplete trace")
    paths=describe("MainPaths",folder)
    frames=describe("FrameSamples",folder)
    totals={k:int(v) for k,v in re.findall(r"^(.+) total=(\d+)\s*$",paths,re.M)}
    intervals=[]
    for segment in re.split(r"(?=^\d+\.\d+ to )",frames,flags=re.M):
        current=re.match(r"(\d+\.\d+) to (\d+\.\d+) seconds\s+(\d+\.\d+) ms\s+(\d+) main samples",segment)
        if not current or float(current[3])>=200000:continue
        economy=re.search(r"^(\d+) com.fs.starfarer.campaign.econ.Economy.advance\s*$",segment,re.M)
        intervals.append((float(current[3]),int(current[4]),int(economy[1]) if economy else 0))
    largest=sorted(intervals,reverse=True)[:4]
    if len(largest)!=4:raise ValueError("Too few stalls for top-four comparison")
    values=[totals[key+scope] for key in ("CPU samples","Sampled allocation bytes")
            for scope in (""," in Economy.advance"," in ReachEconomy.updateLocationMap")]
    rows.append([label,expected,extract(evidence,label,10,210)[0][3],*values,
                 largest[0][0],sum(v[1] for v in largest),sum(v[2] for v in largest)])
with out.open("w",encoding="utf-8",newline="") as stream:
    writer=csv.writer(stream)
    writer.writerow(("trial agent_sha256 frames cpu_samples economy_samples location_index_samples "
                     "weighted_bytes economy_bytes location_index_bytes max_ms top4_samples top4_economy_samples").split())
    writer.writerows(rows)
