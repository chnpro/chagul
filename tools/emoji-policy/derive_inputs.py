"""Optional. Derive numeric Unicode facts and ligature observations from pinned files.
Python 3.9+, fontTools. No fetching. Android font inputs are decoded TTF files.
Unicode data copyright 1991-2026 Unicode, Inc. See LICENSE-UNICODE.txt.
"""
import argparse
import csv
import hashlib
import io
import re
from pathlib import Path


def read_sources(folder):
    records = {}
    with Path(__file__).with_name("inputs.tsv").open(encoding="utf8") as stream:
        for rec in csv.DictReader(stream, delimiter="\t"):
            name = rec["local_name"]
            if name != Path(name).name:
                raise ValueError(name)
            blob = (folder / name).read_bytes()
            if hashlib.sha256(blob).hexdigest() != rec["sha256"]:
                raise ValueError(f"source mismatch {name}")
            records[name] = blob
    return records


def select_ages(raw):
    age = {}
    for line in raw.decode().splitlines():
        entry = line.partition("#")[0].strip()
        if not entry:
            continue
        chars, tag = entry.split(";")
        ends = chars.strip().split("..")
        for cp in range(int(ends[0], 16), int(ends[-1], 16) + 1):
            age[cp] = tag.strip()
    return age


def ligatures(blob, pairs):
    from fontTools.ttLib import TTFont
    font = TTFont(io.BytesIO(blob))
    cmap = font.getBestCmap()
    compounds = {(g, *lig.Component) for lookup in font["GSUB"].table.LookupList.Lookup
                 if lookup.LookupType == 4 for sub in lookup.SubTable
                 for g, items in sub.ligatures.items() for lig in items if len(lig.Component) == 1}
    return {tag for tag, pair in pairs.items() if tuple(cmap.get(n) for n in pair) in compounds}


def extract(records):
    age = select_ages(records["DerivedAge.txt"])
    data = ["sequence\tstatus\temoji_version\tsingleton_age\n"]
    pairs = {}
    for line in records["emoji-test.txt"].decode().splitlines():
        info, _, comment = line.partition("#")
        if not info.strip():
            continue
        prefix, status = map(str.strip, info.split(";"))
        points = [int(s, 16) for s in prefix.split()]
        version = re.search(r"\bE(\d+\.\d+)\b", comment).group(1)
        cp_age = age[points[0]] if len(points) == 1 else "-"
        data.append(f"{' '.join(prefix.split())}\t{status}\t{version}\t{cp_age}\n")
        if (status == "fully-qualified" and version == "2.0" and len(points) == 2
                and all(0x1F1E6 <= n <= 0x1F1FF for n in points)):
            pairs["".join(chr(n-0x1F1E6+65) for n in points)] = points
    if len(pairs) != 247 or len(data) != 5245:
        raise ValueError("source counts")
    flags = ["font\tdirect\tmissing\n"]
    for i in (5, 8, 9, 10):
        found = ligatures(records[f"android-{i}.ttf"], pairs)
        flags.append(f"{i}\t{len(found)}\t{' '.join(sorted(set(pairs)-found))}\n")
    return {"unicode-facts.tsv":"".join(data).encode(), "flag-observations.tsv":"".join(flags).encode()}


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("input_dir", type=Path)
    p.add_argument("new_dir", type=Path)
    args = p.parse_args()
    result = extract(read_sources(args.input_dir))
    args.new_dir.mkdir(exist_ok=False)
    for key, raw in result.items():
        (args.new_dir / key).write_bytes(raw)
        print(key, len(raw), hashlib.sha256(raw).hexdigest())
