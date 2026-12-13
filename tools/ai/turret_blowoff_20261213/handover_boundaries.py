"""Executable boundaries for the *real* helper/native-binding/snapshot classes.

MC Entity, BlockEntity, block states, vectors, UUIDs and NBT remain real. The test
ServerLevel bypasses its constructor and overrides only used world operations.
Create/TAOV/CBC classes below mirror inspected native field/method signatures;
they do not claim that a mod jar or Mixin was loaded. ThrownTurretEntity is a
spawn sink here; its complete source is checked separately by the API compile.
"""
SOURCES={
'fixture/TestLevel.java':'''package fixture;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;import net.minecraft.world.level.block.Block;
public final class TestLevel extends ServerLevel {
 public Map<BlockPos,BlockEntity> blocks;public List<Entity> spawned;public boolean accept;public Runnable onSpawn;public long time;
 private TestLevel(){super(null,null,null,null,null,null,null,false,0,List.of(),false,null);}
 public static TestLevel create()throws Exception{var f=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");f.setAccessible(true);var u=(sun.misc.Unsafe)f.get(null);
  TestLevel l=(TestLevel)u.allocateInstance(TestLevel.class);l.blocks=new HashMap<>();l.spawned=new ArrayList<>();l.accept=true;return l;}
 @Override public boolean addFreshEntity(Entity entity){if(!accept)return false;spawned.add(entity);if(onSpawn!=null)onSpawn.run();return true;}
 @Override public long getGameTime(){return time;}
 @Override public void blockEntityChanged(BlockPos p){}
 @Override public void updateNeighbourForOutputSignal(BlockPos p,Block b){}
 public void put(BlockEntity b){blocks.put(b.getBlockPos(),b);b.setLevel(this);}
}''',
'com/simibubi/create/content/contraptions/Contraption.java':'''package com.simibubi.create.content.contraptions;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
public final class Contraption {public boolean disassembled;public final Map<BlockPos,StructureBlockInfo> blocks=new HashMap<>();public final Map<BlockPos,BlockEntity> presentBlockEntities=new HashMap<>();public Map<BlockPos,StructureBlockInfo> getBlocks(){return blocks;}}''',
'com/simibubi/create/content/contraptions/AbstractContraptionEntity.java':'''package com.simibubi.create.content.contraptions;
import net.minecraft.world.entity.*;import net.minecraft.world.level.Level;import net.minecraft.nbt.CompoundTag;import net.minecraft.world.phys.Vec3;
public class AbstractContraptionEntity extends Entity {
 public Contraption contraption=new Contraption();public Vec3 origin=Vec3.ZERO,x=new Vec3(1,0,0),y=new Vec3(0,1,0),z=new Vec3(0,0,1);public boolean stopThrows;public int stops;
 public AbstractContraptionEntity(Level level){super(EntityType.ARMOR_STAND,level);}
 public Contraption getContraption(){return contraption;}
 public Vec3 toGlobalVector(Vec3 p,float partial){return origin.add(x.scale(p.x)).add(y.scale(p.y)).add(z.scale(p.z));}
 public void frame(Vec3 origin,double yaw,double pitch){this.origin=origin;x=new Vec3(Math.cos(yaw)*Math.cos(pitch),Math.sin(pitch),-Math.sin(yaw)*Math.cos(pitch));z=new Vec3(Math.sin(yaw),0,Math.cos(yaw));y=z.cross(x);}
 @Override public void remove(RemovalReason reason){stops++;if(stopThrows)throw new IllegalStateException("fixture actor cleanup");super.remove(reason);}
 @Override protected void defineSynchedData(){}@Override protected void readAdditionalSaveData(CompoundTag t){}@Override protected void addAdditionalSaveData(CompoundTag t){}
}''',
'rbasamoyai/createbigcannons/cannon_control/contraption/PitchOrientedContraptionEntity.java':'''package rbasamoyai.createbigcannons.cannon_control.contraption;
public final class PitchOrientedContraptionEntity extends com.simibubi.create.content.contraptions.AbstractContraptionEntity {public PitchOrientedContraptionEntity(net.minecraft.world.level.Level l){super(l);}}''',
'com/verr1/taov/blocks/cannon_companion/CannonCompanionContraptionEntity.java':'''package com.verr1.taov.blocks.cannon_companion;
public final class CannonCompanionContraptionEntity extends com.simibubi.create.content.contraptions.AbstractContraptionEntity {public boolean frameReady=true;public CannonCompanionContraptionEntity(net.minecraft.world.level.Level l){super(l);}}''',
'rbasamoyai/createbigcannons/cannon_control/cannon_mount/CannonMountBlockEntity.java':'''package rbasamoyai.createbigcannons.cannon_control.cannon_mount;
import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.entity.*;import net.minecraft.world.level.block.Blocks;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
public class CannonMountBlockEntity extends BlockEntity {
 protected PitchOrientedContraptionEntity mountedContraption;private boolean running=true;public int sync;
 public CannonMountBlockEntity(BlockPos p,PitchOrientedContraptionEntity e){super(BlockEntityType.BARREL,p,Blocks.BARREL.defaultBlockState());mountedContraption=e;}
 public PitchOrientedContraptionEntity taov$getContraption(){return mountedContraption;}public boolean running(){return running;}
 public void replace(PitchOrientedContraptionEntity e){mountedContraption=e;}public void sendData(){sync++;}
}''',
'com/verr1/taov/blocks/cannon_companion/CannonCompanionBlockEntity.java':'''package com.verr1.taov.blocks.cannon_companion;
import net.minecraft.core.*;import net.minecraft.world.level.block.entity.*;import net.minecraft.world.level.block.Blocks;
public final class CannonCompanionBlockEntity extends BlockEntity {
 protected CannonCompanionContraptionEntity cannonCompanion;public Direction left=Direction.WEST;public int sync;
 public CannonCompanionBlockEntity(BlockPos p,CannonCompanionContraptionEntity e){super(BlockEntityType.BARREL,p,Blocks.BARREL.defaultBlockState());cannonCompanion=e;}
 public Direction leftDirection(){return left;}public boolean isAssembled(){return cannonCompanion!=null;}public void sendData(){sync++;}
}''',
'com/yourname/radaraddon/vs2/VsPhysics.java':'''package com.yourname.radaraddon.vs2;
import net.minecraft.world.level.Level;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;
public final class VsPhysics {
 public static final Object SHIP=new Object();public static boolean loaded=true,live=true;public static double yaw=.6;
 public static boolean isLiveLevel(Level l){return live;}public static Object loadedShipById(Level l,long id){return loaded&&id==7?SHIP:null;}
 public static Object shipAt(Level l,BlockPos p){return p.getX()>90000?SHIP:null;}public static long shipId(Object s){return s==SHIP?7:0;}
 public static Level shipLevel(Level l,Object s){return l;}
 public static Vec3 pointToWorld(Object s,Vec3 p,boolean client){double x=p.x-100000,y=p.y-100,z=p.z-100000;
  return new Vec3(20+x*Math.cos(yaw)+z*Math.sin(yaw),64+y,30-x*Math.sin(yaw)+z*Math.cos(yaw));}
 public static Vec3 pointVelocity(Object s,Vec3 p){return new Vec3(2,0,1);}
}''',
'com/yourname/radaraddon/world/ExistingBlockEntities.java':'''package com.yourname.radaraddon.world;
public final class ExistingBlockEntities {public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return ((fixture.TestLevel)l).blocks.get(p);}}''',
'com/yourname/radaraddon/contraption/weapon/TaovCompanionPose.java':'''package com.yourname.radaraddon.contraption.weapon;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;import com.verr1.taov.blocks.cannon_companion.CannonCompanionContraptionEntity;
public final class TaovCompanionPose {public static boolean companion(AbstractContraptionEntity e){return e instanceof CannonCompanionContraptionEntity;}
 public static boolean prepare(AbstractContraptionEntity e)throws ReflectiveOperationException{return ((CannonCompanionContraptionEntity)e).frameReady;}}''',
'com/yourname/radaraddon/contraption/weapon/ContraptionWeapons.java':'''package com.yourname.radaraddon.contraption.weapon;
public final class ContraptionWeapons {public static final java.util.Set<java.util.UUID> forgotten=new java.util.HashSet<>();public static void forget(com.simibubi.create.content.contraptions.AbstractContraptionEntity e){forgotten.add(e.getUUID());}}''',
'com/yourname/radaraddon/ai/ground/debris/ThrownTurretContent.java':'''package com.yourname.radaraddon.ai.ground.debris;
import net.minecraft.world.entity.EntityType;public final class ThrownTurretContent {@SuppressWarnings("unchecked")public static EntityType<ThrownTurretEntity> TURRET=(EntityType<ThrownTurretEntity>)(Object)EntityType.BLOCK_DISPLAY;}''',
'com/yourname/radaraddon/ai/ground/debris/ThrownTurretEntity.java':'''package com.yourname.radaraddon.ai.ground.debris;
import net.minecraft.world.entity.*;import net.minecraft.world.level.Level;import net.minecraft.nbt.CompoundTag;import net.minecraft.world.phys.Vec3;import java.util.UUID;
public final class ThrownTurretEntity extends Entity {
 public TurretDebrisSnapshot snapshot;public Vec3 launch,angular;public long ship;public UUID source;
 public ThrownTurretEntity(EntityType<? extends ThrownTurretEntity> t,Level l){super(t,l);}
 void initialize(TurretDebrisSnapshot s,Vec3 center,Vec3 v,Vec3 angular,long ship,UUID source){snapshot=s;setPos(center);launch=v;this.angular=angular;this.ship=ship;this.source=source;}
 @Override protected void defineSynchedData(){}@Override protected void readAdditionalSaveData(CompoundTag t){}@Override protected void addAdditionalSaveData(CompoundTag t){}
}'''
}
