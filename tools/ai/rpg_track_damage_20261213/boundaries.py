"""Controlled world, VS pose, Create base, effects and entity-registration boundaries.

TrackBlockEntity itself, TrackDamage, TrackPlates, TrackUnwind and their geometry
are compiled as complete production source. No native damage method is copied,
rewritten, or replaced. Giant master routing is observed at its applyHit boundary.
"""

IMPORTS = '''
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import com.yourname.radaraddon.vehicle.wheel.*;
'''

SOURCES = {
'javax.annotation.Nullable': 'public @interface Nullable {}',
'net.minecraft.world.level.block.Block': '''public class Block {
 public final String id; public float resistance=6; public float destroySpeed=1; public boolean air,fluid;
 public Block(String id){this.id=id;} public float getExplosionResistance(){return resistance;}
}''',
'net.minecraft.world.level.block.state.BlockState': '''public class BlockState {
 private final Block block; public final Map<TestProperty<?>,Object> values=new HashMap<>();
 public final Set<Object> tags=new HashSet<>(); public BlockState(Block b){block=b;}
 public Block getBlock(){return block;} public boolean isAir(){return block.air;}
 public net.minecraft.world.level.material.FluidState getFluidState(){return new net.minecraft.world.level.material.FluidState(block.fluid);}
 public float getDestroySpeed(Level l,BlockPos p){return block.destroySpeed;}
 public boolean is(Object tag){return tags.contains(tag);} public boolean hasProperty(TestProperty<?> k){return values.containsKey(k);}
 @SuppressWarnings("unchecked") public <T> T getValue(TestProperty<T> k){return (T)values.get(k);}
 public <T> BlockState setValue(TestProperty<T> k,T v){values.put(k,v);return this;}
}''',
'net.minecraft.world.level.material.FluidState': '''public class FluidState {private final boolean fluid;public FluidState(boolean v){fluid=v;}public boolean isEmpty(){return !fluid;}}''',
'net.minecraft.world.level.Level': '''public class Level {
 public boolean isClientSide,live=true; public long time;
 public final Map<BlockPos,BlockState> states=new LinkedHashMap<>();
 public final Map<BlockPos,BlockEntity> blocks=new LinkedHashMap<>();
 public final List<BlockPos> destroyed=new ArrayList<>(); public int droppedItems;
 public final Set<BlockPos> protectedCells=new HashSet<>(),unloaded=new HashSet<>();
 public static final Block AIR_BLOCK=new Block("minecraft:air"); static {AIR_BLOCK.air=true;}
 public static final BlockState AIR=new BlockState(AIR_BLOCK);
 public BlockState getBlockState(BlockPos p){return states.getOrDefault(p,AIR);}
 public BlockEntity getBlockEntity(BlockPos p){return blocks.get(p);}
 public long getGameTime(){return time;} public boolean hasChunkAt(BlockPos p){return !unloaded.contains(p);}
 public boolean destroyBlock(BlockPos p,boolean drops){if(getBlockState(p).isAir())return false;destroyed.add(p);if(drops)droppedItems++;states.remove(p);blocks.remove(p);return true;}
 public void put(BlockPos p,BlockState state,BlockEntity be){states.put(p,state);if(be!=null){blocks.put(p,be);be.level=this;}}
}''',
'net.minecraft.server.level.ServerLevel': '''public class ServerLevel extends Level {
 public final List<Entity> spawned=new ArrayList<>(); public boolean addFreshEntity(Entity e){spawned.add(e);return true;}
 public Entity getEntity(UUID id){return spawned.stream().filter(e->e.getUUID().equals(id)).findFirst().orElse(null);}
}''',
'net.minecraft.world.level.block.entity.BlockEntity': '''public class BlockEntity {
 public Level level; protected final BlockPos worldPosition; private final BlockState state;
 public int changes,syncs; public BlockEntity(BlockPos p,BlockState s){worldPosition=p;state=s;}
 public BlockPos getBlockPos(){return worldPosition;} public BlockState getBlockState(){return state;}
 public Level getLevel(){return level;} public void setChanged(){changes++;} public void sendData(){syncs++;}
}''',
'net.minecraft.world.entity.Entity': '''public class Entity {
 private static int next; private final int id=++next; private final UUID uuid=UUID.randomUUID();
 public Level world; public Vec3 pos=Vec3.ZERO,velocity=Vec3.ZERO; public String type="test:unknown"; public boolean discarded;
 public Entity(Level l){world=l;} public Level level(){return world;} public int getId(){return id;}
 public UUID getUUID(){return uuid;} public Vec3 position(){return pos;} public Vec3 getDeltaMovement(){return velocity;}
 public Object getType(){return new ResourceLocation(type);} public void discard(){discarded=true;}
}''',
'net.minecraft.server.level.ServerPlayer': '''public class ServerPlayer extends Entity {public ServerPlayer(Level l){super(l);}public void swing(net.minecraft.world.InteractionHand h,boolean broadcast){}}''',
'net.minecraft.core.registries.BuiltInRegistries': '''public class BuiltInRegistries {
 public static final ResourceLocation ROOT_REGISTRY_NAME=new ResourceLocation("minecraft:root");
 public static final Registry ENTITY_TYPE=new Registry(); public static class Registry {public ResourceLocation getKey(Object type){return (ResourceLocation)type;}}
}''',
'net.minecraft.world.level.Explosion': 'public class Explosion {}',
'net.minecraftforge.event.level.ExplosionEvent': '''public class ExplosionEvent {public static class Detonate {
 public net.minecraft.world.level.Explosion getExplosion(){return null;} public Level getLevel(){return null;}
 public List<BlockPos> getAffectedBlocks(){return null;}}}''',
'com.yourname.radaraddon.destruction.DestructionExplosion': 'public class DestructionExplosion extends net.minecraft.world.level.Explosion {}',
'com.yourname.radaraddon.destruction.WeaponDestructionService': '''public class WeaponDestructionService {
 public static boolean mayAlterSurface(ServerLevel l,BlockPos p){return !l.protectedCells.contains(p);}
}''',
'com.yourname.radaraddon.vs2.VS2ReflectionHelper': '''public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(Level l){return l!=null&&l.live;}}''',
'com.yourname.radaraddon.vs2.VsPhysics': '''public class VsPhysics {
 public static Vec3 offset=Vec3.ZERO; public static int wakeCalls; public static final Object SHIP=new Object();
 public static boolean isLiveLevel(Level l){return l!=null&&l.live;} public static Object shipAt(Level l,BlockPos p){return p.getX()>=1000?SHIP:null;}
 public static Vec3 pointToLocal(Object s,Vec3 p,boolean render){return p.subtract(offset);}
 public static Vec3 pointToWorld(Object s,Vec3 p,boolean render){return p.add(offset);}
 public static Vec3 directionToLocal(Object s,Vec3 p,boolean render){return p;}
 public static Vec3 directionToWorld(Object s,Vec3 p,boolean render){return p;}
 public static void wakeById(long id){wakeCalls++;}
}''',
'com.yourname.radaraddon.vs2.VsWheelInducer': '''public class VsWheelInducer {public double[] gearboxState(){return new double[]{1,0,0,0};}}''',
'com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties': '''public class GroundGuardCasualties {
 public static final List<BlockPos> hits=new ArrayList<>(); public static void hit(ServerLevel l,BlockPos p){hits.add(p);}
}''',
'com.yourname.radaraddon.campaign.CampaignUnit': '''public class CampaignUnit {public Vec3 pos;public final Kind kind=new Kind();public static class Kind {public boolean mobile(){return true;}}}''',
'com.yourname.radaraddon.campaign.CampaignBases': '''public class CampaignBases {public static CampaignUnit at(ServerLevel l,BlockPos p){return null;}}''',
'com.yourname.radaraddon.fleet.FleetPartBlock': 'public class FleetPartBlock extends Block {public FleetPartBlock(){super("test:fleet_part");}}',
'com.yourname.radaraddon.fleet.FleetLauncherBlock': 'public class FleetLauncherBlock extends Block {public FleetLauncherBlock(){super("test:fleet_launcher");}}',
'com.yourname.radaraddon.RadarAddonMod': '''public class RadarAddonMod {
 public static final String MOD_ID="radaraddon"; public static final Holder TRACK_BE=new Holder();
 public static class Holder {public Object get(){return null;}}
}''',
'com.simibubi.create.content.kinetics.base.IRotate': 'public interface IRotate {}',
'com.simibubi.create.content.kinetics.base.KineticBlockEntity': '''public class KineticBlockEntity extends BlockEntity {public KineticBlockEntity(BlockPos p,BlockState s){super(p,s);}}''',
'com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform': 'public class ValueBoxTransform {}',
'com.simibubi.create.foundation.blockEntity.behaviour.CenteredSideValueBoxTransform': '''public class CenteredSideValueBoxTransform extends ValueBoxTransform {
 public CenteredSideValueBoxTransform(java.util.function.BiPredicate<BlockState,Direction> p){}
}''',
'software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache': 'public class AnimatableInstanceCache {}',
'software.bernie.geckolib.core.animation.AnimatableManager': 'public class AnimatableManager {public static class ControllerRegistrar {}}',
'software.bernie.geckolib.animatable.GeoBlockEntity': '''public interface GeoBlockEntity {
 void registerControllers(software.bernie.geckolib.core.animation.AnimatableManager.ControllerRegistrar c);
 software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache getAnimatableInstanceCache();
}''',
'software.bernie.geckolib.util.GeckoLibUtil': '''public class GeckoLibUtil {
 public static software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache createInstanceCache(Object o){return new software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache();}
}''',
'com.yourname.radaraddon.network.WheelVisualEntry': '''public class WheelVisualEntry {public boolean hasHydro,hasGearbox,hasPhase,shifting;public double hydro,engine,load;public float phase;public int trackGear;}''',
'com.yourname.radaraddon.vehicle.wheel.TestProperty': 'public class TestProperty<T> {}',
'com.yourname.radaraddon.vehicle.wheel.TireSide': 'public enum TireSide { LEFT, RIGHT }',
'com.yourname.radaraddon.vehicle.wheel.TrackBlock': '''public class TrackBlock extends Block {
 public static final TestProperty<Direction> FACING=new TestProperty<>();
 public static final TestProperty<Boolean> FRONT=new TestProperty<>(),BACK=new TestProperty<>(),SKIRT=new TestProperty<>();
 private final WheelKind kind; public TrackBlock(WheelKind k){super("radaraddon:"+k.name());kind=k;}
 public WheelKind kind(){return kind;} public boolean vvss(){return false;} public boolean vvssBig(){return false;}
 public boolean ibig(){return false;} public boolean christie(){return false;}
 public static boolean rowNeighbours(BlockState a,BlockState b,BlockPos diff){return a.getBlock()==b.getBlock();}
 public BlockState state(boolean front,boolean back){return new BlockState(this).setValue(FACING,Direction.NORTH).setValue(FRONT,front).setValue(BACK,back).setValue(SKIRT,false).setValue(CarTireBlock.SIDE,TireSide.RIGHT);}
}''',
'com.yourname.radaraddon.vehicle.wheel.CarTireBlock': '''public class CarTireBlock {public static final TestProperty<TireSide> SIDE=new TestProperty<>();
 public static Direction outboard(BlockState s){return s.getValue(SIDE)==TireSide.LEFT?Direction.WEST:Direction.EAST;}
 public static Direction inboard(BlockState s){return outboard(s).getOpposite();}
}''',
'com.yourname.radaraddon.vehicle.wheel.TrackBigEnd': 'public class TrackBigEnd {public static final int NONE=0;}',
'com.yourname.radaraddon.vehicle.wheel.TrackBigEndBlock': '''public class TrackBigEndBlock extends Block {public static final TestProperty<Direction> FACING=TrackBlock.FACING;public TrackBigEndBlock(){super("test:big_end");}public int code(){return 0;}}''',
'com.yourname.radaraddon.vehicle.wheel.TrackIbBlock': '''public class TrackIbBlock {public static int layers(BlockState s){return 0;}}''',
'com.yourname.radaraddon.vehicle.wheel.TrackAdjust': '''public class TrackAdjust {public static List<BlockPos> row(Level l,BlockPos p){return List.of(p);}}''',
'com.yourname.radaraddon.vehicle.wheel.WheelArmor': '''public class WheelArmor {
 public static boolean isWheelBlock(BlockState s){return false;} public static boolean protects(Level l,BlockPos p){return false;}
 public static boolean hit(Level l,BlockPos p,Vec3 at,int round,boolean fast,Vec3 vel){return false;}
}''',
'com.yourname.radaraddon.vehicle.wheel.GiantParts': '''public class GiantParts {
 public static Object kindOf(BlockState s){return s.getBlock().id.equals("test:giant_track")?Boolean.TRUE:null;}
 public static GiantSprocketBlockEntity master(Level l,BlockPos p){return l.getBlockEntity(p) instanceof GiantSprocketBlockEntity g?g:null;}
}''',
'com.yourname.radaraddon.vehicle.wheel.GiantSprocketBlockEntity': '''public class GiantSprocketBlockEntity extends BlockEntity {
 public int hits;public Vec3 at;public double damage;public boolean heat,small,force;
 public GiantSprocketBlockEntity(BlockPos p,BlockState s){super(p,s);}
 public void applyHit(Vec3 p,double d,boolean h,boolean s,boolean f){hits++;at=p;damage=d;heat=h;small=s;force=f;}
}''',
'com.yourname.radaraddon.vehicle.wheel.WheelLevelProbe': '''public class WheelLevelProbe implements WheelHeightProbe {
 public static double ground;public WheelLevelProbe(Level l){}
 public double top(double x,double z,double yTop,double yBottom){return ground<=yTop&&ground>=yBottom?ground:Double.NaN;}
}''',
'com.yourname.radaraddon.vehicle.wheel.TrackDamageFx': '''public class TrackDamageFx {
 public static int hits,breaks;public static boolean lastHeat,lastSmall;public static Vec3 lastAt;
 public static Vec3 world(Level l,BlockPos p,Vec3 at){Object s=com.yourname.radaraddon.vs2.VsPhysics.shipAt(l,p);return s==null?at:com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(s,at,false);}
 public static void hit(ServerLevel l,Vec3 at,boolean broke,boolean heat,boolean small){hits++;if(broke)breaks++;lastHeat=heat;lastSmall=small;lastAt=at;}
 public static void destroyed(ServerLevel l,Vec3 p){}public static void repairStart(ServerLevel l,Vec3 p){}
 public static void repairTick(ServerLevel l,BlockPos p,Vec3 v,int step){} public static void repaired(ServerLevel l,BlockPos p,Vec3 v){}
}''',
'com.yourname.radaraddon.vehicle.wheel.ThrownWheelEntity': '''public class ThrownWheelEntity extends Entity {
 public ThrownWheelEntity(Level l){super(l);}public static ThrownWheelEntity drop(ServerLevel l,TrackBlockEntity t,Vec3 at,Vec3 vel,int round){ThrownWheelEntity e=new ThrownWheelEntity(l);l.addFreshEntity(e);return e;}
}''',
'com.yourname.radaraddon.vehicle.wheel.ThrownTrackEntity': '''public class ThrownTrackEntity extends Entity {
 public static final double SPACING=0.25; public final TrackChainLayer chain; public double[] hp;
 private ThrownTrackEntity(Level l,TrackChainLayer c){super(l);chain=c;}
 public static ThrownTrackEntity create(Level l,WheelKind k,TrackChainLayer c,long ship,long key){return new ThrownTrackEntity(l,c);}
 public static ThrownTrackEntity create(Level l,WheelKind k,Vec3 p,double dx,double dz,double[] hs,long ship,long key){throw new AssertionError("Straight-chain fallback outside this focused test");}
 public static List<TrackChainLayer> layersNear(Level l,double x,double z,double range){return new ArrayList<>();}
 public int links(){return chain.count();} public Vec3 linkPos(int k){return new Vec3(chain.x(k),chain.y(k),chain.z(k));}
 public void setPlateHp(double[] h){hp=h;} public double distanceTo(Vec3 p){return linkPos(0).distanceTo(p);}
}''',
}

