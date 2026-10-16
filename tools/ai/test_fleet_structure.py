"""Execute production FleetStructure against a bounded fake world. Not a Forge event/CBC test."""
from pathlib import Path
import tempfile,subprocess,shutil
ROOT=Path(__file__).resolve().parents[2]
FILES={
'net/minecraft/world/level/BlockGetter.java':'package net.minecraft.world.level;import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.state.BlockState;public interface BlockGetter {Object getBlockEntity(BlockPos p);BlockState getBlockState(BlockPos p);}',
'net/minecraft/world/phys/shapes/VoxelShape.java':'package net.minecraft.world.phys.shapes;public record VoxelShape(double x,double y,double z,double X,double Y,double Z){public double volume(){return (X-x)*(Y-y)*(Z-z);}}',
'net/minecraft/world/phys/shapes/Shapes.java':'package net.minecraft.world.phys.shapes;public class Shapes {public static VoxelShape box(double x,double y,double z,double X,double Y,double Z){return new VoxelShape(x,y,z,X,Y,Z);}public static VoxelShape block(){return box(0,0,0,1,1,1);}public static VoxelShape empty(){return box(0,0,0,0,0,0);}}',
'net/minecraft/core/Direction.java': 'package net.minecraft.core;public enum Direction{NORTH,SOUTH,EAST,WEST}',
'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;public record BlockPos(int x,int y,int z){public static final BlockPos ZERO=new BlockPos(0,0,0);public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}public BlockPos subtract(BlockPos p){return new BlockPos(x-p.x,y-p.y,z-p.z);}public BlockPos offset(BlockPos p){return new BlockPos(x+p.x,y+p.y,z+p.z);}public BlockPos multiply(int n){return new BlockPos(x*n,y*n,z*n);}}''',
'net/minecraft/world/entity/player/Player.java':'package net.minecraft.world.entity.player;public class Player{}',
'net/minecraft/world/level/block/Block.java':'''package net.minecraft.world.level.block;import net.minecraft.world.level.block.state.BlockState;public class Block{public BlockState defaultBlockState(){return new BlockState(this,false);}}''',
'net/minecraft/world/level/block/state/BlockState.java':'''package net.minecraft.world.level.block.state;import net.minecraft.world.level.block.Block;import net.minecraft.core.Direction;public class BlockState{final Block b;final boolean replace;public Direction face=Direction.NORTH;public BlockState(Block b,boolean replace){this.b=b;this.replace=replace;}public Block getBlock(){return b;}public boolean canBeReplaced(){return replace;}public Direction getValue(Object key){return face;}public BlockState setValue(Object key,Direction v){face=v;return this;}}''',
'com/yourname/radaraddon/fleet/FleetLauncherKind.java':'package com.yourname.radaraddon.fleet;public enum FleetLauncherKind{VLS,ONIKS_TUBE,ONIKS_TWIN,SPIKE_BOX,SPIKE_TWIN,TERMIT_RACK,TERMIT_BOX,HARPOON_RACK,ESSM_CELL,ESSM_VLS,SM6_CELL,SM6_VLS,SM6_TUBE,MK62_RACK,KH38MT_RACK,LD10_RACK,KH58_RACK,KH31P_RACK,AIM54_RACK,AIM260_RACK,R37M_RACK;public final int cells=name().endsWith("_VLS")?8:1; public boolean mk41(){return this==ESSM_CELL||this==ESSM_VLS||this==SM6_CELL||this==SM6_VLS;}}',
'com/yourname/radaraddon/fleet/FleetLauncherBlock.java':'package com.yourname.radaraddon.fleet;public class FleetLauncherBlock extends net.minecraft.world.level.block.Block{public final FleetLauncherKind kind;public FleetLauncherBlock(){this(FleetLauncherKind.VLS);}public FleetLauncherBlock(FleetLauncherKind k){kind=k;}public static final Object FACING=new Object();}',
'com/yourname/radaraddon/fleet/FleetPartBlock.java':'package com.yourname.radaraddon.fleet;public class FleetPartBlock extends net.minecraft.world.level.block.Block{public static final Object FACING=new Object();}',
'com/yourname/radaraddon/fleet/FleetPartBlockEntity.java':'''package com.yourname.radaraddon.fleet;import net.minecraft.core.BlockPos;public class FleetPartBlockEntity{final BlockPos pos;BlockPos delta=BlockPos.ZERO;public FleetPartBlockEntity(BlockPos p){pos=p;}public BlockPos root(){return pos.offset(delta);}public void attach(BlockPos d){delta=d;}}''',
'com/yourname/radaraddon/fleet/FleetLauncherBlockEntity.java':'package com.yourname.radaraddon.fleet;public class FleetLauncherBlockEntity{public boolean structured;public void setChanged(){}}',
'com/yourname/radaraddon/fleet/FleetRegistry.java':'package com.yourname.radaraddon.fleet;public class FleetRegistry{public static final java.util.function.Supplier<FleetPartBlock> PART=()->FleetRegistry.PART_BLOCK;public static final FleetPartBlock PART_BLOCK=new FleetPartBlock();}',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java':'package com.yourname.radaraddon.vs2;public class VS2ReflectionHelper{public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level l){return l.live;}}',
'net/minecraft/world/level/Level.java':'''package net.minecraft.world.level;
import net.minecraft.core.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.entity.player.Player;import com.yourname.radaraddon.fleet.*;import java.util.*;
public class Level implements BlockGetter {
 public final Map<BlockPos,BlockState> states=new HashMap<>();public final Map<BlockPos,Object> entities=new HashMap<>();
 public final Set<BlockPos> unloaded=new HashSet<>(),protectedCells=new HashSet<>(),signals=new HashSet<>();
 public boolean hasNeighborSignal(BlockPos p){if(!hasChunkAt(p))throw new AssertionError("signal unloaded");return signals.contains(p);}
 public final BlockState air=new BlockState(new Block(),true);public boolean live=true;public int writes,failAt=-1,drops,scheduled;
 public boolean hasChunkAt(BlockPos p){return !unloaded.contains(p);}public boolean isOutsideBuildHeight(BlockPos p){return p.y()<0||p.y()>255;}
 public boolean mayInteract(Player player,BlockPos p){return !protectedCells.contains(p);}
 public Object getBlockEntity(BlockPos p){if(!hasChunkAt(p))throw new AssertionError("read unloaded");return entities.get(p);}
 public BlockState getBlockState(BlockPos p){if(!hasChunkAt(p))throw new AssertionError("read unloaded");return states.getOrDefault(p,air);}
 public boolean setBlock(BlockPos p,BlockState s,int flags){writes++;if(writes==failAt)return false;states.put(p,s);entities.remove(p);if(s.getBlock() instanceof FleetPartBlock)entities.put(p,new FleetPartBlockEntity(p));return true;}
 public void removeBlock(BlockPos p,boolean move){states.remove(p);entities.remove(p);}
 public void destroyBlock(BlockPos p,boolean drop){var old=getBlockState(p);removeBlock(p,false);if(drop)drops++;if(old.getBlock() instanceof FleetLauncherBlock)FleetStructure.clear(this,p,old);}
 public void scheduleTick(BlockPos p,Block b,int delay){scheduled++;}
}''',
'FleetStructureProbe.java':'''import net.minecraft.core.*;import net.minecraft.world.level.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.entity.player.Player;import com.yourname.radaraddon.fleet.*;
public class FleetStructureProbe{
 static int checks;static void c(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 public static void main(String[] args){
  BlockPos root=new BlockPos(20,50,20),other=new BlockPos(50,50,50);Player player=new Player();var state=new FleetLauncherBlock().defaultBlockState();
  for(Direction facing:Direction.values()){
   state.setValue(FleetLauncherBlock.FACING,facing);Level l=new Level();l.states.put(root,state);var be=new FleetLauncherBlockEntity();l.entities.put(root,be);
   var cells=FleetStructure.cells(state);BlockPos blocked=root.offset(cells.get(0));
   var wall=new BlockState(new Block(),false);l.states.put(blocked,wall);c(!FleetStructure.fill(l,root,state,player));c(l.writes==0);c(l.getBlockState(blocked)==wall);l.states.remove(blocked);
   l.unloaded.add(blocked);c(!FleetStructure.fill(l,root,state,player));c(l.writes==0);l.unloaded.clear();
   l.protectedCells.add(blocked);c(!FleetStructure.fill(l,root,state,player));c(l.writes==0);l.protectedCells.clear();
   var water=new BlockState(new Block(),true);l.states.put(blocked,water);l.failAt=12;c(!FleetStructure.fill(l,root,state,player));c(l.getBlockState(blocked)==water);c(l.entities.size()==1);c(!be.structured);
   l.failAt=-1;c(FleetStructure.fill(l,root,state,player));c(be.structured);c(l.entities.size()==80);int writes=l.writes;c(FleetStructure.fill(l,root,state,player));c(l.writes==writes);
   l.states.put(other,state);l.entities.put(other,new FleetLauncherBlockEntity());c(FleetStructure.fill(l,other,state,player));c(l.entities.size()==160);
   l.unloaded.add(blocked);FleetStructure.check(l,root,state);c(l.scheduled==1);c(l.drops==0);l.unloaded.clear();
   l.removeBlock(blocked,false);FleetStructure.check(l,root,state);c(l.drops==1);c(l.entities.size()==80);c(FleetStructure.owns(l,other.offset(cells.get(0)),other));
   l.destroyBlock(other,true);c(l.entities.isEmpty());c(l.drops==2);
  }
  for(FleetLauncherKind kind:FleetLauncherKind.values())for(Direction facing:Direction.values()){
   var st=new FleetLauncherBlock(kind).defaultBlockState().setValue(FleetLauncherBlock.FACING,facing);
   Level l=new Level();l.states.put(root,st);l.entities.put(root,new FleetLauncherBlockEntity());c(FleetStructure.fill(l,root,st,player));
   c(!FleetRedstone.powered(l,root,st));
   for(BlockPos offset:FleetStructure.cells(st)){
    BlockPos part=root.offset(offset);l.signals.add(part);c(FleetRedstone.powered(l,root,st));
    l.unloaded.add(part);c(!FleetRedstone.powered(l,root,st));l.unloaded.clear();l.signals.clear();
   }
   l.signals.add(other);c(!FleetRedstone.powered(l,root,st));
   if(kind==FleetLauncherKind.SPIKE_BOX||kind==FleetLauncherKind.SPIKE_TWIN){
    double volume=0;boolean twin=kind==FleetLauncherKind.SPIKE_TWIN;
    for(BlockPos offset:FleetStructure.cells(st)){
     BlockPos part=root.offset(offset);var shape=FleetCollision.shape(l.getBlockState(part),l,part);
     c(shape.Y()<.7);c(shape.x()>=0&&shape.X()<=1&&shape.z()>=0&&shape.Z()<=1);volume+=shape.volume();
    }
    c(Math.abs(volume-(twin?.8*.663:.36*.359)*1.9)<1e-9);
   }
  }
  System.out.println("PASS production FleetStructure + FleetRedstone + FleetCollision: "+checks+" assertions (obstruction, unknown, protection, failure rollback, idempotence, ownership, cleanup)");
 }
}''',
}
with tempfile.TemporaryDirectory(prefix='fleet-structure-') as td:
    t=Path(td)
    for name,code in FILES.items():
        p=t/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(code)
    source=ROOT/'src/main/java/com/yourname/radaraddon/fleet'
    subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',td,*[str(t/n) for n in FILES],str(source/'FleetFootprint.java'),str(source/'FleetStructure.java'),str(source/'FleetRedstone.java'),str(source/'FleetCollision.java')],check=True)
    subprocess.run([shutil.which('java'),'-cp',td,'FleetStructureProbe'],check=True)
