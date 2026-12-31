#!/usr/bin/env python3
# MyTube Static Security & Supply-Chain Scanner (Semgrep + Socket style blocking gate)
import ast
import os
import pathlib
import re
import sys

REPO = pathlib.Path(__file__).resolve().parent.parent
errors = []

TRUSTED_PY_DEPS = {
    "python3", "kivy", "yt-dlp", "certifi", "urllib3", "charset-normalizer", "pyjnius",
}
TRUSTED_GRADLE_PREFIXES = (
    "androidx.media3:",
    "org.videolan.android:libvlc-all:",
)

SECRET_RULES = [
    ("AWS Access Key", re.compile(r"\bAKIA[0-9A-Z]{16}\b")),
    ("GitHub Classic PAT", re.compile(r"\bghp_[A-Za-z0-9]{36}\b")),
    ("GitHub Fine-Grained PAT", re.compile(r"\bgithub_pat_[A-Za-z0-9_]{30,}\b")),
    ("Google API Key", re.compile(r"\bAIza[0-9A-Za-z\-_]{35}\b")),
    ("Private Key PEM", re.compile(r"-----BEGIN (?:RSA |EC |DSA |OPENSSH )?PRIVATE KEY-----")),
]

JAVA_BAD_RULES = [
    ("WebView universal file access", re.compile(r"setAllowUniversalAccessFromFileURLs\s*\(\s*true\s*\)")),
    ("WebView file-from-file access", re.compile(r"setAllowFileAccessFromFileURLs\s*\(\s*true\s*\)")),
    ("World-readable/writable mode", re.compile(r"\bMODE_WORLD_(?:READABLE|WRITEABLE)\b")),
    ("Empty X509TrustManager checkServerTrusted", re.compile(r"void\s+checkServerTrusted\s*\([^)]*\)\s*(?:throws[^{]+)?\{\s*\}")),
    ("Blind HostnameVerifier return true", re.compile(r"boolean\s+verify\s*\(\s*String[^,]*,\s*SSLSession[^)]*\)\s*\{\s*return\s+true\s*;\s*\}")),
]

def err(scope, msg):
    errors.append(f"[{scope}] {msg}")

def scan_secrets():
    exts = {".py", ".java", ".yml", ".yaml", ".spec", ".xml", ".sh", ".json"}
    skip_dirs = {".git", ".buildozer", "bin", "__pycache__", "build"}
    for root, dirs, files in os.walk(REPO):
        dirs[:] = [d for d in dirs if d not in skip_dirs]
        for fn in files:
            p = pathlib.Path(root) / fn
            if p.suffix.lower() not in exts:
                continue
            if p.resolve() == pathlib.Path(__file__).resolve():
                continue
            try:
                txt = p.read_text(encoding="utf-8", errors="ignore")
            except Exception:
                continue
            rel = p.relative_to(REPO)
            for label, rx in SECRET_RULES:
                if rx.search(txt):
                    err("SECRET", f"{label} pattern found in {rel}")

def scan_dependencies():
    spec_p = REPO / "buildozer.spec"
    if not spec_p.is_file():
        err("DEPS", "buildozer.spec missing")
        return
    txt = spec_p.read_text(encoding="utf-8", errors="ignore")
    m_req = re.search(r"(?m)^requirements\s*=\s*(.+)$", txt)
    if not m_req:
        err("DEPS", "requirements line missing in buildozer.spec")
    else:
        for item in m_req.group(1).split(","):
            raw = item.strip()
            if not raw:
                continue
            pkg = re.split(r"[=<>!~\[]", raw, maxsplit=1)[0].strip().lower()
            if pkg not in TRUSTED_PY_DEPS:
                err("SUPPLY_CHAIN", f"Unapproved/unexpected Python requirement in buildozer.spec: '{raw}' (update TRUSTED_PY_DEPS after review)")
    m_gr = re.search(r"(?m)^android\.gradle_dependencies\s*=\s*(.+)$", txt)
    if m_gr:
        for item in m_gr.group(1).split(","):
            dep = item.strip()
            if not dep:
                continue
            if not any(dep.startswith(pref) for pref in TRUSTED_GRADLE_PREFIXES):
                err("SUPPLY_CHAIN", f"Unapproved Gradle dependency in buildozer.spec: '{dep}' (update TRUSTED_GRADLE_PREFIXES after review)")

def scan_python_ast():
    targets = [REPO / "main.py", REPO / "ci_patch.py"]
    for p in targets:
        if not p.is_file():
            continue
        rel = p.relative_to(REPO)
        try:
            tree = ast.parse(p.read_text(encoding="utf-8", errors="ignore"), filename=str(rel))
        except SyntaxError as se:
            err("PY_AST", f"Syntax error in {rel}: {se}")
            continue
        for node in ast.walk(tree):
            if isinstance(node, ast.Call):
                fn = node.func
                fname = fn.id if isinstance(fn, ast.Name) else (fn.attr if isinstance(fn, ast.Attribute) else "")
                if fname in ("eval", "exec"):
                    err("PY_SEC", f"Dangerous {fname}() call in {rel}:{node.lineno}")
                if isinstance(fn, ast.Attribute) and fn.attr in ("loads", "load"):
                    if isinstance(fn.value, ast.Name) and fn.value.id == "pickle":
                        err("PY_SEC", f"Unsafe pickle.{fn.attr}() call in {rel}:{node.lineno}")
                if p.name == "main.py" and fname in ("run", "Popen", "call", "check_output", "check_call"):
                    for kw in node.keywords:
                        if kw.arg == "shell" and isinstance(kw.value, ast.Constant) and kw.value.value is True:
                            err("PY_SEC", f"subprocess shell=True forbidden in runtime {rel}:{node.lineno}")

def scan_java_security():
    jroot = REPO / "java_src"
    if not jroot.is_dir():
        return
    for jf in sorted(jroot.rglob("*.java")):
        txt = jf.read_text(encoding="utf-8", errors="ignore")
        rel = jf.relative_to(REPO)
        for label, rx in JAVA_BAD_RULES:
            if rx.search(txt):
                err("JAVA_SEC", f"{label} detected in {rel}")

def scan_workflow_hardening():
    byml = REPO / ".github/workflows/build.yml"
    if not byml.is_file():
        return
    txt = byml.read_text(encoding="utf-8", errors="ignore")
    if 'KEYSTORE_PASS: ${{ secrets.KEYSTORE_PASS }}' not in txt:
        err("CI_SEC", "build.yml must source KEYSTORE_PASS from GitHub Secrets")
    if 'debuggable false' not in txt:
        err("CI_SEC", "build.yml missing debuggable=false hardening")
    if 'cleartextTrafficPermitted=\\"false\\"' not in txt and 'cleartextTrafficPermitted="false"' not in txt:
        err("CI_SEC", "build.yml missing cleartextTrafficPermitted=false base-config")

def main():
    scan_secrets()
    scan_dependencies()
    scan_python_ast()
    scan_java_security()
    scan_workflow_hardening()
    if errors:
        print("!!! SECURITY & SUPPLY-CHAIN SCAN FAILED !!!")
        for e in errors:
            print(" - " + e)
        sys.exit(1)
    print("[PASS] Security & Supply-Chain Scan OK (0 secrets, 0 slopsquatted deps, 0 unsafe AST/SSL/WebView sinks)!")

if __name__ == "__main__":
    main()
