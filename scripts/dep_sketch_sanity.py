#!/usr/bin/env python3
"""Corpus-specific sanity check for full dependency sketches.

  capture: save /api/sketch/{noun}/dep for a set of nouns as the baseline
  compare: fetch the same sketches again and report any difference from the baseline

The baseline belongs to one index, so it lives in diagnostics/ (not under version control).

  python scripts/dep_sketch_sanity.py capture --url http://localhost:8080
  python scripts/dep_sketch_sanity.py compare --url http://localhost:8080
"""
import argparse
import json
import sys
import time
import urllib.request
from pathlib import Path

NOUNS = ["model", "theory", "hypothesis", "representation", "memory",
         "attention", "mechanism", "explanation", "concept", "evidence"]
DEFAULT_DIR = Path(__file__).resolve().parent.parent / "diagnostics" / "dep-sketch-sanity"


def fetch(url, noun):
    started = time.time()
    with urllib.request.urlopen(f"{url}/api/sketch/{noun}/dep", timeout=1800) as r:
        data = json.load(r)
    return data, time.time() - started


def summary(sketch):
    """relation id -> (total_matches, [(lemma, pos, frequency, logDice rounded to 4 places)])"""
    out = {}
    for rel_id, rel in (sketch.get("patterns") or {}).items():
        colls = [(c.get("lemma"), c.get("pos"), c.get("frequency"), round(float(c.get("log_dice", c.get("logDice", 0))), 4))
                 for c in rel.get("collocations") or []]
        out[rel_id] = (rel.get("total_matches"), colls)
    return out


def capture(url, folder):
    folder.mkdir(parents=True, exist_ok=True)
    timings = {}
    for noun in NOUNS:
        data, secs = fetch(url, noun)
        (folder / f"{noun}.json").write_text(json.dumps(data, indent=1), encoding="utf-8")
        timings[noun] = round(secs, 1)
        print(f"{noun}: {secs:.1f} s", flush=True)
    (folder / "timings.json").write_text(json.dumps(timings, indent=1), encoding="utf-8")


def above_tie(rows, full):
    """Rows strictly above the lowest logDice of a full (cut-off) list, as a set; all rows if not full.
    Collocates tied at the cut-off can be swapped in or out arbitrarily, so they are not compared."""
    if not full or not rows:
        return set(rows), None
    cut = min(r[3] for r in rows)
    return {r for r in rows if r[3] > cut}, cut


def compare(url, folder, limit=20):
    baseline_times = json.loads((folder / "timings.json").read_text(encoding="utf-8"))
    failures = 0
    for noun in NOUNS:
        old = summary(json.loads((folder / f"{noun}.json").read_text(encoding="utf-8")))
        data, secs = fetch(url, noun)
        new = summary(data)
        diffs, notes = [], []
        for rel in sorted(set(old) | set(new)):
            if rel not in new:
                diffs.append(f"  {rel}: missing (baseline had {old[rel][0]} matches)")
                continue
            if rel not in old:
                diffs.append(f"  {rel}: new relation ({new[rel][0]} matches)")
                continue
            (ot, oc), (nt, nc) = old[rel], new[rel]
            full = len(oc) >= limit or len(nc) >= limit
            o_set, o_cut = above_tie(oc, full)
            n_set, n_cut = above_tie(nc, full)
            cut = max(c for c in (o_cut, n_cut, float("-inf")) if c is not None)
            o_set = {r for r in o_set if r[3] > cut} if full else o_set
            n_set = {r for r in n_set if r[3] > cut} if full else n_set
            if o_set != n_set:
                diffs.append(f"  {rel}: only baseline {sorted(o_set - n_set)[:3]}, only new {sorted(n_set - o_set)[:3]}")
            elif not full and ot != nt:
                diffs.append(f"  {rel}: total_matches {ot} -> {nt}")
            elif full and ot != nt:
                notes.append(f"  {rel}: ties at logDice {cut:g} filled the last places differently")
        status = "OK  " if not diffs else "DIFF"
        print(f"{status} {noun}: {secs:.1f} s (baseline {baseline_times.get(noun)} s), {len(new)} relations",
              flush=True)
        for d in diffs + notes:
            print(d)
        failures += bool(diffs)
    print(f"\n{len(NOUNS) - failures}/{len(NOUNS)} nouns identical to the baseline above any tie at the cut-off")
    return failures


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("mode", choices=["capture", "compare"])
    p.add_argument("--url", default="http://localhost:8080")
    p.add_argument("--dir", type=Path, default=DEFAULT_DIR)
    a = p.parse_args()
    if a.mode == "capture":
        capture(a.url.rstrip("/"), a.dir)
    else:
        sys.exit(1 if compare(a.url.rstrip("/"), a.dir) else 0)


if __name__ == "__main__":
    main()
