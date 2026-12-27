#!/usr/bin/env python3
import pathlib, re
SPEC = pathlib.Path.home() / "MyTube-Downloader/buildozer.spec"
def get_current():
    m = re.search(r"(?m)^version\s*=\s*(\d+\.\d+)\b", SPEC.read_text(encoding="utf-8"))
    if not m: raise RuntimeError("version missing")
    return m.group(1)
def next_ver(cur=None):
    maj, mn = map(int, (cur or get_current()).strip().split("."))
    t = maj * 10 + mn + 1
    return f"{t // 10}.{t % 10}"
if __name__ == "__main__":
    c = get_current(); print(f"current=v{c} next=v{next_ver(c)}")
