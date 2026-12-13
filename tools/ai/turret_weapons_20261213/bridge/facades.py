"""Deterministic engine boundaries for executing the complete production bridge.
MC Vec3/BlockPos/Direction/CompoundTag and JOML remain actual binary classes.
Create lifecycle fields and world/BE/network ownership are observable test boundaries,
not substituted evidence that the real mod binaries or Mixins ran.
"""
FACADES={
'com/yourname/radaraddon/bread/block/SingleUsePanel': 'public class SingleUsePanel extends net.minecraft.world.level.block.Block {public SingleUsePanel(){super("era");}}',
'net/minecraft/world/level/Level': '''
public class Level {
 public boolean isClientSide,fake,loaded=true,shipLoaded=true;public long time;public int worldReads,worldWrites;
 public Object ship;public final java.util.Map<Integer,net.minecraft.world.entity.Entity> entities=new java.util.HashMap<>();
 public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> bes=new java.util.HashMap<>();
 public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState> states=new java.util.HashMap<>();
 public boolean isClientSide(){return isClientSide;}public long getGameTime(){return time;}
 public boolean hasChunkAt(net.minecraft.core.BlockPos p){return loaded;}
 public net.minecraft.world.entity.Entity getEntity(int id){return entities.get(id);}
 public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(net.minecraft.core.BlockPos p){worldReads++;return bes.get(p);}
 public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){worldReads++;return states.getOrDefault(p,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}
 public boolean setBlock(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,int flags){worldWrites++;states.put(p,s);return true;}
}''',
'net/minecraft/server/level/ServerPlayer': '''
public class ServerPlayer extends net.minecraft.world.entity.player.Player {
 public int swings;public ServerPlayer(net.minecraft.world.level.Level l){super(l);}
 public void swing(net.minecraft.world.InteractionHand hand,boolean broadcast){swings++;}
}''',
'net/minecraft/world/entity/Entity': '''
public class Entity {
 public net.minecraft.world.level.Level world;public int id;public java.util.UUID uuid=java.util.UUID.randomUUID();
 public boolean removed;public net.minecraft.world.phys.Vec3 position=net.minecraft.world.phys.Vec3.ZERO;
 public net.minecraft.world.level.Level level(){return world;}public int getId(){return id;}public java.util.UUID getUUID(){return uuid;}
 public boolean isRemoved(){return removed;}public boolean isAlive(){return !removed;}public net.minecraft.world.phys.Vec3 position(){return position;}
}''',
'net/minecraft/world/entity/player/Player': '''
public class Player extends net.minecraft.world.entity.Entity {
 public double reach=4.5;public boolean spectator;public net.minecraft.world.phys.Vec3 eye=net.minecraft.world.phys.Vec3.ZERO;
 public Player(net.minecraft.world.level.Level l){world=l;}public boolean isSpectator(){return spectator;}
 public net.minecraft.world.phys.Vec3 getEyePosition(){return eye;}public double getAttributeValue(Object type){return reach;}
}''',
'net/minecraft/world/level/block/Block': '''
public class Block {
 public final String name;public final net.minecraft.world.level.block.entity.BlockEntityType<?> type=new net.minecraft.world.level.block.entity.BlockEntityType<>(this);
 public Block(String n){name=n;}public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(this,0,false);}
}''',
'net/minecraft/world/level/block/Blocks': 'public final class Blocks {public static final Block AIR=new Block("air");}',
'net/minecraft/world/level/block/state/BlockState': '''
public record BlockState(net.minecraft.world.level.block.Block block,int variant,boolean front) {
 public net.minecraft.world.level.block.Block getBlock(){return block;}
 public BlockState withVariant(int n){return new BlockState(block,n,front);}
 public BlockState asFront(){return new BlockState(block,variant,true);}
}''',
'net/minecraft/world/level/block/EntityBlock': '''
public interface EntityBlock {net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s);}
''',
'net/minecraft/world/level/block/entity/BlockEntityType': '''
public class BlockEntityType<T extends BlockEntity> {
 private final net.minecraft.world.level.block.Block block;public boolean valid=true;
 public BlockEntityType(net.minecraft.world.level.block.Block b){block=b;}
 public boolean isValid(net.minecraft.world.level.block.state.BlockState s){return valid&&s.getBlock()==block;}
}''',
'net/minecraft/world/level/block/entity/BlockEntity': '''
public class BlockEntity {
 public static int restores;public final net.minecraft.core.BlockPos pos;public net.minecraft.world.level.block.state.BlockState state;
 public net.minecraft.world.level.Level level;public int value,ticks,loads;public Object itemsCap;
 public BlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){pos=p;state=s;}
 public BlockEntityType<?> getType(){return state.getBlock().type;}
 public net.minecraft.core.BlockPos getBlockPos(){return pos;}public net.minecraft.world.level.block.state.BlockState getBlockState(){return state;}
 public void setBlockState(net.minecraft.world.level.block.state.BlockState s){state=s;}
 public void setLevel(net.minecraft.world.level.Level l){level=l;}public net.minecraft.world.level.Level getLevel(){return level;}
 public static BlockEntity loadStatic(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,net.minecraft.nbt.CompoundTag t){
  if(!(s.getBlock() instanceof net.minecraft.world.level.block.EntityBlock factory))return null;
  BlockEntity be=factory.newBlockEntity(p,s);if(be!=null){restores++;be.load(t);}return be;
 }
 public net.minecraft.nbt.CompoundTag saveWithFullMetadata(){var t=new net.minecraft.nbt.CompoundTag();t.putString("id",state.getBlock().name);
 t.putInt("x",pos.getX());t.putInt("y",pos.getY());t.putInt("z",pos.getZ());t.putInt("value",value);return t;}
 public net.minecraft.nbt.CompoundTag getUpdateTag(){return saveWithFullMetadata();}
 public void load(net.minecraft.nbt.CompoundTag t){loads++;value=t.getInt("value");}
 public void handleUpdateTag(net.minecraft.nbt.CompoundTag t){load(t);}
 @SuppressWarnings("unchecked")public <T>net.minecraftforge.common.util.LazyOptional<T> getCapability(net.minecraftforge.common.capabilities.Capability<T> cap){
 return (net.minecraftforge.common.util.LazyOptional<T>)net.minecraftforge.common.util.LazyOptional.of(()->itemsCap);}
}''',
'net/minecraft/world/Container': '''public interface Container {
 int getContainerSize();net.minecraft.world.item.ItemStack getItem(int n);void setItem(int n,net.minecraft.world.item.ItemStack s);
}''',
'net/minecraft/world/item/ItemStack': '''
public class ItemStack {
 public static final ItemStack EMPTY=new ItemStack(0);public int count;public ItemStack(int n){count=n;}
 public ItemStack copy(){return new ItemStack(count);}public int getCount(){return count;}
 public static boolean matches(ItemStack a,ItemStack b){return a.count==b.count;}
}''',
'net/minecraftforge/common/capabilities/Capability': 'public class Capability<T> {}',
'net/minecraftforge/common/capabilities/ForgeCapabilities': '''
public class ForgeCapabilities {public static final Capability<net.minecraftforge.items.IItemHandler> ITEM_HANDLER=new Capability<>();}
''',
'net/minecraftforge/common/util/LazyOptional': '''
public class LazyOptional<T> {private final T value;private LazyOptional(T v){value=v;}
 public static <T>LazyOptional<T> of(java.util.function.Supplier<T> source){return new LazyOptional<>(source.get());}
 public T orElse(T other){return value==null?other:value;}}
''',
'net/minecraftforge/items/IItemHandler': '''
public interface IItemHandler {int getSlots();net.minecraft.world.item.ItemStack getStackInSlot(int n);}
''',
'net/minecraftforge/items/IItemHandlerModifiable': '''
public interface IItemHandlerModifiable extends IItemHandler {void setStackInSlot(int n,net.minecraft.world.item.ItemStack s);}
''',
'net/minecraftforge/common/ForgeMod': 'public class ForgeMod {public static final java.util.function.Supplier<Object> BLOCK_REACH=Object::new;}',
'com/simibubi/create/content/contraptions/Contraption': '''
public class Contraption {
 public net.minecraft.core.BlockPos anchor=net.minecraft.core.BlockPos.ZERO;public boolean disassembled,deferInvalidate;
 public net.minecraft.world.phys.AABB bounds=new net.minecraft.world.phys.AABB(-5,-5,-5,5,5,5);
 public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo> blocks=new java.util.HashMap<>();
 public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> presentBlockEntities=new java.util.HashMap<>();
 public final java.util.List<net.minecraft.world.level.block.entity.BlockEntity> specialRenderedBlockEntities=new java.util.ArrayList<>();
 protected MountedStorageManager storage=new MountedStorageManager();
 public MountedStorageManager testStorage(){return storage;}public java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo> getBlocks(){return blocks;}
}''',
'com/simibubi/create/content/contraptions/MountedStorage': '''
public class MountedStorage {
 public boolean valid=true;private final net.minecraftforge.items.IItemHandlerModifiable handler;
 public MountedStorage(net.minecraftforge.items.IItemHandlerModifiable h){handler=h;}
 public boolean isValid(){return valid;}public net.minecraftforge.items.IItemHandlerModifiable getItemHandler(){return handler;}
}''',
'com/simibubi/create/content/contraptions/MountedStorageManager': '''
public class MountedStorageManager {
 protected final java.util.Map<net.minecraft.core.BlockPos,MountedStorage> storage=new java.util.HashMap<>();
 public int rebuilds;public void createHandlers(){rebuilds++;}
 public java.util.Map<net.minecraft.core.BlockPos,MountedStorage> testEntries(){return storage;}
}''',
'com/simibubi/create/content/contraptions/StructureTransform': '''
public record StructureTransform(net.minecraft.core.BlockPos offset,float xRotation,float yRotation,float zRotation) {}
''',
'com/yourname/radaraddon/contraption/weapon/WeaponSnapshot': '''
public record WeaponSnapshot(WeaponAddress address,net.minecraft.world.level.block.state.BlockState state,net.minecraft.nbt.CompoundTag tag) {}
''',
'com/yourname/radaraddon/contraption/weapon/WeaponClick': '''
public record WeaponClick(WeaponAddress address,net.minecraft.world.InteractionHand hand,net.minecraft.core.Direction side,net.minecraft.world.phys.Vec3 localHit) {}
''',
'com/yourname/radaraddon/contraption/weapon/WeaponSight': '''
final class WeaponSight {static boolean visible=true;static boolean clear(WeaponMount m,net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos clicked,net.minecraft.world.phys.Vec3 hit){return visible;}}
''',
'com/yourname/radaraddon/contraption/weapon/WeaponNetwork': '''
public final class WeaponNetwork {
 public static final java.util.List<WeaponSnapshot> sent=new java.util.ArrayList<>();
 static void tracking(com.simibubi.create.content.contraptions.AbstractContraptionEntity e,WeaponSnapshot s){sent.add(s);}
 static void player(net.minecraft.server.level.ServerPlayer p,WeaponSnapshot s){sent.add(s);}
}''',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper': '''
public class VS2ReflectionHelper {
 public static Object getShipManagingPos(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return l!=null&&p.getX()>900000?l.ship:null;}
 public static Object getLoadedShipById(net.minecraft.world.level.Level l,long id){return l.shipLoaded&&l.ship!=null&&getShipId(l.ship)==id?l.ship:null;}
 public static long getShipId(Object ship){return ((com.yourname.radaraddon.contraption.weapon.SimShip)ship).id;}
}''',
'com/yourname/radaraddon/vs2/VsPhysics': '''
public class VsPhysics {
 public static boolean isLiveLevel(net.minecraft.world.level.Level l){return l!=null&&!l.fake;}
 public static net.minecraft.world.phys.Vec3 pointToWorld(Object ship,net.minecraft.world.phys.Vec3 p,boolean render){
  var v=((com.yourname.radaraddon.contraption.weapon.SimShip)ship).matrix.transformPosition(new org.joml.Vector3d(p.x,p.y,p.z));
  return new net.minecraft.world.phys.Vec3(v.x,v.y,v.z);}
 public static net.minecraft.world.phys.Vec3 pointToLocal(Object ship,net.minecraft.world.phys.Vec3 p,boolean render){
  var v=new org.joml.Matrix4d(((com.yourname.radaraddon.contraption.weapon.SimShip)ship).matrix).invert().transformPosition(new org.joml.Vector3d(p.x,p.y,p.z));
  return new net.minecraft.world.phys.Vec3(v.x,v.y,v.z);}
}''',
'com/yourname/radaraddon/contraption/weapon/SimShip': '''
public class SimShip {public final long id;public final org.joml.Matrix4d matrix;
 public SimShip(long n,org.joml.Matrix4d m){id=n;matrix=m;}}
''',
'com/verr1/taov/blocks/cannon_companion/CannonCompanionBlockEntity': '''
public class CannonCompanionBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public com.simibubi.create.content.contraptions.AbstractContraptionEntity attached;public double angle;
 public net.minecraft.core.Direction left=net.minecraft.core.Direction.NORTH;
 public CannonCompanionBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){super(p,s);}
 public boolean isAttachedTo(com.simibubi.create.content.contraptions.AbstractContraptionEntity e){return attached==e;}
 public net.minecraft.core.Direction leftDirection(){return left;}public void setAngle(double a){angle=a;}
}''',
'com/yourname/radaraddon/contraption/weapon/SimCannonMount': '''
public class SimCannonMount extends net.minecraft.world.level.block.entity.BlockEntity {
 public float yaw;public com.simibubi.create.content.contraptions.AbstractContraptionEntity cannon;
 public SimCannonMount(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){super(p,s);}
 public float taov$getYaw(){return yaw;}public Object taov$getContraption(){return cannon;}
}''',
}

