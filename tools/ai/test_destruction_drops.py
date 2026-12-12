"""Blast item drops follow vanilla decay (1/power), never from ships, at most 48 per blast. No Minecraft."""
import os, shutil, subprocess, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon/destruction/DestructionDrops.java'
TEST = r'''
package com.yourname.radaraddon.destruction;
public class DropsTest { static int n,f; static void c(boolean ok,String m){n++;if(!ok){f++;System.out.println("FAIL "+m);}}
 public static void main(String[] a) throws Exception {
  c(!DestructionDrops.suppressShipSpill(),"ordinary drops before scope");
  DestructionDrops.enterShip();
  try {
   c(DestructionDrops.suppressShipSpill(),"ship container spill veto");
   DestructionDrops.enterShip();
   try { throw new IllegalStateException(); }
   catch(IllegalStateException expected) {}
   finally { DestructionDrops.leaveShip(); }
   c(DestructionDrops.suppressShipSpill(),"nested exception retains outer veto");
   boolean[] other={true};
   Thread t=new Thread(()->other[0]=DestructionDrops.suppressShipSpill());
   t.start();t.join();c(!other[0],"no leakage to other thread");
  } finally { DestructionDrops.leaveShip(); }
  c(!DestructionDrops.suppressShipSpill(),"ordinary drops after scope");
  c(DestructionDrops.chance(4)==0.25,"TNT-like power 4 -> 25%");
  c(DestructionDrops.chance(0.5)==1.0&&DestructionDrops.chance(Double.NaN)==0.0,"bounds");
  c(!DestructionDrops.roll(7L,4,0,0.0),"ship blocks never drop");
  c(!DestructionDrops.roll(0L,4,DestructionDrops.MAX_PER_BLAST,0.0),"cap per blast");
  c(DestructionDrops.roll(0L,4,0,0.2)&&!DestructionDrops.roll(0L,4,0,0.3),"roll against chance");
  java.util.Random r=new java.util.Random(1);int drops=0;
  for(int i=0;i<5000;i++)if(DestructionDrops.roll(0L,8,drops,r.nextDouble()))drops++;
  c(drops==DestructionDrops.MAX_PER_BLAST,"5000 broken blocks give at most 48 items, got "+drops);
  if(f>0)System.exit(1);System.out.println("PASS "+n+" destruction drops");}}
'''
def main():
    jdk = os.environ.get('JAVA_HOME')
    javac = str(Path(jdk) / 'bin' / 'javac') if jdk else shutil.which('javac')
    java = str(Path(javac).with_name('java'))
    with tempfile.TemporaryDirectory() as t:
        Path(t, 'DropsTest.java').write_text(TEST, encoding='utf-8')
        subprocess.run([javac, '-encoding', 'UTF-8', '-d', t, str(SRC), str(Path(t, 'DropsTest.java'))], check=True)
        subprocess.run([java, '-cp', t, 'com.yourname.radaraddon.destruction.DropsTest'], check=True)
if __name__ == '__main__':
    main()
