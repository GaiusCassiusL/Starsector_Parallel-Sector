"""Create a deterministic local distribution. Exclude all game and test workspaces."""
import hashlib
import re
from pathlib import Path
from zipfile import ZipFile,ZipInfo,ZIP_DEFLATED

root=Path(__file__).resolve().parents[1]
dist=root/"dist"
jar=dist/"ParallelSector.jar"
profiles={"ParallelSector","angles","campaign","grid","measured","optimized","parallel","serial","systems","validate",
          "adaptive","adaptive-shadow","combined","sweep","sweep-shadow",
          "profile","next","next-shadow","balanced","balanced-shadow","combat","combat-shadow","timer","paced","fleet","fleet-shadow","fast","previous","mod-experiment","mod-shadow","ahead","ahead-validate"}
paths={jar,root/".gitignore",root/"rc10.tsv",root/"README.md",root/"Build.java",root/"CHANGELOG.md"}
for name in profiles:
    src=root/(name+".properties")
    dst=dist/src.name
    if src.read_bytes()!=dst.read_bytes():
        raise ValueError("Rebuild before packaging: "+src.name)
    paths.update([src,dst])
for folder,patterns in {
    "src/parallelsector":["*.java"],"test":["*.java","*.ps1","*.py"],"tools":["*.java","*.py"],
    "tools/live":["*.java","*.py","*.ps1","README.md"],"docs":["*.md"],"docs/results":["*.csv","CampaignFPS.html","AcceleratedFPS.html","NormalFPS.html","ReleaseFPS.html","PacedFPS.html","FastFPS.html","FinalFPS.html","FleetFPS.html","BalancedFPS.html","CombatFPS.html","AdaptiveFPS.html","Release8FPS.html"]
}.items():
    for pattern in patterns:
        paths.update((root/folder).glob(pattern))
with ZipFile(jar) as agent:
    if b"Implementation-Version: 0.8.0\r\n" not in agent.read("META-INF/MANIFEST.MF"):
        raise ValueError("Build version mismatch")
    for entry in agent.namelist():
        if entry not in {"META-INF/MANIFEST.MF","rc10.tsv"} and not (
            entry.startswith("parallelsector/") and entry.endswith(".class")):
            raise ValueError("Unexpected JAR entry: "+entry)
    if agent.testzip() is not None:
        raise ValueError("Corrupted agent")
target=dist/"ParallelSector-0.8.0.zip"
player=dist/"ParallelSector-0.8.0-player.zip"
release_url="https://github.com/GaiusCassiusL/Starsector_Parallel-Sector/releases/download/v0.8.0/"
downloads={release_url+archive.name for archive in (target,player)}
with ZipFile(target,"w",compression=ZIP_DEFLATED) as archive:
    for src in sorted(paths):
        rel=src.relative_to(root).as_posix()
        if src.resolve()!=src or not src.is_file() or src.stat().st_size>2_000_000:
            raise ValueError(rel)
        info=ZipInfo("ParallelSector/"+rel,(2000,1,1,0,0,0))
        info.create_system=3
        info.external_attr=0o100644<<16
        archive.writestr(info,src.read_bytes(),compress_type=ZIP_DEFLATED)
with ZipFile(target) as archive:
    if archive.testzip() or archive.read("ParallelSector/dist/ParallelSector.jar")!=jar.read_bytes():
        raise ValueError("Distribution did not verify")
    for entry in archive.namelist():
        if entry.endswith((".csv",".html")) and re.search(rb"(?i)users[\\/]|save_inde|[a-z]:[\\/]|\bTRIAL [0-9]+|ps\.load=",archive.read(entry)):
            raise ValueError("Check for local path or save information in "+entry)
        if entry.endswith(".md"):
            source=root/entry.removeprefix("ParallelSector/")
            for dest in re.findall(r"\]\(([^)]+)\)",archive.read(entry).decode("utf-8")):
                if dest in downloads:
                    continue
                name,_,anchor=dest.partition("#")
                link=(source.parent/name).resolve() if name else source
                if not link.is_relative_to(root) or not any(p==link or link in p.parents for p in paths):
                    raise ValueError("Missing documentation target: "+dest)
                if anchor:
                    headings=re.findall(r"^#{1,6} +(.+)$",link.read_text(encoding="utf-8"),re.M)
                    if anchor not in {re.sub(r"[^\w -]","",h.lower()).strip().replace(" ","-") for h in headings}:
                        raise ValueError("Missing heading: "+dest)
# The installable archive has exactly the two files named by the Java option.
# The separate full source archive preserves all tests, profiles and evidence.
install=[jar,dist/"adaptive.properties"]
with ZipFile(player,"w",compression=ZIP_DEFLATED) as archive:
    for path in install:
        info=ZipInfo(path.name,(2000,1,1,0,0,0))
        info.create_system=3
        info.external_attr=0o100644<<16
        archive.writestr(info,path.read_bytes(),compress_type=ZIP_DEFLATED)
with ZipFile(player) as archive:
    if (archive.namelist()!=[p.name for p in install] or archive.testzip() is not None
            or any(archive.read(p.name)!=p.read_bytes() for p in install)):
        raise ValueError("Player files failed verification")
sums="".join(hashlib.sha256(p.read_bytes()).hexdigest()+"  "+p.name+"\n" for p in (jar,player,target))
(dist/"SHA256SUMS.txt").write_text(sums,encoding="ascii",newline="\n")
print(len(paths),"files")
print(sums,end="")
