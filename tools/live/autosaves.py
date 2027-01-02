"""Correlate main-thread saves with frames in a campaign without explicit saves."""
from pathlib import Path
import csv
import re
import sys

def save_frames(stdout,folder):
    trial=(folder/"trial.log").read_text(encoding="utf-8")
    if "failed" in trial or "end CampaignState frames=" not in trial or "wrote new slot" in trial:
        raise ValueError("Expected a completed readback without manual saves")
    offset,=map(int,re.findall(r"^TRIAL (\d+) starting CampaignState",trial,re.M))
    restores=set(map(int,re.findall(r"^TRIAL (\d+) restored Continue$",trial,re.M)))
    saves=[]
    pending=None
    with stdout.open(encoding="utf-8",errors="replace") as source:
        for line in source:
            event=re.match(r"^(\d+) \[main\].*\.CampaignGameManager\s+- (Saving to |Finished saving)",line)
            if not event:continue
            t=int(event[1])
            if event[2]=="Saving to ":
                if pending is not None:raise ValueError("Nested saves")
                pending=t
            else:
                if pending is None or t<=pending:raise ValueError("Missing save start")
                saves.append((pending,t))
                pending=None
    if pending is not None or not saves:raise ValueError("Expected complete saves")
    rows=[]
    # The logger starts slightly later than the JVM. Use only a long save
    # wholly inside one observed interval. Keep the two durations separate.
    with (folder/"frames.csv").open(encoding="utf-8",newline="") as stream:
        frames=csv.reader(stream)
        if next(frames)!=["end_ns","interval_ns","cpu_ns"]:raise ValueError("Unknown frames")
        previous=0
        for row in frames:
            end,dt,cpu=map(int,row)
            if end-previous!=dt or dt<=0:raise ValueError("Nonmonotonic frames")
            previous=end
            first,last=saves[len(rows)]
            b=offset+end/1e6
            if b<last:continue
            if b-dt/1e6>first:raise ValueError("Save does not fit a single frame")
            restored=any(last<=t<=b+5000 for t in restores)
            rows.append([folder.name,len(rows)+1,first,last,last-first,round(end/1e9,3),
                         round(dt/1e6,3),round(cpu/1e6,3) if cpu>=0 else "",restored])
            if len(rows)==len(saves):return rows
    raise ValueError("Missing frames")

if __name__=="__main__":
    core,root,out=map(Path,sys.argv[1:4])
    labels=sys.argv[4:]
    if not labels or len(set(labels))!=len(labels):raise ValueError("Expected distinct trial labels")
    rows=[]
    for label in labels:
        if not re.fullmatch(r"r8-[a-z0-9-]+",label):raise ValueError("Trial label")
        rows.extend(save_frames(core/(label+"-stdout.txt"),root/label))
    with out.open("w",encoding="utf-8",newline="") as stream:
        writer=csv.writer(stream)
        writer.writerow("trial ordinal log_start_ms log_end_ms save_ms frame_end_s frame_ms main_cpu_ms harness_restore_observed".split())
        writer.writerows(rows)
    print(len(rows),"saves matched to individual frames")
