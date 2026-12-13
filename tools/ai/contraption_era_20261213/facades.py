"""Declared engine boundaries. MC Vec3, AABB, VoxelShape, BlockHitResult and NBT stay native binaries."""
from pathlib import Path
import runpy


def build(root, method, reference):
    bridge=root/'tools/ai/turret_weapons_20261213/bridge'
    data=runpy.run_path(str(bridge/'facades.py'))['FACADES']
    data=runpy.run_path(str(bridge/'helpers.py'),init_globals={'FACADES':data})['FACADES']
    data=runpy.run_path(str(bridge/'sight_facades.py'))['extend'](data)
    data.pop('com/yourname/radaraddon/bread/block/SingleUsePanel',None) # Compile the production panel class here.
    # Do not compile WeaponSight here: its external visibility service is unrelated to projectile contacts.
    data['com/yourname/radaraddon/contraption/weapon/WeaponSight']='''final class WeaponSight {static boolean clear(WeaponMount m,net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos b,net.minecraft.world.phys.Vec3 v){return true;}}'''
    data['net/minecraft/world/entity/Entity']=data['net/minecraft/world/entity/Entity'].replace('public int id;', 'public int id;')
    data['net/minecraft/world/entity/Entity']=data['net/minecraft/world/entity/Entity'].replace('public boolean removed;', '''
public int tickCount=10;public boolean own,rocket,proxy;public long launchShip;
public net.minecraft.world.phys.Vec3 velocity=net.minecraft.world.phys.Vec3.ZERO;
private final net.minecraft.nbt.CompoundTag tag=new net.minecraft.nbt.CompoundTag();
public net.minecraft.nbt.CompoundTag getPersistentData(){return tag;}
public net.minecraft.world.phys.Vec3 getDeltaMovement(){return velocity;}
public void setPos(double x,double y,double z){position=new net.minecraft.world.phys.Vec3(x,y,z);}
public void discard(){removed=true;}public boolean isSpectator(){return false;}
public net.minecraft.world.phys.AABB getBoundingBox(){return new net.minecraft.world.phys.AABB(position,position).inflate(.1);}
public boolean removed;''')
    data['net/minecraft/world/entity/projectile/AbstractArrow']='public class AbstractArrow extends net.minecraft.world.entity.Entity {public AbstractArrow(net.minecraft.world.level.Level l){world=l;rocket=true;}public net.minecraft.world.entity.Entity getOwner(){return null;}}'
    data['net/minecraft/world/entity/LivingEntity']='public class LivingEntity extends net.minecraft.world.entity.Entity {public boolean hurt(Object source,float damage){return true;}}'
    data['net/minecraft/world/level/Level']=data['net/minecraft/world/level/Level'].replace('public boolean setBlock(', '''
public boolean removeBlock(net.minecraft.core.BlockPos p,boolean moving){worldWrites++;return states.remove(p)!=null;}
public boolean setBlock(''')
    data['net/minecraft/server/level/ServerLevel']='''
public class ServerLevel extends net.minecraft.world.level.Level {
 public boolean sameThread=true;public int events,particles,sounds;public net.minecraft.core.BlockPos eventPos;
 public final java.util.Random random=new java.util.Random(1);
 public ServerLevel getServer(){return this;}public boolean isSameThread(){return sameThread;}
 public void levelEvent(int code,net.minecraft.core.BlockPos p,int data){events++;eventPos=p;}
 public <T>void sendParticles(T type,double x,double y,double z,int count,double dx,double dy,double dz,double speed){particles++;}
 public void playSound(Object who,net.minecraft.core.BlockPos p,Object sound,Object source,float volume,float pitch){sounds++;}
 public java.util.List<net.minecraft.world.entity.Entity> getEntities(net.minecraft.world.entity.Entity except,net.minecraft.world.phys.AABB box,java.util.function.Predicate<net.minecraft.world.entity.Entity> predicate){
 return entities.values().stream().filter(e->e!=except&&box.intersects(e.getBoundingBox())&&predicate.test(e)).toList();}
 public <T extends net.minecraft.world.entity.Entity>java.util.List<T> getEntitiesOfClass(Class<T> type,net.minecraft.world.phys.AABB box,java.util.function.Predicate<T> predicate){return java.util.List.of();}
 public ServerLevel damageSources(){return this;}public Object explosion(Object a,Object b){return this;}
}'''
    data['net/minecraft/world/level/block/Block']=data['net/minecraft/world/level/block/Block'].replace('public Block(String n)', '''
public static int getId(net.minecraft.world.level.block.state.BlockState s){return s.getBlock().name.hashCode();}
public static class Properties {public static Properties of(){return new Properties();}public Properties sound(Object s){return this;}public Properties strength(float a,float b){return this;}public Properties noOcclusion(){return this;}}
public Block(String n)''')
    data['net/minecraft/world/level/block/state/BlockState']=data['net/minecraft/world/level/block/state/BlockState'].replace('public net.minecraft.world.level.block.Block getBlock()', '''
public boolean isAir(){return block==net.minecraft.world.level.block.Blocks.AIR;}
public net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(net.minecraft.world.level.BlockGetter world,net.minecraft.core.BlockPos pos){return isAir()?net.minecraft.world.phys.shapes.Shapes.empty():block.shape;}
public net.minecraft.world.level.block.Block getBlock()''')
    data['net/minecraft/world/level/block/SoundType']='public class SoundType {public static final SoundType METAL=new SoundType();}'
    data['com/yourname/radaraddon/bread/block/BreadStaticSpec']='public record BreadStaticSpec(net.minecraft.world.phys.shapes.VoxelShape shape) {}'
    data['com/yourname/radaraddon/bread/block/BreadStaticBlock']='public class BreadStaticBlock extends net.minecraft.world.level.block.Block {public BreadStaticBlock(Properties p,BreadStaticSpec s){super("era");shape=s.shape();}}'
    data['com/yourname/radaraddon/vs2/VS2ReflectionHelper']=data['com/yourname/radaraddon/vs2/VS2ReflectionHelper'].replace('public class VS2ReflectionHelper {', 'public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level l){return l!=null&&!l.fake;}')
    data['com/yourname/radaraddon/vs2/VsPhysics']=data['com/yourname/radaraddon/vs2/VsPhysics'].replace('public class VsPhysics {', '''public class VsPhysics {
public static long shipId(Object ship){return ship==null?0:((com.yourname.radaraddon.contraption.weapon.SimShip)ship).id;}
public static java.util.List<Object> rayShips(net.minecraft.world.level.Level level,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){return java.util.List.of();}
public static boolean knownElsewhere(net.minecraft.world.level.Level level,Object ship){return false;}
''')
    data['com/simibubi/create/content/contraptions/Contraption']=data['com/simibubi/create/content/contraptions/Contraption'].replace('public boolean disassembled,deferInvalidate;', 'public boolean disassembled,deferInvalidate;public int colliderInvalidations;public void invalidateColliders(){colliderInvalidations++;}')
    data['com/simibubi/create/content/contraptions/Contraption']=data['com/simibubi/create/content/contraptions/Contraption'].replace('protected MountedStorageManager storage=', 'public final java.util.List<net.minecraft.world.level.block.entity.BlockEntity> maybeInstancedBlockEntities=new java.util.ArrayList<>();protected MountedStorageManager storage=')
    ace=reference('ace.json');vec=reference('vec-helper.json')
    forward=method(ace['content'],'public Vec3 toGlobalVector(Vec3 localVec, float partialTicks, boolean prevAnchor)')
    inverse=method(ace['content'],'public Vec3 toLocalVector(Vec3 globalVec, float partialTicks, boolean prevAnchor)')
    rotate=method(vec['content'],'public static Vec3 rotate(Vec3 vec, double deg, Axis axis)')
    center=method(vec['content'],'public static Vec3 getCenterOf(Vec3i pos)')
    data['com/simibubi/create/foundation/utility/VecHelper']='import net.minecraft.world.phys.Vec3;import net.minecraft.core.*;import net.minecraft.core.Direction.Axis;import net.minecraft.util.Mth;public class VecHelper {public static final Vec3 CENTER_OF_ORIGIN=new Vec3(.5,.5,.5);'+rotate+'\n'+center+'}'
    data['com/simibubi/create/content/contraptions/AbstractContraptionEntity']='''
import net.minecraft.world.phys.Vec3;import com.simibubi.create.foundation.utility.VecHelper;import net.minecraft.core.BlockPos;
public class AbstractContraptionEntity extends net.minecraft.world.entity.Entity {
 public Contraption c;public int statePackets;public float yawOffset;public double turn;public net.minecraft.world.phys.AABB lastBounds;
 public AbstractContraptionEntity(net.minecraft.world.level.Level l,int id,Contraption value){world=l;this.id=id;c=value;}
 public Contraption getContraption(){return c;}public Vec3 getAnchorVec(){return position();}public Vec3 getPrevAnchorVec(){return position();}
 public Vec3 applyRotation(Vec3 p,float t){return VecHelper.rotate(p,turn,net.minecraft.core.Direction.Axis.Y);}
 public Vec3 reverseRotation(Vec3 p,float t){return VecHelper.rotate(p,-turn,net.minecraft.core.Direction.Axis.Y);}
 public Vec3 toGlobalVector(Vec3 p,float t){return toGlobalVector(p,t,false);}public Vec3 toLocalVector(Vec3 p,float t){return toLocalVector(p,t,false);}
 public float getYawOffset(){return yawOffset;}public void setBoundingBox(net.minecraft.world.phys.AABB box){lastBounds=box;}
 public void setBlock(BlockPos p,net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo i){c.blocks.put(p,i);statePackets++;}
 public static class ContraptionRotationState {public float xRotation,yRotation,zRotation;}
'''+forward+'\n'+inverse+'}'
    # Same TAOV fields + native Create transforms as the existing validated bridge fixture.
    data['com/verr1/taov/blocks/cannon_companion/CannonCompanionContraptionEntity']='''
import com.simibubi.create.content.contraptions.*;import net.minecraft.core.*;import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.contraption.weapon.TaovCompanionPose;
public class CannonCompanionContraptionEntity extends AbstractContraptionEntity {
 protected BlockPos controllerPos;protected Direction angleDirection=Direction.UP,leftDirection=Direction.NORTH;
 protected boolean multiTurret;protected float yawOffset;protected double angle,prevAngle;
 public CannonCompanionContraptionEntity(net.minecraft.world.level.Level l,int id,Contraption c){super(l,id,c);}
 public void controller(BlockPos p){controllerPos=p;}public float getAngle(float t){return (float)(prevAngle+(angle-prevAngle)*t);}
 public void configure(Direction axis,Direction left,boolean multi,double value,float offset){angleDirection=axis;leftDirection=left;multiTurret=multi;angle=prevAngle=value;yawOffset=offset;}
 public Vec3 getAnchorVec(){try{return super.getAnchorVec().add(TaovCompanionPose.offset(this));}catch(Exception e){throw new RuntimeException(e);}}
 public Vec3 getPrevAnchorVec(){return getAnchorVec();}
 public Vec3 applyRotation(Vec3 p,float t){try{return TaovCompanionPose.rotate(this,p,t,false);}catch(Exception e){throw new RuntimeException(e);}}
 public Vec3 reverseRotation(Vec3 p,float t){try{return TaovCompanionPose.rotate(this,p,t,true);}catch(Exception e){throw new RuntimeException(e);}}
}'''
    data.update({
        'javax/annotation/Nullable':'public @interface Nullable {}',
        'com/yourname/radaraddon/bread/rpg/BreadRpgFlight':'''public class BreadRpgFlight {
public static boolean isRocket(net.minecraft.world.entity.Entity e){return e.rocket;}
public static boolean isOwnShip(net.minecraft.world.entity.Entity e,long ship){return ship!=0&&e.launchShip==ship;}
public static boolean ignoreImpact(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.HitResult h){return false;}}''',
        'com/yourname/radaraddon/munitions/OwnShipCbcBridge':'public class OwnShipCbcBridge {public static boolean isOwnHull(net.minecraft.world.entity.Entity e,net.minecraft.core.BlockPos p){return e.own;}}',
        'com/yourname/radaraddon/BreadMissileVsSafety':'public class BreadMissileVsSafety {public static boolean isVsCollider(net.minecraft.world.entity.Entity e){return e.proxy;}public static boolean isOwnShipBlast(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 p){return e.own;}}',
        'com/yourname/radaraddon/vs2/WorldShipRayClip':'''public class WorldShipRayClip {public static net.minecraft.world.phys.BlockHitResult wall;
public static net.minecraft.world.phys.BlockHitResult clipWorldBlock(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){return wall;}
public static net.minecraft.world.phys.BlockHitResult clipShipBlock(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){return null;}}''',
        'net/minecraftforge/event/entity/ProjectileImpactEvent':'''public class ProjectileImpactEvent {
public enum ImpactResult {SKIP_ENTITY,STOP_AT_CURRENT_NO_DAMAGE,DEFAULT,STOP_AT_CURRENT}
public static ImpactResult result=ImpactResult.DEFAULT;
public ProjectileImpactEvent(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.HitResult h){}public ImpactResult getImpactResult(){return result;}}''',
        'net/minecraftforge/common/MinecraftForge':'public class MinecraftForge {public static final MinecraftForge EVENT_BUS=new MinecraftForge();public boolean cancel;public boolean post(Object event){return cancel;}}',
        'net/minecraft/core/particles/ParticleTypes':'public class ParticleTypes {public static final Object FLASH=new Object(),CRIT=new Object(),ELECTRIC_SPARK=new Object(),LAVA=new Object(),EXPLOSION=new Object(),LARGE_SMOKE=new Object();}',
        'net/minecraft/sounds/SoundEvents':'public class SoundEvents {public static final SoundEvent ANVIL_LAND=new SoundEvent();}',
        'net/minecraft/sounds/SoundEvent':'public class SoundEvent {}',
        'net/minecraftforge/registries/ForgeRegistries':'public class ForgeRegistries {public static final ForgeRegistries SOUND_EVENTS=new ForgeRegistries();public net.minecraft.sounds.SoundEvent getValue(net.minecraft.resources.ResourceLocation id){return new net.minecraft.sounds.SoundEvent();}}',
        'com/yourname/radaraddon/bread/init/MianbaosModernwarfareModParticleTypes':'public class MianbaosModernwarfareModParticleTypes {public static final java.util.function.Supplier<Object> EXPLOSIONSMALL=Object::new,SHRAPNELTRAILPARTICLE_2=Object::new;}',
        'com/yourname/radaraddon/bread/fx/BreadCombatEffects':'''public class BreadCombatEffects {
public static void particles(net.minecraft.server.level.ServerLevel l,Object type,net.minecraft.world.phys.Vec3 p,int n,double x,double y,double z,double s){l.particles++;}
public static void sound(net.minecraft.server.level.ServerLevel l,Object sound,Object source,net.minecraft.world.phys.Vec3 p,float volume,float pitch){l.sounds++;}}''',
        'com/yourname/radaraddon/destruction/BlastWorldPoint':'public class BlastWorldPoint {public static net.minecraft.world.phys.Vec3 worldOrNull(net.minecraft.world.level.Level l,net.minecraft.world.phys.Vec3 p){return p;}}',
        'com/yourname/radaraddon/RadarAddonMod':'public class RadarAddonMod {public static final String MOD_ID="radaraddon";public static final org.slf4j.Logger LOGGER=com.mojang.logging.LogUtils.getLogger();}',
        'com/yourname/radaraddon/ai/ground/GroundCrewHits':'public class GroundCrewHits {public static void note(long ship,long now,double x,double z,boolean known){}}',
        'com/yourname/radaraddon/munitions/AiCombatMass':'public class AiCombatMass {public static int hits;public static void onPercent(net.minecraft.server.level.ServerLevel l,double x,double y,double z,Object owner,long id,double fraction){hits++;}}',
        'com/yourname/radaraddon/ai/ground/gun/GroundGunRegistry':'public class GroundGunRegistry {public static final java.util.List<GroundGunEntry> all=new java.util.ArrayList<>();public static java.util.Collection<GroundGunEntry> entries(){return all;}}',
        'com/yourname/radaraddon/ai/ground/gun/GroundGunEntry':'''public record GroundGunEntry(net.minecraft.server.level.ServerLevel level,long shipId,GroundTurretMount mount,GroundGunnery gunnery) {}''',
        'com/yourname/radaraddon/ai/ground/gun/GroundGunnery':'public class GroundGunnery {public long damagedUntil;}',
        'com/yourname/radaraddon/ai/ground/gun/GroundTurretMount':'''public class GroundTurretMount {public long jamUntil;public Object carrier;public net.minecraft.world.entity.Entity cannon;public final java.util.List<com.simibubi.create.content.contraptions.AbstractContraptionEntity> parts=new java.util.ArrayList<>();public Object ship(){return carrier;}public net.minecraft.world.entity.Entity gun(){return cannon;}public java.util.List<com.simibubi.create.content.contraptions.AbstractContraptionEntity> turretParts(){return parts;}}''',
        'net/minecraftforge/event/server/ServerStoppedEvent':'public class ServerStoppedEvent {}',
        'net/minecraftforge/eventbus/api/SubscribeEvent':'public @interface SubscribeEvent {}',
        'net/minecraftforge/fml/common/Mod':'public @interface Mod {public @interface EventBusSubscriber {String modid();Bus bus() default Bus.FORGE;public enum Bus {FORGE,MOD}}}',
        'rbasamoyai/createbigcannons/munitions/big_cannon/AbstractBigCannonProjectile':'public class AbstractBigCannonProjectile extends net.minecraft.world.entity.Entity {}',
        'com/yourname/radaraddon/vs2/ShipAnchor':'public class ShipAnchor {public static net.minecraft.world.phys.Vec3 storagePoint(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 p){return p;}}',
        'com/yourname/radaraddon/sfx/hit/HitSfxService':'public class HitSfxService {public static void report(Object... args){}}',
        'com/yourname/radaraddon/sfx/hit/HitSfxKind':'public enum HitSfxKind {RICOCHET,PENETRATE,NONPEN}',
        'com/yourname/radaraddon/sfx/hit/HitSfxMaterial':'public enum HitSfxMaterial {STEEL}',
        'com/yourname/radaraddon/sfx/hit/HitSfxCaliber':'public enum HitSfxCaliber {LARGE,MEDIUM}',
        'com/yourname/radaraddon/sfx/hit/HitSfxEvent':'public class HitSfxEvent {public static final int ORIGIN_TURRET=1;}',
        'com/yourname/radaraddon/sfx/hit/HitVfxMath':'public class HitVfxMath {public static double sphereExit(double[] a,double[] b,double[] d,double r){return -1;}}',
    })
    return data
