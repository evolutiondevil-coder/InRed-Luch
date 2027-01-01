#!/usr/bin/env python3
"""Еталони за климатичния тест: ac.txt (изходът на tools/acgen) -> core/src/test/resources/ac_vectors.txt.gz
От всяка таблица: сигналът за изключване и по 4 случайни състояния за всеки режим. Не минава през build_db.py."""
import collections, gzip, random, sys

src, out = sys.argv[1:3]
rnd = random.Random(11); lines = []; ident = None; off = None; modes = collections.defaultdict(list)

def flush():
    if ident is None: return
    if off: lines.append(f'{ident}|X|off|{off[2]}|{off[3]}')
    for m in sorted(modes):
        for p in rnd.sample(modes[m], min(4, len(modes[m]))): lines.append(ident + '|' + '|'.join(p))

for l in open(src):
    p = l.rstrip('\n').split('|')
    if p[0] == 'T': flush(); ident = f'g{p[1]}.{p[2]}'; off = None; modes.clear()
    elif p[0] == 'X' and p[1] == 'off': off = p
    elif p[0] == 'S': modes[p[1]].append(p)
flush()
with gzip.GzipFile(out, 'wb', mtime=0) as f: f.write('\n'.join(lines).encode())
print(len(lines), 'еталона')
