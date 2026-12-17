#!/usr/bin/env python3
import datetime
import pathlib
import re
import shutil
import subprocess

ROOT = pathlib.Path(__file__).resolve().parent.parent
SKIP_DIRS = {".git", ".buildozer", "bin", "build", "__pycache__", "node_modules", ".gradle"}
TEXT_EXTS = {".py", ".java", ".json", ".yml", ".yaml", ".spec", ".sh", ".xml"}


def read_lines(path):
    try:
        return path.read_text(encoding="utf-8", errors="ignore").splitlines()
    except Exception:
        return []


def get_version():
    spec = ROOT / "buildozer.spec"
    if spec.exists():
        for ln in read_lines(spec):
            m = re.match(r"^\s*version\s*=\s*(.+)$", ln)
            if m:
                return m.group(1).strip()
    return "unknown"


def get_git_info():
    try:
        out = subprocess.check_output(
            ["git", "log", "-1", "--pretty=format:%h %s"],
            cwd=str(ROOT),
            text=True,
            stderr=subprocess.DEVNULL,
        ).strip()
        return out or "no-commit"
    except Exception:
        return "unknown"


def build_map():
    now = datetime.datetime.now().strftime("%Y-%m-%d %H:%M")
    out = [
        "# MyTube-Downloader PROJECT MAP (Auto-Generated)",
        f"Updated : {now}",
        f"Version : {get_version()}",
        f"LastGit : {get_git_info()}",
        "",
        "## 1. KEY REPO FILES",
    ]

    all_files = []
    for p in sorted(ROOT.rglob("*")):
        rel = p.relative_to(ROOT)
        if any(part in SKIP_DIRS for part in rel.parts) or not p.is_file():
            continue
        if p.suffix.lower() in TEXT_EXTS:
            all_files.append(p)
            ln_cnt = len(read_lines(p))
            out.append(f"- {rel.as_posix()} ({ln_cnt} lines)")

    # 2. Core Guards & Automation Scripts
    out.append("")
    out.append("## 2. SCRIPTS & CORE GUARD RULES")
    for p in all_files:
        rel = p.relative_to(ROOT).as_posix()
        low = rel.lower()
        if rel.startswith("scripts/") or "guard" in low or "lock" in low or "stable" in low:
            lines = read_lines(p)
            out.append(f"### {rel} ({len(lines)} lines)")
            matched = 0
            for idx, ln in enumerate(lines, 1):
                s = ln.strip()
                if (
                    re.match(r"^(def|class)\s+\w+", s)
                    or "missing" in s.lower()
                    or "guard" in s.lower()
                    or "stable lock" in s.lower()
                    or re.search(r'"(label|name|file|path|desc)"\s*:', s)
                ):
                    out.append(f"  L{idx}: {s[:110]}")
                    matched += 1
                    if matched >= 45:
                        out.append("  ... (more rules in file)")
                        break

    # 3. main.py Blueprint
    main_py = ROOT / "main.py"
    if main_py.exists():
        lines = read_lines(main_py)
        out.append("")
        out.append(f"## 3. main.py BLUEPRINT ({len(lines)} lines)")

        out.append("### Local Bridge HTTP Routes")
        for idx, ln in enumerate(lines, 1):
            m = re.search(r'parsed\.path\s*==\s*["\']([^"\']+)["\']', ln)
            if m:
                out.append(f"  L{idx}: {m.group(1)}")

        out.append("### MYTUBE Hooks")
        for idx, ln in enumerate(lines, 1):
            if "MYTUBE_HOOK" in ln:
                out.append(f"  L{idx}: {ln.strip()[:100]}")

        out.append("### Key Functions & Methods")
        for idx, ln in enumerate(lines, 1):
            m = re.match(r"^(\s{0,8})(def|class)\s+([A-Za-z0-9_]+)\s*\(", ln)
            if m:
                indent, kind, name = m.group(1), m.group(2), m.group(3)
                # Keep top-level, class methods, and key nested bridge helpers
                if len(indent) <= 4 or any(
                    k in name.lower()
                    for k in (
                        "search", "related", "browse", "more", "suggest", "diversify",
                        "extract", "instagram", "stream", "format", "cookie", "prewarm",
                    )
                ):
                    out.append(f"  L{idx}: {indent}{kind} {name}()")

    # 4. Java Source Blueprint
    java_dir = ROOT / "java_src"
    if java_dir.exists():
        out.append("")
        out.append("## 4. JAVA SOURCE BLUEPRINT")
        for jp in sorted(java_dir.rglob("*.java")):
            rel = jp.relative_to(ROOT).as_posix()
            lines = read_lines(jp)
            out.append(f"### {rel} ({len(lines)} lines)")
            cnt = 0
            for idx, ln in enumerate(lines, 1):
                s = ln.strip()
                if re.match(r"^(public|private|protected)?\s*(static\s+)?(final\s+)?(class|interface)\s+\w+", s):
                    out.append(f"  L{idx}: {s[:100]}")
                    cnt += 1
                elif re.search(r"\b(HOME_QUERIES|REC_QUERIES|TREND_QUERIES|HOME_CHIPS|REC_CHIPS|TREND_CHIPS)\b", s) and "=" in s:
                    out.append(f"  L{idx}: {s[:100]}")
                    cnt += 1
                elif re.match(
                    r"^(public|private|protected)\s+(static\s+)?(synchronized\s+)?[\w<>\[\], ?]+\s+[a-zA-Z_]\w*\s*\([^;]*\)\s*\{?$",
                    s,
                ):
                    if not s.startswith(("if ", "for ", "while ", "switch ", "catch ")):
                        out.append(f"  L{idx}: {s[:100]}")
                        cnt += 1
                if cnt >= 65:
                    out.append("  ... (more methods in file)")
                    break

    return "\n".join(out) + "\n"


def main():
    content = build_map()
    dest = ROOT / "PROJECT_MAP.txt"
    dest.write_text(content, encoding="utf-8")
    dl_dir = pathlib.Path.home() / "storage" / "downloads"
    copied = False
    if dl_dir.exists():
        try:
            shutil.copy2(dest, dl_dir / "PROJECT_MAP.txt")
            copied = True
        except Exception:
            pass
    line_count = len(content.splitlines())
    print(f"[OK] PROJECT_MAP.txt generated ({line_count} lines)" + (" + copied to Downloads!" if copied else ""))


if __name__ == "__main__":
    main()
