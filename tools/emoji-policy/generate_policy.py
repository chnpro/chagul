"""P: compatibility gates for Chagul API 29+, not historical SDK claims.
Requires Python 3.9+. No existing minApi, app, Internet or external dependencies.
This proposal was designed against old behavior. It is not a clean-room claim.
For the Unicode data see LICENSE-UNICODE.txt.
"""
import argparse
from collections import defaultdict
import csv
from hashlib import sha256
from pathlib import Path

ROOT = Path(__file__).resolve().parent
PIN = {
    "unicode-facts.tsv":"f27c72bd2f0881b28ab13c6e9b8cd424fc59f85879ac13ee1a1eeead4ee32a40",
    "flag-observations.tsv":"e0ad0e30503334784831f8d23a9b76cd09b59f6cae0e64e8a2a55b5c0c87d6c8",
    "LICENSE-UNICODE.txt":"e7a93b009565cfce55919a381437ac4db883e9da2126fa28b91d12732bc53d96",
}


def read_tsv(key):
    return csv.DictReader((ROOT / key).read_text(encoding="utf8").splitlines(), delimiter="\t")


def gate(seq, version, age, missing):
    # No presentation selector stripping or lookup by approximate grapheme.
    if version in ("0.6", "17.0", "18.0"):
        return 0
    if version in ("0.7", "1.0"):
        return 29 if len(seq) > 1 or int(age.split(".")[0]) >= 7 else 0
    if (version == "2.0" and len(seq) == 2 and
            all(0x1F1E6 <= ord(c) <= 0x1F1FF for c in seq)):
        code = "".join(chr(ord(ch) - 0x1F1E6 + 65) for ch in seq)
        # Policy using four measured sets; XK is an explicit compatibility choice.
        if code not in missing[5] or code in missing[10]:
            return 0
        if code not in missing[8] or code in missing[9] or code == "XK":
            return 29
        return 30
    if version == "12.1":
        pair = len(seq) == 7 and seq[0] == seq[-2] and ord(seq[0]) in (0x1F468, 0x1F469)
        return 29 if pair and ord(seq[3]) == 0x1F91D else 30
    if version == "14.0" and len(seq) == 2 and ord(seq[0]) == 0x1F91D:
        return 29
    return {
        "2.0":29, "3.0":29, "4.0":29, "5.0":29, "11.0":29, "12.0":29,
        "13.0":30, "13.1":31, "14.0":32, "15.0":33, "15.1":34, "16.0":35,
    }[version]


def generate():
    for path, digest in PIN.items():
        if sha256((ROOT / path).read_bytes()).hexdigest() != digest:
            raise ValueError("unexpected source hash " + path)
    missing = {int(row["font"]):set(row["missing"].split())
               for row in read_tsv("flag-observations.tsv")}
    grouped = defaultdict(list)
    for row in read_tsv("unicode-facts.tsv"):
        if row["status"] != "fully-qualified":
            continue
        emoji = "".join(chr(int(v, 16)) for v in row["sequence"].split())
        api = gate(emoji, row["emoji_version"], row["singleton_age"], missing)
        grouped[api].append(emoji)
    counts = {api:len(group) for api, group in grouped.items()}
    if counts != {0:1246, 29:1959, 30:277, 31:217, 32:107, 33:31, 34:118, 35:8}:
        raise ValueError(f"unexpected gate counts {counts}")
    # A missing key follows the device glyph check in the recorded implementation.
    return "".join(str(api) + " " + " ".join(grouped[api]) + "\n"
                   for api in sorted(grouped) if api > 0).encode("utf8")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    opt = cli.add_mutually_exclusive_group(required=True)
    opt.add_argument("--new", type=Path, help="write a new file only")
    opt.add_argument("--check", type=Path, help="read and compare a pre-existing P result")
    args = cli.parse_args()
    payload = generate()
    if args.new:
        with args.new.open("xb") as f:
            f.write(payload)
    elif args.check.read_bytes() != payload:
        raise SystemExit("P bytes do not match")
    print("P", len(payload), sha256(payload).hexdigest())
