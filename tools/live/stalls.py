"""Summarize very long direct frame intervals, with no frame exclusions within each window."""
import argparse
from pathlib import Path
import csv
from fps import extract

def stalls(root,label,start,stop):
    count=extract(root,label,start,stop)[0][3]
    with (root/label/"frames.csv").open(encoding="utf-8") as stream:
        data=[int(r["interval_ns"]) for r in csv.DictReader(stream)
              if start*1_000_000_000<=int(r["end_ns"])<stop*1_000_000_000]
    if len(data)!=count: raise ValueError("Coverage changed")
    return [label,start,stop,count,*[v for ms in (50,250,500,800) for v in
            (sum(d>ms*1_000_000 for d in data),round(sum(d for d in data if d>ms*1_000_000)/1e6,4))]]

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("root",type=Path)
    parser.add_argument("out",type=Path)
    parser.add_argument("start",type=int)
    parser.add_argument("stop",type=int)
    parser.add_argument("labels",nargs="+")
    a=parser.parse_args()
    rows=[stalls(a.root,l,a.start,a.stop) for l in a.labels]
    with a.out.open("w",newline="",encoding="utf-8") as f:
        writer=csv.writer(f)
        writer.writerow(["trial","from_s","to_s","intervals",*[k for ms in (50,250,500,800)
                          for k in (f"count_over_{ms}",f"total_ms_over_{ms}")]])
        writer.writerows(rows)
