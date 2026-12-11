"""Run the production planner against clock corrections and a recorded frame sequence."""
from pathlib import Path
import subprocess
import tempfile
import sys

ROOT = Path(__file__).resolve().parents[4]
SOURCE = 'src/main/java/com/yourname/radaraddon/dhground/client/cloud/CloudGroundShadowPlan.java'
TEST = r'''
package com.yourname.radaraddon.dhground.client.cloud;
import java.nio.file.*;
public class ShadowClockChecks {
 static void require(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args)throws Exception {
  CloudGroundShadowPlan p=new CloudGroundShadowPlan();
  for(int i=0;i<8;i++){p.begin(0,100,0,100,i*.1,63,0);p.complete(100,i*.1);}
  p.begin(0,100,0,105,0,63,0);
  require(p.fade(105,0)==1,"fully faded");
  p.begin(0,100,0,99,.2,63,0);
  require(p.ready()&&p.fade(99,.2)==1,"small correction must retain shadow and fade");
  require(p.tick()==105,"pending density snapshot stays frozen");
  p.begin(0,100,0,20,0,63,0);
  require(!p.ready()&&p.tick()==20,"large rewind restarts");
  for(int i=0;i<8;i++){p.begin(0,100,0,20,i*.1,63,0);p.complete(20,i*.1);}
  p.begin(0,100,0,120,0,63,0);require(!p.ready(),"expired map drops");
  p.begin(0,100,0,120,0,63,Math.PI);require(p.layer()==-1,"night drops");
  p=new CloudGroundShadowPlan();int frames=0,corrections=0,losses=0;double before=0,angle=0;
  for(String line:Files.readAllLines(Path.of(args[0])).subList(1,Files.readAllLines(Path.of(args[0])).size())){
   String[] c=line.split(",");long tick=Long.parseLong(c[0]);double partial=Double.parseDouble(c[1]),sun=Double.parseDouble(c[2]);
   double now=tick+partial;boolean ready=p.ready();boolean correction=frames>0&&now<before&&now-before>=-20&&Math.abs(sun-angle)<.001;
   int layer=p.begin(0,100,0,tick,partial,63,sun);
   if(correction){corrections++;if(ready&&!p.ready())losses++;}
   if(layer>=0)p.complete(tick,partial);
   before=now;angle=sun;frames++;
  }
  require(corrections>0&&losses==0,"recorded time corrections lost ready shadow: "+losses);
  System.out.println("PASS production planner; frames="+frames+" corrections="+corrections+" correction_losses="+losses);
 }
}
'''
with tempfile.TemporaryDirectory() as tmp:
    tmp = Path(tmp)
    source = subprocess.check_output(['git','show',sys.argv[1]+':'+SOURCE]).decode('utf-8') if len(sys.argv)>1 else (ROOT/SOURCE).read_text(encoding='utf-8')
    (tmp/'CloudGroundShadowPlan.java').write_text(source,encoding='utf-8')
    (tmp/'ShadowClockChecks.java').write_text(TEST,encoding='utf-8')
    subprocess.run(['javac','--release','17','-d',str(tmp),str(tmp/'CloudGroundShadowPlan.java'),str(tmp/'ShadowClockChecks.java')],check=True)
    subprocess.run(['java','-cp',str(tmp),'com.yourname.radaraddon.dhground.client.cloud.ShadowClockChecks',str(Path(__file__).with_name('shadow-clock-sample.csv'))],check=True)
