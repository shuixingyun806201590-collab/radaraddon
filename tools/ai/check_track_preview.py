"""Exercise production track row discovery with a schematic that has no game clock."""
import subprocess,tempfile
from pathlib import Path
root=Path(__file__).resolve().parents[2]
p=root/'src/main/java/com/yourname/radaraddon/vehicle/wheel/TrackBlockEntity.java'
s=p.read_text(encoding='utf8')
body=s[s.index('private TrackBlockEntity leader()'):s.index('@Override',s.index('private void refreshRow()'))]
body=body.replace('com.yourname.radaraddon.vs2.VS2ReflectionHelper','VS2ReflectionHelper')
src="""class BlockEntity {}
enum Direction {
 NORTH(-1),SOUTH(1);
 final int dz;
 Direction(int dz){this.dz=dz;}
 Direction getOpposite(){return this==NORTH?SOUTH:NORTH;}
 int getStepX(){return 0;}int getStepZ(){return dz;}
}
record BlockPos(int z){
 int getX(){return 0;}int getZ(){return z;}
 BlockPos relative(Direction f){return new BlockPos(z+f.dz);}
 BlockPos subtract(BlockPos b){return new BlockPos(z-b.z);}
}
class TrackBlock {static final int FRONT=0,BACK=1;static final String FACING="f";}
record BlockState(int z){
 Object getBlock(){return new TrackBlock();}
 boolean hasProperty(String k){return true;}
 Direction getValue(String k){return Direction.NORTH;}
 boolean getValue(int k){return k==0?z>-3:z<0;}
}
class VS2ReflectionHelper {static boolean isLiveMinecraftLevel(World w){return w!=null&&w.live;}}
class World{
 boolean live;long tick;
 long getGameTime(){if(!live)throw new AssertionError("clock");return tick;}
 BlockState getBlockState(BlockPos p){return new BlockState(p.z());}
 BlockEntity getBlockEntity(BlockPos p){if(!live)throw new AssertionError("lookup");return null;}
}
class TrackBlockEntity extends BlockEntity {
 World level=new World(); BlockPos worldPosition=new BlockPos(-1),frontPos,leaderPos;
 int rowCells;long leaderCheck=Long.MIN_VALUE;
 BlockState getBlockState(){return level.getBlockState(worldPosition);}
""" +body+ """
 public static void main(String[] args){
  TrackBlockEntity b=new TrackBlockEntity();
  if(b.leader()!=b)throw new AssertionError();
  b.refreshRow();
  if(b.rowCells!=4||b.leaderPos.z()!=0||b.frontPos.z()!=-3)throw new AssertionError();
  b.level.live=true;b.level.tick=20;b.refreshRow();
  if(b.leaderCheck!=20)throw new AssertionError();
  b.level.tick=21;b.refreshRow();if(b.leaderCheck!=20)throw new AssertionError();
  b.level.tick=40;b.refreshRow();if(b.leaderCheck!=40)throw new AssertionError();
  b.level=null;b.refreshRow();if(b.rowCells!=1)throw new AssertionError();
  System.out.println("PASS preview clock, layout, live cache expiry and detached state");
 }
}
"""
with tempfile.TemporaryDirectory() as t:
 f=Path(t)/'TrackBlockEntity.java'
 f.write_text(src,encoding='utf8')
 subprocess.run(['javac','-encoding','UTF-8','-d',t,str(f)],check=True)
 subprocess.run(['java','-cp',t,'TrackBlockEntity'],check=True)
