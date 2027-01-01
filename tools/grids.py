"""Extract only hyperspace weather buffers, read-only. Python 3.14+, vanilla XML or Zstd."""
import re
import sys
from pathlib import Path
from compression import zstd

out = Path("work/grids")
out.mkdir(parents=True, exist_ok=True)
for n, path in enumerate(sorted(Path(sys.argv[1]).glob("*/campaign.xml"))):
    with path.open("rb") as src:
        compressed = src.read(4) == b"\x28\xb5\x2f\xfd"
    with (zstd.open if compressed else open)(path, "rb") as src:
        buf = b""
        while chunk := src.read(1024 * 1024):
            buf += chunk
            start = buf.find(b"<savedCells>")
            if start < 0:
                buf = buf[-32:]
                continue
            buf = buf[start:]
            end = buf.find(b"</auto>")
            if end < 0:
                if len(buf) > 32 * 1024 * 1024:
                    raise ValueError("oversized automaton")
                continue
            def field(key):
                return re.search(rb"<"+key+rb">([^<]+)</"+key+rb">", buf[:end])[1]
            record = [field(k) for k in (b"width", b"height", b"savedCells", b"savedNext")]
            (out / f"{n}.grid").write_bytes(b"\n".join(record))
            print(n, *record[:2])
            break