SOURCES['com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase'] = '''public class WheelBlockEntityBase extends com.simibubi.create.content.kinetics.base.KineticBlockEntity {
 public double lastSpeedAlong,visComp,dispComp,prevComp,visRoll;public boolean visContact=true;
 public WheelBlockEntityBase(Object type,BlockPos p,BlockState s){super(p,s);}
 public WheelKind kind(){return WheelKind.TRACK_LIGHT;}
 public String repairHudKey(double need){return "";}
 protected com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform tuneSlot(){return null;}
 protected void onTuneChanged(int row,WheelTune next){}protected WheelVec anchorShip(WheelKind k,WheelVec f){return WheelVec.ZERO;}
 protected double driveSign(){return 1;}protected void postControls(WheelControlBus b,long key,long time,Direction f){}protected String facesKey(){return "";}
 public List<BlockPos> addPropagationLocations(com.simibubi.create.content.kinetics.base.IRotate b,BlockState s,List<BlockPos> list){return list;}
 public float propagateRotationTo(com.simibubi.create.content.kinetics.base.KineticBlockEntity t,BlockState f,BlockState s,BlockPos d,boolean axes,boolean cogs){return 0;}
 public boolean isCustomConnection(com.simibubi.create.content.kinetics.base.KineticBlockEntity t,BlockState s,BlockState other){return false;}
 protected double stepAssistMax(double speed){return 0;}protected double groundReach(){return 0;}protected double sampleDrop(){return 0;}protected double sampleHalfWidth(){return 0;}
 protected WheelGround withShoe(WheelGround g){return g;}protected WheelHeightProbe groundProbe(WheelVec a,WheelVec v){return new WheelLevelProbe(level);}
 protected void write(CompoundTag t,boolean client){}protected void read(CompoundTag t,boolean client){}
 protected void queueVisualSync(){}protected void fillTrackVisuals(com.yourname.radaraddon.network.WheelVisualEntry e){}
 protected void applyTrackEntry(com.yourname.radaraddon.network.WheelVisualEntry e){}public void tick(){}
 protected void addGoggleExtra(List<net.minecraft.network.chat.Component> tip){}protected int trackFlags(){return 0;}
 protected WheelTune physicsTune(){return WheelTune.DEFAULT;}protected double extensionNow(){return 0;}
 public AABB getRenderBoundingBox(){return new AABB(worldPosition);}
 public WheelTune tune(){return WheelTune.DEFAULT;}public void applyTune(WheelTune t){}protected int signal(Direction d){return 0;}
 public long boundShipId(){return com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,worldPosition)==null?0:71;}
 protected com.yourname.radaraddon.vs2.VsWheelInducer boundInducer(){return null;}
 public double renderCompression(float partial){return visComp;}public double renderSpin(float partial){return 0;}
}'''

for name in ('TrackDriveFx', 'TrackEffects', 'TrackUnwindView'):
    SOURCES['com.yourname.radaraddon.client.' + name] = 'public class ' + name + '{public static void tick(TrackBlockEntity t){}public static void hit(TrackBlockEntity t){}}'


def write(root):
    paths = []
    for name, body in SOURCES.items():
        package = name.rsplit('.', 1)[0]
        p = root / (name.replace('.', '/') + '.java')
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text('package ' + package + ';\n' + IMPORTS + '\n' + body + '\n')
        paths.append(p)
    return paths
