#!/usr/bin/env python3
"""Audit world-render trace sampling intervals, not actual display FPS."""
import argparse
import csv
import json
import math
import statistics
from collections import Counter


def number(row, key):
    try:
        v = float(row[key])
        return v if math.isfinite(v) and v >= 0 else None
    except (KeyError, TypeError, ValueError):
        return None


def classify(row):
    w = number(row, 'whole_ms')
    counts = [number(row, k) for k in ('flip_calls','poll_calls')]
    if w is None or w <= 0:
        return 'invalid_duration'
    if any(v is None or not v.is_integer() for v in counts):
        return 'unknown_counter'
    if any(v > 1 for v in counts):
        return 'multi_call_interval'
    if counts == [1, 1]:
        return 'single_call_interval'
    return 'incomplete_counter'


def quantile(a, p):
    # Match DhGroundFrameTrace.q: nearest rank (not linear interpolation).
    i = max(0, min(len(a)-1, math.ceil(p*len(a))-1))
    return a[i]


def metrics(rows):
    a = sorted(v for r in rows if (v := number(r, 'whole_ms')) is not None and v > 0)
    if not a:
        return {'intervals':0}
    return {'intervals':len(a), 'duration_ms':sum(a),
            'interval_rate_hz':1000/statistics.mean(a),
            'p99_ms':quantile(a,.99),
            'slowest_1pct_interval_rate_hz':1000/statistics.mean(a[-max(1,math.floor(len(a)*.01+.5)):]),
            'max_ms':a[-1], 'over_100_ms':sum(x>100 for x in a)}


def audit(rows):
    groups = Counter(classify(r) for r in rows)
    pairs = 0
    mismatch = 0
    for a,b in zip(rows, rows[1:]):
        t,u,w = number(a,'t_ms'),number(b,'t_ms'),number(a,'whole_ms')
        if None not in (t,u,w):
            pairs += 1
            mismatch += abs(u-t-w) > .01
    singles = [r for r in rows if classify(r)=='single_call_interval']
    exceptions = [{k:r.get(k) for k in ('t_ms','whole_ms','flip_calls','poll_calls')} | {'class':classify(r)} for r in rows if classify(r)!='single_call_interval']
    return {'scope':'World-render sampling intervals. Flip/poll counts are call counts, not proof of actual presentation or GPU completion.',
            'classification_counts':dict(groups), 'timestamp_pairs':pairs,
            'timestamp_mismatches_over_0_01_ms':mismatch,
            'all_intervals':metrics(rows), 'single_call_intervals':metrics(singles),
            'exception_count':len(exceptions), 'exception_examples':exceptions[:50]}


def self_test():
    r = {'t_ms':'0','whole_ms':'20','flip_calls':'1','poll_calls':'1'}
    assert classify(r)=='single_call_interval'
    assert classify(dict(r,flip_calls='78'))=='multi_call_interval'
    assert classify(dict(r,poll_calls='74'))=='multi_call_interval'
    assert classify(dict(r,poll_calls='0'))=='incomplete_counter'
    assert classify(dict(r,poll_calls='NaN'))=='unknown_counter'
    assert classify(dict(r,flip_calls='1.5'))=='unknown_counter'
    assert classify(dict(r,whole_ms='0'))=='invalid_duration'
    assert audit([r,dict(r,t_ms='20')])['timestamp_mismatches_over_0_01_ms']==0
    assert audit([r,dict(r,t_ms='18')])['timestamp_mismatches_over_0_01_ms']==1
    assert audit([r,dict(r,whole_ms='800',flip_calls='78')])['single_call_intervals']['max_ms']==20
    assert audit([])['all_intervals']['intervals']==0
    assert metrics([dict(r,whole_ms='10'),dict(r,whole_ms='30')])['p99_ms']==30
    assert quantile(list(range(1,101)),.99)==99
    assert metrics([dict(r,whole_ms='10')]*149+[dict(r,whole_ms='20')])['slowest_1pct_interval_rate_hz']==1000/15
    print('14 assertions passed')


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('csv',nargs='?')
    p.add_argument('--self-test',action='store_true')
    a=p.parse_args()
    if a.self_test: self_test()
    if a.csv:
        with open(a.csv,encoding='utf-8-sig',newline='') as f:
            reader=csv.DictReader(f)
            required={'t_ms','whole_ms','flip_calls','poll_calls'}
            if not required.issubset(reader.fieldnames or []):
                p.error('required interval columns missing')
            print(json.dumps(audit(list(reader)),indent=2,allow_nan=False))
    elif not a.self_test: p.error('provide CSV or --self-test')


if __name__=='__main__': main()
