"""Runtime boundaries for executing production WeaponSight with native MC VoxelShape and DDA."""
def extend(data):
 data=dict(data);data.pop('com/yourname/radaraddon/contraption/weapon/WeaponSight',None)
 data['net/minecraft/world/level/block/Block']=data['net/minecraft/world/level/block/Block'].replace('public final String name;',
  'public net.minecraft.world.phys.shapes.VoxelShape shape=net.minecraft.world.phys.shapes.Shapes.block();public final String name;')
 data['net/minecraft/world/level/block/state/BlockState']=data['net/minecraft/world/level/block/state/BlockState'].replace('public net.minecraft.world.level.block.Block getBlock()',
  'public net.minecraft.world.phys.shapes.VoxelShape getShape(net.minecraft.world.level.BlockGetter world,net.minecraft.core.BlockPos pos){return block.shape;}public net.minecraft.world.level.block.Block getBlock()')
 data['com/simibubi/create/content/contraptions/Contraption']=data['com/simibubi/create/content/contraptions/Contraption'].replace('public MountedStorageManager testStorage()',
  'public net.minecraft.world.level.BlockGetter getContraptionWorld(){return new com.yourname.radaraddon.contraption.weapon.SimSnapshotWorld(this);}public MountedStorageManager testStorage()')
 data['com/yourname/radaraddon/vs2/VS2ReflectionHelper']=data['com/yourname/radaraddon/vs2/VS2ReflectionHelper'].replace('public class VS2ReflectionHelper {',
 '''public class VS2ReflectionHelper {private static Object candidate;
 public static int prepareRayShips(net.minecraft.world.level.Level level,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){candidate=level.ship;return candidate==null?0:1;}
 public static Object rayShip(int i){return candidate;}
 public static net.minecraft.world.phys.AABB getShipAABB(Object ship){return new net.minecraft.world.phys.AABB(-1e7,-1e7,-1e7,1e7,1e7,1e7);}
 public static net.minecraft.world.phys.AABB rayBox(int i){return getShipAABB(candidate);}
 ''')
 data.update({
 'net/minecraft/server/level/ServerLevel':'''public class ServerLevel extends net.minecraft.world.level.Level {
 private final com.yourname.radaraddon.contraption.weapon.SimChunkSource chunks=new com.yourname.radaraddon.contraption.weapon.SimChunkSource(this);
 public com.yourname.radaraddon.contraption.weapon.SimChunkSource getChunkSource(){return chunks;}}''',
 'com/yourname/radaraddon/contraption/weapon/SimChunkSource':'''public class SimChunkSource {
 private final net.minecraft.world.level.Level world;public int reads;
 public SimChunkSource(net.minecraft.world.level.Level level){world=level;}
 public Object getChunkNow(int x,int z){reads++;return world.loaded?this:null;}}''',
 'com/yourname/radaraddon/contraption/weapon/SimSnapshotWorld':'''public class SimSnapshotWorld implements net.minecraft.world.level.BlockGetter {
 private final com.simibubi.create.content.contraptions.Contraption c;
 public SimSnapshotWorld(com.simibubi.create.content.contraptions.Contraption value){c=value;}
 public int getHeight(){return 256;}public int getMinBuildHeight(){return 0;}
 public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(net.minecraft.core.BlockPos p){return c.presentBlockEntities.get(p);}
 public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){var i=c.blocks.get(p);return i==null?net.minecraft.world.level.block.Blocks.AIR.defaultBlockState():i.state();}
 public net.minecraft.world.level.material.FluidState getFluidState(net.minecraft.core.BlockPos p){return null;}}''',
 'com/yourname/radaraddon/vs2/WorldShipRayTarget':'''public record WorldShipRayTarget(Object ship,long id,net.minecraft.world.phys.AABB bounds) {}''',
 'com/yourname/radaraddon/vs2/WorldShipRayHit':'''public record WorldShipRayHit(boolean miss) {}''',
 'com/yourname/radaraddon/vs2/WorldShipRayCheck':'''public record WorldShipRayCheck(WorldShipRayHit hit,boolean complete,net.minecraft.world.phys.Vec3 knownEnd) {}''',
 'com/yourname/radaraddon/vs2/WorldShipRayClip':'''public final class WorldShipRayClip {
 public static boolean complete=true,blocked;public static long skip;public static java.util.List<WorldShipRayTarget> targets;
 public static WorldShipRayCheck clipMunition(net.minecraft.world.level.Level l,net.minecraft.world.phys.Vec3 from,net.minecraft.world.phys.Vec3 to,long skipShipId,java.util.List<WorldShipRayTarget> ships){
 skip=skipShipId;targets=ships;return new WorldShipRayCheck(new WorldShipRayHit(!blocked),complete,to);}}''',
 })
 return data

