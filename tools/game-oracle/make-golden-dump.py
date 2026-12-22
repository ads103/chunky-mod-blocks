#!/usr/bin/env python3
"""Turns the output of bake.sh into the golden file of the tests: sorted, floats rounded to 5 decimals, gzip.

usage: make-golden-dump.py <raw.jsonl> <game-quads.jsonl.gz>
"""
import gzip
import json
import sys

raw, out = sys.argv[1], sys.argv[2]
refs = 0
quads = 0
with open(raw) as f:
    lines = [json.loads(l) for l in f]
lines.sort(key=lambda d: (d['m'], d['x'], d['y'], d['uvlock']))
# mtime=0 keeps the file the same when nothing changed
with open(out, 'wb') as raw_out, gzip.GzipFile(fileobj=raw_out, mode='wb', compresslevel=9, mtime=0) as g:
    for d in lines:
        for q in d['q']:
            q['v'] = [[round(c, 5) + 0.0 for c in v] for v in q['v']]
            quads += 1
        g.write((json.dumps(d, separators=(',', ':')) + '\n').encode('utf-8'))
        refs += 1
print(refs, 'references', quads, 'quads')
