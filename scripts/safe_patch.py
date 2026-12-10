#!/usr/bin/env python3
"""Atomic patch helper with automatic git rollback and stable hook support."""
import os, re, subprocess

class SafePatch:
    def __init__(self, repo_dir):
        self.repo = os.path.abspath(repo_dir)
        self.committed = False

    def __enter__(self):
        return self

    def commit(self):
        self.committed = True

    def __exit__(self, exc_type, exc_val, exc_tb):
        if exc_type is not None or not self.committed:
            print("[ROLLBACK] Error aaya — saari files clean state mein wapas ki ja rahi hain...")
            subprocess.run(["git", "-C", self.repo, "checkout", "--", "java_src", "main.py", ".github"], check=False)
        return False

def insert_after_regex(text, pattern, snippet, marker, label):
    if marker in text:
        print(f"[SKIP] {label} already applied")
        return text
    m = re.search(pattern, text, re.M)
    if not m:
        raise RuntimeError(f"Anchor not found for {label}")
    ind = m.group(1) if m.lastindex and m.lastindex >= 1 else ""
    body = "\n".join((ind + ln if ln.strip() else "") for ln in snippet.strip("\n").splitlines())
    out = text[:m.end()] + "\n" + ind + marker + "\n" + body + text[m.end():]
    print(f"[OK] {label}")
    return out
