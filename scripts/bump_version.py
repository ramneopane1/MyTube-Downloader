#!/usr/bin/env python3
import os, re, sys

bs_path = "buildozer.spec"
bs_txt = open(bs_path, encoding="utf-8").read()
mv = re.search(r'(?m)^version\s*=\s*(\d+)\.(\d+)\s*$', bs_txt)
if not mv:
    sys.exit("version line not found in buildozer.spec")

maj, minv = int(mv.group(1)), int(mv.group(2))
old_ver = f"{maj}.{minv}"
new_ver = f"{maj + 1}.0" if minv >= 9 else f"{maj}.{minv + 1}"

ver_pat = re.compile(r'(?<![\d.])' + re.escape(old_ver) + r'(?![\dfF])')
targets = ["main.py", "buildozer.spec", ".github/workflows/build.yml"]
for root_d, _, files in os.walk("java_src"):
    for fn in files:
        if fn.endswith((".java", ".xml", ".gradle")):
            targets.append(os.path.join(root_d, fn))

bumped = []
for p in targets:
    if not os.path.exists(p):
        continue
    t = open(p, encoding="utf-8", errors="ignore").read()
    nt = ver_pat.sub(new_ver, t)
    if nt != t:
        open(p, "w", encoding="utf-8").write(nt)
        bumped.append(p)

print(f"VERSION {old_ver} -> {new_ver} SYNCED:", ", ".join(bumped))
