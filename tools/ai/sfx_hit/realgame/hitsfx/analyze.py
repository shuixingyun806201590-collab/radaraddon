import re,sys,collections
L=open(sys.argv[1],errors='replace').read().splitlines()
rep=collections.Counter(); ticks=[]; sent=[]; plays=collections.Counter(); gated=0; cnt={}; climax=None; muted=0; fb=collections.Counter()
for l in L:
  m=re.search(r'\[HITSFX\] report (\w+) (\w+) (\w+) origin=(\d)',l)
  if m: rep[(m.group(1),m.group(2),m.group(3))]+=1
  m=re.search(r'\[HITSFX\] tick (\d+) dim=\S+ events=(\d+) sentEntries=(\d+)',l)
  if m: ticks.append(int(m.group(2))); sent.append(int(m.group(3)))
  if '[HITSFX] gated' in l: gated+=1
  if 'client muted CBC' in l: muted+=1
  m=re.search(r'\[HITSFX\] client fallback (\S+)',l)
  if m: fb[m.group(1)]+=1
  m=re.search(r'\[HITSFX\] client play (\S+)',l)
  if m: plays[m.group(1)]+=1
  m=re.search(r'\[SFXTEST\] COUNT (\S+) = (\d+)',l)
  if m: cnt[m.group(1)]=int(m.group(2))
  m=re.search(r'CLIENT max new sounds started per tick = (\d+) over (\d+)',l)
  if m: climax=(int(m.group(1)),int(m.group(2)))
kinds=collections.Counter()
for (k,mat,c),n in rep.items(): kinds[k+('('+mat+')' if k=='SURFACE' else '')]+=n
print('server reports by kind:',dict(kinds))
print('gated by shot gate:',gated,'| muted CBC hit sounds (client):',muted,'| fallbacks:',dict(fb))
print('server: ticks with events',len(ticks),'max merged events/tick',max(ticks) if ticks else 0,'max entries sent/tick',max(sent) if sent else 0)
print('client: plays',sum(plays.values()),'kinds',len(plays),'max started/tick',climax)
print('CBC/vanilla sounds heard:',{k:v for k,v in cnt.items() if not k.startswith('radaraddon:')})
print('ours heard:',sum(v for k,v in cnt.items() if k.startswith('radaraddon:')), sorted(k.split(':')[1] for k in cnt if k.startswith('radaraddon:')))
