"""台架 C：改 Forge toml 的键（按段），缺键就追加到该段末尾；打印改动。
用法：python settoml.py <file.toml> <section> key=value [key=value ...]   （value 原样写入，字符串自带引号）
"""
import re, sys

path, section, pairs = sys.argv[1], sys.argv[2], sys.argv[3:]
lines = open(path, encoding='utf-8').read().split('\n')
want = dict(p.split('=', 1) for p in pairs)
cur, start, end = None, None, None
for i, l in enumerate(lines):
    m = re.match(r'^\s*\[([^\]]+)\]\s*$', l)
    if m:
        if cur == section and end is None:
            end = i
        cur = m.group(1)
        if cur == section:
            start = i
if start is None:
    lines += ['', f'[{section}]']
    start, end = len(lines) - 1, len(lines)
if end is None:
    end = len(lines)
done = set()
for i in range(start + 1, end):
    m = re.match(r'^(\s*)([A-Za-z0-9_]+)\s*=\s*(.*)$', lines[i])
    if m and m.group(2) in want:
        k = m.group(2)
        if m.group(3).strip() != want[k]:
            print(f'{k}: {m.group(3).strip()} -> {want[k]}')
        lines[i] = f'{m.group(1)}{k} = {want[k]}'
        done.add(k)
add = [f'\t{k} = {v}' for k, v in want.items() if k not in done]
for k in want:
    if k not in done:
        print(f'{k}: (absent) -> {want[k]}')
lines[end:end] = add
open(path, 'w', encoding='utf-8').write('\n'.join(lines))
