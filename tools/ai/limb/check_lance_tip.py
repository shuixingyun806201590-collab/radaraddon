"""Run at repo root with JDK 17. Uses real limb traversal with simulated level and movement veto."""
from pathlib import Path
import subprocess
import tempfile
work=tempfile.TemporaryDirectory()
d=Path(work.name)
src=Path('src/main/java/com/yourname/radaraddon/limb')
for name in ['LimbChain','LimbWorldCells','LimbLineCells','LimbCells','LimbHingeShape']:
 (d/(name+'.java')).write_bytes((src/(name+'.java')).read_bytes())
def stub(pkg,name,body):
 (d/(name+'.java')).write_text('package '+pkg+'; public '+body)
stub('net.minecraft.core','BlockPos','record BlockPos(int k) {}')
stub('net.minecraft.core','Direction','enum Direction { SOUTH }')
stub('com.yourname.radaraddon.cannon.lance','LanceModuleBlock','class LanceModuleBlock {}')
stub('net.minecraft.server.level','ServerLevel','''class ServerLevel {
 public boolean loaded=true;
 public boolean isLoaded(net.minecraft.core.BlockPos p){return loaded || p.k()<13;}
 public ServerLevel getBlockState(net.minecraft.core.BlockPos p){assert isLoaded(p); k=p.k(); return this;}
 public int k;
 public Object getBlock(){return k>=11 && k<=15 ? new com.yourname.radaraddon.cannon.lance.LanceModuleBlock() : this;}
}''')
(d/'Probe.java').write_text("""package com.yourname.radaraddon.limb;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
class LimbKinematics {static double[] forward(int i){throw new AssertionError();} static double[] right(int i){throw new AssertionError();}} class LimbAssembler {
 static BlockPos at(BlockPos base,Direction f,int k,int a,int b){return new BlockPos(k);}
 static int cell(ServerLevel l,BlockPos p,Direction d){
 return switch(p.k()){case 1,4,9,10->LimbChain.JOINT; default->p.k()<11?LimbChain.BLOCK:LimbChain.END;};
 }
}
class LimbHingeBlock {static int[] hingeOf(ServerLevel s){return new int[]{1,0,0,0,0};}}
public class Probe {
 public static void main(String[] args){
 var l=new ServerLevel();
 var world=new LimbWorldCells(l,new BlockPos(0),Direction.SOUTH);
 var c=LimbChain.parse(world);
 assert c.ok() && c.cells.size()==4;
 assert c.cells.get(3).length==6;
 assert c.cells.get(3)[5][0]==15;
 assert LimbChain.segment(world,c.hinges[3],-1).cells.get(0).length==6;
 l.loaded=false;
 assert LimbChain.parse(world).cells.get(3).length==3;
 System.out.println("PASS 1/4/9/10 hinges, five BLOCK modules, full and segment assembly, unloaded cutoff");
 }
}""")
subprocess.run(['javac','-encoding','UTF-8','-d',str(d),*map(str,d.glob('*.java'))],check=True)
subprocess.run(['java','-ea','-cp',str(d),'com.yourname.radaraddon.limb.Probe'],check=True)

work.cleanup()
