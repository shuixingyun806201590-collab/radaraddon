"""SinglePlayerThreadTune.c2meWorkers on the real source: half the logical cores minus one, at least two, never above C2ME's own."""
from pathlib import Path
import subprocess,tempfile,re,shutil
src=(Path(__file__).resolve().parents[2]/'src/main/java/com/yourname/radaraddon/world/SinglePlayerThreadTune.java').read_text(encoding='utf-8')
i=src.index('    static int c2meWorkers(');j=src.index('\n    }\n',i)+6
body='public class T {'+src[i:j]+'''
 static void ok(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[] a){
  ok(c2meWorkers(16,12)==7,"16 threads: 7 workers");ok(c2meWorkers(8,5)==3,"8 threads: 3");ok(c2meWorkers(4,2)==2,"floor two");
  ok(c2meWorkers(32,6)==6,"never above C2ME's own");ok(c2meWorkers(2,1)==1,"never above a one-worker pool");
  System.out.println("PASS 5 thread tune checks");}}'''
with tempfile.TemporaryDirectory() as t:
 Path(t,'T.java').write_text(body);subprocess.run(['javac','-d',t,str(Path(t,'T.java'))],check=True)
 r=subprocess.run(['java','-cp',t,'T'],capture_output=True,text=True);print(r.stdout,end='');assert r.returncode==0,r.stderr
