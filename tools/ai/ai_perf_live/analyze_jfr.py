"""Summarize bounded JFR window records; sampled CPU is not GPU time."""
from pathlib import Path
from collections import Counter,defaultdict
import json
ROOT=Path(__file__).resolve().parents[3];OUT=ROOT/'build/ai-perf-live/run'
groups=defaultdict(Counter)
for line in (OUT/'window-events.jsonl').open(encoding='utf8'):
 e=json.loads(line)
 if e['phase'].startswith('spawn') or not e['event'].endswith('Sample'):continue
 stack=e['stack'];top=next((s for s in stack if not s.startswith(('java.','jdk.','sun.'))),stack[0] if stack else 'unknown')
 groups[(e['phase'],e['thread'])][top]+=1
result=[{'phase':p,'thread':t,'samples':sum(c.values()),'top':c.most_common(12)} for (p,t),c in groups.items()]
(OUT/'jfr-summary.json').write_text(json.dumps(result,indent=2),encoding='utf8')
print('Summarized',len(result),'phase/thread groups')
