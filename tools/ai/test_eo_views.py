"""Production preview scheduler: shared budget, nesting protection, fairness and stale viewers."""
from pathlib import Path
import os, shutil, subprocess, tempfile

def jdk_tools():
    javac=os.environ.get('RADAR_JAVAC') or shutil.which('javac') or r'C:\Program Files\BellSoft\LibericaJDK-17\bin\javac.exe'
    java=str(Path(javac).with_name('java.exe' if str(javac).lower().endswith('.exe') else 'java'))
    return javac, java

def main():
    root=Path(__file__).resolve().parents[2]
    p=root/'src/main/java/com/yourname/radaraddon/client/eo'
    javac, runner = jdk_tools()
    probe='''import com.yourname.radaraddon.client.eo.EoSubviewSchedule;
public class ViewProbe {
 static int n;static void check(boolean b,String label){n++;if(!b)throw new AssertionError(label);}
 public static void main(String[]args){
  var s=new EoSubviewSchedule();check(s.claim("a",0,0),"first view");check(!s.claim("b",1,0),"cannot nest");s.finish(1000);
  check(!s.claim("a",0,100000000),"global 5Hz cap");check(s.claim("b",1,200000000),"waiting second view served");s.finish(1000);
  check(!s.claim("a",0,200000000),"only one extra world view in a frame");
  check(s.claim("a",0,400000000),"fairness");s.finish(100000000);
  check(!s.claim("a",0,600000000),"expensive shader lowers preview refresh");
  check(s.claim("a",0,1400000000),"overload eventually refreshes");s.finish(1);
  s.reset();check(s.claim("c",0,0),"world/session reset");s.finish(1);
  check(s.claim("d",0,300000000),"hidden old viewer expires");s.finish(1);
  for(int fps:new int[]{30,60,144}){
   var f=new EoSubviewSchedule();int grants=0;
   for(int frame=0;frame<fps*4;frame++){
    long now=(long)(frame*1e9/fps);
    for(String source:new String[]{"missile","pod","periscope","display"})if(f.claim(source,0,now)){grants++;f.finish(1000);}
   }
   check(grants<=20,"global budget independent of fps/device count");check(grants>=16,"no starvation from same-frame retries");
  }
  System.out.println("EO preview scheduler assertions: "+n+" passed");
 }
}'''
    with tempfile.TemporaryDirectory(prefix='eo-view-') as tmp:
        w=Path(tmp);(w/'ViewProbe.java').write_text(probe,encoding='utf-8')
        subprocess.run([javac,'-encoding','UTF-8','-d',str(w/'out'),str(p/'EoSubviewRequest.java'),str(p/'EoSubviewSchedule.java'),str(w/'ViewProbe.java')],check=True)
        subprocess.run([runner,'-cp',str(w/'out'),'ViewProbe'],check=True)

if __name__=='__main__':main()
