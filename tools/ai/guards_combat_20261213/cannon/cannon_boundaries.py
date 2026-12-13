"""Only external native mount/ownership/world observations. Fire control, timing and persistent rules stay production."""
BOUNDARIES = {
 'net.minecraft.server.level.ServerLevel': '''public long time;public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> blocks=new java.util.LinkedHashMap<>();public long getGameTime(){return time;}''',
 'net.minecraft.world.level.block.state.BlockState': '''private final Object block;public BlockState(Object value){block=value;}public Object getBlock(){return block;}''',
 'net.minecraft.world.level.block.entity.BlockEntity': '''private final net.minecraft.core.BlockPos pos;private final net.minecraft.world.level.block.state.BlockState state;public boolean removed;public int changes;public net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();
 public BlockEntity(net.minecraft.core.BlockPos p,String id){pos=p;state=new net.minecraft.world.level.block.state.BlockState(new net.minecraft.resources.ResourceLocation(id));}
 public net.minecraft.core.BlockPos getBlockPos(){return pos;}public net.minecraft.world.level.block.state.BlockState getBlockState(){return state;}
 public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}public void setChanged(){changes++;}public boolean isRemoved(){return removed;}''',
 'net.minecraftforge.registries.ForgeRegistries': '''public static final BlockRegistry BLOCKS=new BlockRegistry();public static class BlockRegistry {public net.minecraft.resources.ResourceLocation getKey(Object block){return block instanceof net.minecraft.resources.ResourceLocation r?r:null;}}''',
 'com.verr1.taov.mixinduck.ICannonAccess': 'public boolean taov$isAssembled();',
 'com.yourname.radaraddon.ai.ground.body.GroundTaovTurret': 'public static int calls;public static String error;public static String bringUp(net.minecraft.server.level.ServerLevel l,Object ship,net.minecraft.core.BlockPos p,long id){calls++;return error;}',
 'com.yourname.radaraddon.crew.CrewGun': 'public static boolean owns;public static boolean crewOwnsMount(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return owns;}',
 'com.yourname.radaraddon.crew.CrewShipScan': 'public static void forEach(net.minecraft.server.level.ServerLevel l,Object ship,java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> c){l.blocks.values().forEach(c);}',
 'com.yourname.radaraddon.vs2.VsPhysics': '''public static Object ship=42L;public static Object loadedShipById(net.minecraft.server.level.ServerLevel l,long id){return ship!=null&&id==42?ship:null;}
 public static Object shipLevel(net.minecraft.server.level.ServerLevel l,Object ship){return l;}public static Object shipAt(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return ship;}
 public static long shipId(Object value){return value==null?0:42;}public static net.minecraft.world.phys.Vec3 pointVelocity(Object ship,net.minecraft.world.phys.Vec3 point){return net.minecraft.world.phys.Vec3.ZERO;}''',
 'com.yourname.radaraddon.world.ExistingBlockEntities': 'public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.blocks.get(p);}',
}

MOUNT='''public class GroundTurretMount implements GroundTurretPort {
 public static GroundTurretMount last;public static boolean nativeSuccess=true;private final net.minecraft.server.level.ServerLevel level;
 public double yaw=90,pitch;public int bore=BORE_READY,commands,inserts,fires,idles;public boolean active=true;
 public GroundTurretMount(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.core.BlockPos pos,double speed){level=l;last=this;}
 public boolean alive(){return active;}public long gameTime(){return level.getGameTime();}
 public double[] shipRotation(){return new double[]{0,0,0,1};}public double[] shipOmega(){return new double[]{0,0,0};}
 public double[] shipWorld(){return new double[]{0,1,0};}public double[] pointVelocity(double[] point){return new double[]{0,0,0};}
 public double[] trunnionWorld(){return new double[]{0,1,0};}public double gunYawLocal(){return yaw;}public double gunPitchLocal(){return pitch;}
 public void command(double y,double p,double slew,boolean urgent){commands++;yaw=y;pitch=p;}
 public int bore(){return bore;}public boolean insert(boolean cartridge){inserts++;if(cartridge&&bore==BORE_SHOT){bore=BORE_READY;return true;}if(!cartridge&&bore==BORE_EMPTY){bore=BORE_SHOT;return true;}return false;}
 public boolean fire(){if(!nativeSuccess||bore!=BORE_READY)return false;fires++;bore=BORE_EMPTY;return true;}
 public double[] pitchRange(){return new double[]{-5,25};}public void idle(){idles++;}
}'''

def write(root):
 out=[]
 for full,body in BOUNDARIES.items():
  package,name=full.rsplit('.',1);p=root/(full.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
  kind='interface' if name=='ICannonAccess' else 'class'
  p.write_text('package '+package+';public '+kind+' '+name+'{'+body+'}\n');out.append(p)
 p=root/'com/yourname/radaraddon/ai/ground/gun/GroundTurretMount.java';p.parent.mkdir(parents=True,exist_ok=True)
 p.write_text('package com.yourname.radaraddon.ai.ground.gun;'+MOUNT+'\n');out.append(p)
 return out
