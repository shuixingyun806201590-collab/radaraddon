"""Production promotion state, actual file failures, fixed/swap scenarios and normalization."""
import pathlib,sys,subprocess,tempfile
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parent))
import test_acm_train as train

def run(overrides=None):
 with tempfile.TemporaryDirectory() as d:
  root=pathlib.Path(d); sources=train.tree(overrides)
  sources.pop('AcmTrainHarness.java')
  sources['AcmReliabilityHarness.java']=(train.ROOT/'tools/ai/acm/AcmReliabilityHarness.java').read_text(encoding='utf-8')
  paths=[]
  for name,text in sources.items():
   p=root/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');paths.append(str(p))
  out=root/'out';out.mkdir()
  c=subprocess.run([train.tool('javac'),'-encoding','UTF-8','--release','17','-d',str(out),*paths],capture_output=True,text=True)
  if c.returncode: return c
  return subprocess.run([train.tool('java'),'-cp',str(out),'AcmReliabilityHarness',str(root/'files')],capture_output=True,text=True,timeout=30)
if __name__=='__main__':
 r=run();print(r.stdout);print(r.stderr);assert r.returncode==0
 # Restore the dangerous publication predicate while retaining new signatures.
 s=(train.TRAIN/'AcmTrainState.java').read_text(encoding='utf-8').replace('public boolean consumeProgress() { return publishReady; }','public boolean consumeProgress() { return championFitness > AcmFitness.NO_DATA + 0.5; }')
 bad=run({'AcmTrainState.java':s});assert bad.returncode!=0 and 'high training score only schedules validation' in bad.stderr
 print('PASS mutation: raw training-score publication fails')
 s=(train.TRAIN/'AcmPromotion.java').read_text(encoding='utf-8').replace('boolean blue = index % 2 == 0;', 'boolean blue = true;')
 bad=run({'AcmPromotion.java':s});assert bad.returncode!=0 and 'side swap' in bad.stderr
 print('PASS mutation: removing side swap fails')
 s=(train.TRAIN/'AcmTrainState.java').read_text(encoding='utf-8').replace('boolean blue = (round & 1) == 0;', 'boolean blue = true;')
 bad=run({'AcmTrainState.java':s});assert bad.returncode!=0 and 'training selection swaps sides' in bad.stderr
 print('PASS mutation: removing training selection side swap fails')
