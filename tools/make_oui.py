"""Build app/src/main/assets/oui.tsv.gz from the IEEE MA-L registry.

Usage: python tools/make_oui.py oui.csv    (download https://standards-oui.ieee.org/oui/oui.csv first)
Keeps only the 6-hex-digit prefix and a short organisation name. See docs/OUI_DATA.md.
"""
import csv, gzip, re, sys

SUFFIX = re.compile(r"[ ,]+(inc|incorporated|corp|corporation|co|company|ltd|limited|llc|gmbh|ag|sa|s\.a|b\.v|bv|oy|ab|plc|pte|pty|kk|k\.k|s\.r\.l|srl|s\.p\.a|spa|technologies|technology|electronics|communications)\.?$", re.I)

def short(name: str) -> str:
    name = re.sub(r"\s+", " ", name).strip().strip(",")
    prev = None
    while prev != name:                      # peel several suffixes: "Foo Technologies Co., Ltd."
        prev = name
        name = SUFFIX.sub("", name).strip(" ,.")
    return (name or "").replace("\t", " ")[:28].strip()

rows = {}
for r in csv.DictReader(open(sys.argv[1], encoding="utf-8", newline="")):
    org = r["Organization Name"].strip()
    if r["Registry"] != "MA-L" or not org or org.lower() == "private":
        continue
    rows[r["Assignment"].lower()] = short(org) or org[:28]
with gzip.open("app/src/main/assets/oui.tsv.gz", "wt", encoding="utf-8", compresslevel=9) as f:
    for k in sorted(rows):
        f.write(f"{k}\t{rows[k]}\n")
print(len(rows), "prefixes")
