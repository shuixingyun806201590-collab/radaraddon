#!/usr/bin/env python3
"""Offline FarMesh frame trace audit; overlapping timers are not additive."""
import argparse
import csv
import json
import math
import statistics
from pathlib import Path


def num(row, key):
    try:
        value = float(row[key])
        return value if math.isfinite(value) and value >= 0 else None
    except (KeyError, TypeError, ValueError):
        return None

def percentile(values, p):
    if not values:
        return None
    s = sorted(values)
    i = (len(s)-1)*p
    lo = int(i)
    return s[lo] + (s[min(lo+1, len(s)-1)]-s[lo])*(i-lo)

def stages(row):
    keys = ('level_event_end_ms','render_end_begin_ms','render_end_done_ms',
            'next_render_start_begin_ms','next_render_start_done_ms')
    whole = num(row, 'whole_ms')
    offsets = [num(row, key) for key in keys]
    if whole is None or any(v is None for v in offsets):
        return None
    # Boundaries are relative to AFTER_SKY. Reject inconsistent hook order;
    # tolerate 0.1 ms rounding only. A large unobserved tail remains explicit.
    if any(a > b + .1 for a,b in zip([0]+offsets, offsets+[whole])):
        return None
    points = [0]
    for v in offsets:
        points.append(max(points[-1], min(whole, v)))
    points.append(whole)
    names = ('to_level_end','level_to_render_end','render_end_hook',
             'between_render_hooks','next_start_hook','unobserved_tail')
    return {name: max(0,b-a) for name,a,b in zip(names,points,points[1:])}

def audit(rows):
    rows = [r for r in rows if (num(r,'whole_ms') or 0)>0]
    times = [num(r,'whole_ms') for r in rows]
    out = {'frames':len(rows),'mean_fps':1000/statistics.mean(times) if times else None,
           'p99_ms':percentile(times,.99),'max_ms':max(times,default=None)}
    out['thresholds'] = {}
    for threshold in (33,50,100):
        slow = [r for r in rows if num(r,'whole_ms')>threshold]
        signals = dict.fromkeys(('post_level_majority','flip_or_poll_majority',
                                 'server_sample_over_50','gc_observed',
                                 'invalid_hooks','unobserved_tail_majority'),0)
        dominant = {}
        for r in slow:
            w = num(r,'whole_ms'); level = num(r,'level_ms')
            signals['post_level_majority'] += level is not None and w-level>w/2
            signals['flip_or_poll_majority'] += max(num(r,'flip_ms') or 0,num(r,'poll_ms') or 0)>w/2
            signals['server_sample_over_50'] += (num(r,'server_tick_ms') or 0)>50
            signals['gc_observed'] += (num(r,'gc_n') or 0)>0
            d = stages(r)
            if d is None:
                signals['invalid_hooks'] += 1
            else:
                signals['unobserved_tail_majority'] += d['unobserved_tail']>w/2
                name = max(d,key=d.get)
                dominant[name] = dominant.get(name,0)+1
        out['thresholds'][str(threshold)] = {'frames':len(slow),'overlapping_signals':signals,'largest_recorded_interval':dominant}
    out['worst_frames'] = [{'t_ms':num(r,'t_ms'),'whole_ms':num(r,'whole_ms'),
                           'intervals_ms':stages(r)} for r in sorted(rows,key=lambda r:num(r,'whole_ms'),reverse=True)[:10]]
    return out

def self_test():
    r = dict(whole_ms='100',level_ms='10',level_event_end_ms='10',render_end_begin_ms='20',render_end_done_ms='25',next_render_start_begin_ms='90',next_render_start_done_ms='95',flip_ms='40',poll_ms='40')
    assert sum(stages(r).values()) == 100
    assert stages(r)['between_render_hooks'] == 65
    assert stages(dict(r,next_render_start_begin_ms='3')) is None
    assert stages(dict(r,render_end_done_ms='NaN')) is None
    assert stages(dict(r,next_render_start_done_ms='101')) is None
    assert stages(dict(r,whole_ms='200'))['unobserved_tail'] == 105
    assert audit([r])['thresholds']['50']['overlapping_signals']['flip_or_poll_majority'] == 0
    assert audit([])['mean_fps'] is None
    assert percentile([1,3],.5)==2
    assert num({'x':'inf'},'x') is None
    print('10 self-tests passed')

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('csv',nargs='?',type=Path)
    p.add_argument('--self-test',action='store_true')
    a=p.parse_args()
    if a.self_test: self_test()
    if a.csv:
        with a.csv.open(encoding='utf-8-sig',newline='') as f:
            reader=csv.DictReader(f)
            if 'whole_ms' not in (reader.fieldnames or []):
                p.error('missing whole_ms column')
            rows=list(reader)
        print(json.dumps(audit(rows),indent=2,allow_nan=False))
    elif not a.self_test: p.error('provide a CSV or --self-test')

if __name__=='__main__': main()
