"""Read-only inventory of mod JARs, including disabled and bundled libraries."""
from collections import Counter
import json
from pathlib import Path
import re
import sys
import zipfile

game = Path(sys.argv[1])
mods = game / "mods"
enabled = set(json.loads((mods/"enabled_mods.json").read_text(encoding="utf-8-sig"))["enabledMods"])
targets = {s.split("\t")[0]+".class" for s in (Path(__file__).resolve().parent.parent/"rc10.tsv").read_text().splitlines()}
counts = Counter()
print("enabled IDs",len(enabled))
for folder in mods.iterdir():
    if not folder.is_dir() or not (folder/"mod_info.json").exists():
        continue
    data = (folder/"mod_info.json").read_text(encoding="utf-8-sig",errors="replace")
    mod = re.search(r'["\x27]id["\x27]\s*:\s*["\x27]([^"\x27]+)', data)
    known = mod and mod[1] in enabled
    counts["folders"] += 1
    if known:
        counts["enabledFolders"] += 1
    for jar in folder.rglob("*.jar"):
        try:
            with zipfile.ZipFile(jar) as z:
                names = set(z.namelist())
        except (zipfile.BadZipFile,OSError):
            print("Unreadable",jar.relative_to(mods))
            counts["unreadable"] += 1
            continue
        counts["jars"] += 1
        if known:
            counts["jarsUnderEnabledFolders"] += 1
        hits = targets.intersection(names) | {s for s in names if s.startswith("parallelsector/")}
        if hits:
            counts["possibleConflicts"] += 1
            print("Enabled folder" if known else "Other folder",jar.relative_to(mods),sorted(hits))
print(dict(counts))
