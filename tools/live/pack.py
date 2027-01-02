"""Record the versions compared across the two local launcher configurations."""
from hashlib import sha256
from pathlib import Path
import csv
import re
import sys
from zipfile import ZipFile

def manifest(folder):
    parts=[]
    for file in folder.rglob("*"):
        name=file.relative_to(folder).as_posix()
        if not file.is_file() or name.split("/")[0] in {"cache","logs"}: continue
        parts.append(name+"\t"+sha256(file.read_bytes()).hexdigest()+"\n")
    return sha256("".join(sorted(parts)).encode()).hexdigest()


def versioned(root,group):
    for prefix in ("zz GraphicsLib","Sector Exchange","Tri-Tac Special Circumstances"):
        folder,=[p for p in root.glob(prefix+"-*") if p.is_dir()]
        version=folder.name[len(prefix)+1:]
        if not re.fullmatch(r"\d+\.\d+\.\d+",version):raise ValueError(prefix)
        if not (folder/"mod_info.json").is_file():raise ValueError(prefix)
        jar=texture=""
        if prefix=="zz GraphicsLib":
            path,=folder.rglob("Graphics.jar")
            jar=sha256(path.read_bytes()).hexdigest()
            with ZipFile(path) as archive:
                texture=sha256(archive.read("org/dark/shaders/util/TextureData.class")).hexdigest()
        yield [group,prefix,version,manifest(folder),jar,texture]


if __name__=="__main__":
    prior,latest,output=map(Path,sys.argv[1:])
    old=list(versioned(prior,"earlier"))
    new=list(versioned(latest,"updated"))
    with output.open("w",newline="",encoding="utf-8") as f:
        w=csv.writer(f)
        w.writerow("pack component version manifest_sha256 graphics_jar_sha256 texture_data_sha256".split())
        w.writerows(old+new)
    print("Recorded",len(old),"components for each configuration")
