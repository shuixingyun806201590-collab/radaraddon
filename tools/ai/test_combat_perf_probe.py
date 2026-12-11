import subprocess,tempfile
from pathlib import Path
src=Path('src/main/java/com/yourname/radaraddon/debug/CombatPerfProbe.java')
java='''import com.yourname.radaraddon.debug.CombatPerfProbe;public class ProbeCheck{public static void main(String[] a)throws Exception{long[] row=new long[CombatPerfProbe.WIDTH];if(CombatPerfProbe.start()!=0)throw new AssertionError("default off");CombatPerfProbe.count(2);CombatPerfProbe.drain(row,0);if(row[2]!=0)throw new AssertionError("disabled work");CombatPerfProbe.enable(true);Thread[] ts=new Thread[4];for(int i=0;i<4;i++){ts[i]=new Thread(()->{for(int n=0;n<1000;n++)CombatPerfProbe.count(2);});ts[i].start();}long total=0;for(Thread t:ts){CombatPerfProbe.drain(row,0);total+=row[2];t.join();}CombatPerfProbe.drain(row,0);total+=row[2];if(total!=4000)throw new AssertionError("concurrent event loss "+total);long t=CombatPerfProbe.start();CombatPerfProbe.end(0,t);CombatPerfProbe.drain(row,0);if(row[0]<=0)throw new AssertionError("time");CombatPerfProbe.enable(false);CombatPerfProbe.count(2);CombatPerfProbe.drain(row,0);for(long x:row)if(x!=0)throw new AssertionError("stop reset");if(CombatPerfProbe.CSV.split(",").length!=CombatPerfProbe.WIDTH)throw new AssertionError("schema");System.out.println("PASS probe: default off, 4000 concurrent events conserved, timing, stop reset, CSV width");}}'''
with tempfile.TemporaryDirectory() as td:
 p=Path(td)/'ProbeCheck.java';p.write_text(java)
 subprocess.run(['javac','--release','17','-encoding','UTF-8','-d',td,str(src),str(p)],check=True)
 subprocess.run(['java','-cp',td,'ProbeCheck'],check=True)
