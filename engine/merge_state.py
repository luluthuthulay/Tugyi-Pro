#!/usr/bin/env python3
"""Merge the two probe jobs' automation state (2026-12-10).

Usage: merge_state.py <blocklist-a> <blocklist-b> <state-a> <state-b>
Any argument may point at a missing file (treated as empty).

Writes, in the current checkout:
  engine/blocklist.txt     - repo copy plus any identity lines the
                             probe jobs appended (phone-reported
                             dead merges), deduplicated by identity
  engine/sources-auto.json - per-URL / per-health-key merge where
                             the entry with the later updated_run
                             wins; last_discovery = the later one
"""

import datetime
import json
import sys


def read_lines(path):
    try:
        with open(path) as f:
            return [ln.rstrip("\n") for ln in f]
    except Exception:
        return []


def identity_of(line):
    line = line.strip()
    if not line or line.startswith("#") or "://" not in line:
        return None
    scheme, rest = line.split("://", 1)
    body = rest.split("#", 1)[0].split("?", 1)[0]
    userinfo, _, hostport = body.rpartition("@")
    host, _, port = hostport.rpartition(":")
    if not host or not port.isdigit():
        return None
    return (scheme.lower(), userinfo, host.lower(), int(port))


def merge_blocklist(paths):
    base = read_lines("engine/blocklist.txt")
    have = {identity_of(ln) for ln in base}
    have.discard(None)
    extra = []
    for path in paths:
        for ln in read_lines(path):
            ident = identity_of(ln)
            if ident is not None and ident not in have:
                have.add(ident)
                extra.append(ln.strip())
    if extra:
        today = datetime.datetime.now(
            datetime.timezone.utc).strftime("%Y-%m-%d")
        with open("engine/blocklist.txt", "a") as f:
            f.write(f"\n# auto {today}: phone-reported dead from Myanmar "
                    f"(merged by commit job)\n")
            for ln in extra:
                f.write(ln + "\n")
    print(f"blocklist: {len(extra)} new identities merged")


def load_state(path):
    try:
        with open(path) as f:
            st = json.load(f)
        if isinstance(st, dict):
            return st
    except Exception:
        pass
    return {}


def merge_states(paths):
    merged = {"sources": {}, "health": {}, "last_discovery": ""}
    try:
        with open("engine/sources-auto.json") as f:
            cur = json.load(f)
        if isinstance(cur, dict):
            merged["sources"].update(cur.get("sources", {}))
            merged["health"].update(cur.get("health", {}))
            merged["last_discovery"] = cur.get("last_discovery", "")
    except Exception:
        pass
    for path in paths:
        st = load_state(path)
        for section in ("sources", "health"):
            for key, ent in st.get(section, {}).items():
                old = merged[section].get(key)
                if old is None or str(ent.get("updated_run", "")) >= str(
                        old.get("updated_run", "")):
                    merged[section][key] = ent
        if str(st.get("last_discovery", "")) > merged["last_discovery"]:
            merged["last_discovery"] = st["last_discovery"]
    with open("engine/sources-auto.json", "w") as f:
        json.dump(merged, f, indent=1, sort_keys=True)
    print(f"sources-auto: {len(merged['sources'])} sources, "
          f"{len(merged['health'])} health entries")


def main():
    args = sys.argv[1:5]
    while len(args) < 4:
        args.append("")
    merge_blocklist(args[:2])
    merge_states(args[2:4])


if __name__ == "__main__":
    main()
