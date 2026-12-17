"""Run the actual settle methods with a level that rejects a single read or update into a missing column."""
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory

root = Path(__file__).resolve().parents[2]
source = (root/'src/main/java/com/yourname/radaraddon/destruction/DestructionBreaker.java').read_text(encoding='utf8')
body = source[source.index('    private static final Direction[] SHAPE_ORDER'):source.index('    /** Level.destroyBlock')]
body += source[source.index('    static void settle(Level'):]
fixture = r"""
import java.util.*;
enum Direction {
 WEST(-1,0,0),EAST(1,0,0),DOWN(0,-1,0),UP(0,1,0),NORTH(0,0,-1),SOUTH(0,0,1);
 final int x,y,z;
 Direction(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 int getStepX(){return x;} int getStepZ(){return z;}
 Direction getOpposite(){return values()[ordinal()^1];}
}
record BlockPos(int x,int y,int z){
 int getX(){return x;} int getZ(){return z;}
 BlockPos relative(Direction d){return new BlockPos(x+d.x,y+d.y,z+d.z);}
}
class Block {static final int UPDATE_CLIENTS=2;}
class NeighborUpdater {static Direction[] UPDATE_ORDER=Direction.values();}
class BlockState {
 Block getBlock(){return new Block();}
 void updateIndirectNeighbourShapes(Level l,BlockPos p,int flags,int depth){l.indirect++;}
 void updateNeighbourShapes(Level l,BlockPos p,int flags,int depth){l.fullShape++;}
}
class Level {
 int full,fullShape,indirect;
 BlockState getBlockState(BlockPos p){return new BlockState();}
 void blockUpdated(BlockPos p,Block b){full++;}
}
class ServerLevel extends Level {
 boolean cancel,debug;
 Set<Long> missing=new HashSet<>();
 Set<Direction> event,updates=EnumSet.noneOf(Direction.class),shapes=EnumSet.noneOf(Direction.class);
 ServerLevel getChunkSource(){return this;}
 static long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
 Object getChunkNow(int x,int z){return missing.contains(key(x,z))?null:this;}
 boolean ready(BlockPos p){return getChunkNow(p.x()>>4,p.z()>>4)!=null;}
 BlockState getBlockState(BlockPos p){assert ready(p);return new BlockState();}
 boolean isDebug(){return debug;}
 void neighborChanged(BlockPos q, Block b, BlockPos p){
  assert ready(q);
  assert updates.add(Arrays.stream(Direction.values()).filter(d->p.relative(d).equals(q)).findFirst().orElseThrow());
 }
 void neighborShapeChanged(Direction d,BlockState state,BlockPos q,BlockPos p,int flags,int depth){
  assert ready(q)&&q.relative(d).equals(p)&&flags==2&&depth==511;
  assert shapes.add(d.getOpposite());
 }
}
record ForgeEventFactory(boolean isCanceled) {
 static ForgeEventFactory onNeighborNotify(ServerLevel l,BlockPos p,BlockState s,EnumSet<Direction> sides,boolean forced){
  l.event=sides;return new ForgeEventFactory(l.cancel);
 }
}
public class Check {
 public static void main(String[] args){
  int n=0;
  for(int x=-17;x<=17;x++)for(int z=-17;z<=17;z++)for(int mask=0;mask<16;mask++)for(int mode=0;mode<3;mode++){
   var l=new ServerLevel();l.debug=mode==1;l.cancel=mode==2;
   var p=new BlockPos(x,72,z);
   for(var d:Direction.values())if(d.y==0&&(mask&(1<<(d.x!=0?(d.x<0?0:1):(d.z<0?2:3))))!=0)
    l.missing.add(ServerLevel.key((x>>4)+d.x,(z>>4)+d.z));
   var expected=EnumSet.noneOf(Direction.class);
   for(var d:Direction.values())if(l.ready(p.relative(d)))expected.add(d);
   settle(l,p,new BlockState());n++;
   assert l.indirect==2;
   if(expected.size()==6){assert l.full==1&&l.fullShape==1;continue;}
   assert l.full==0&&l.fullShape==0&&l.shapes.equals(expected);
   assert l.debug?l.event==null:l.event.equals(expected);
   assert mode==0?l.updates.equals(expected):l.updates.isEmpty();
  }
  var l=new ServerLevel();l.missing.add(0L);
  settle(l,new BlockPos(0,72,0),new BlockState());
  assert l.indirect==0&&l.full==0;
  System.out.println("PASS "+n+" boundary, debug, cancellation cases and missing source");
 }
"""
with TemporaryDirectory() as folder:
    test = Path(folder)/'Check.java'
    test.write_text(fixture+body, encoding='utf8')
    subprocess.run(['javac','-encoding','UTF-8',str(test)],check=True)
    subprocess.run(['java','-ea','-cp',folder,'Check'],check=True)
