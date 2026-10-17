"""PL004-W2 acceptance 2 and 3: compile the real TorpedoFlight and TorpedoOps (plus the W2 pure classes and
RackLaunchSpawn) against source stubs of the world, entities and mod services, then fly air-dropped torpedoes
through dry phase, water entry, straight run, homing, life and detonation, and fire sea-going tubes to prove
they still take the sinkToWater branch. Demos mutate one rule each and must fail on the matching case."""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MOD = ROOT / 'src/main/java/com/yourname/radaraddon'
REAL = {
    'com/yourname/radaraddon/torpedo/TorpedoFlight.java': MOD / 'torpedo/TorpedoFlight.java',
    'com/yourname/radaraddon/torpedo/TorpedoOps.java': MOD / 'torpedo/TorpedoOps.java',
    'com/yourname/radaraddon/torpedo/TorpedoAirborne.java': MOD / 'torpedo/TorpedoAirborne.java',
    'com/yourname/radaraddon/torpedo/TorpedoDropEnvelope.java': MOD / 'torpedo/TorpedoDropEnvelope.java',
    'com/yourname/radaraddon/torpedo/DropVerdict.java': MOD / 'torpedo/DropVerdict.java',
    'com/yourname/radaraddon/torpedo/TorpedoWaterEntry.java': MOD / 'torpedo/TorpedoWaterEntry.java',
    'com/yourname/radaraddon/bread/procedures/RackLaunchSpawn.java': MOD / 'bread/procedures/RackLaunchSpawn.java',
}


def tool(name: str) -> str:
    """--jdk, then JAVA_HOME, then PATH; with or without .exe (W1/EW-10 convention)."""
    jdk = None
    if '--jdk' in sys.argv:
        jdk = sys.argv[sys.argv.index('--jdk') + 1]
    jdk = jdk or os.environ.get('JAVA_HOME')
    if jdk:
        for cand in (name, name + '.exe'):
            path = Path(jdk) / 'bin' / cand
            if path.exists():
                return str(path)
    found = shutil.which(name)
    if found:
        return found
    raise SystemExit('No ' + name + ' found; pass --jdk <JDK 17> or set JAVA_HOME')


S = {}


def stub(path, body):
    package, _ = path.rsplit('/', 1)
    S[path + '.java'] = 'package ' + package.replace('/', '.') + ';\n' + body


# ---------------------------------------------------------------- Minecraft / Forge
stub('javax/annotation/Nullable', '@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.CLASS) public @interface Nullable {}')
stub('net/minecraft/world/phys/Vec3', '''public class Vec3 {
  public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
  public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
  public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);} public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
  public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);} public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);}
  public double dot(Vec3 o){return x*o.x+y*o.y+z*o.z;} public double lengthSqr(){return dot(this);} public double length(){return Math.sqrt(lengthSqr());}
  public Vec3 normalize(){double l=length();return l<1.0E-4?new Vec3(0,0,0):new Vec3(x/l,y/l,z/l);}
  public Vec3 lerp(Vec3 o,double t){return new Vec3(x+(o.x-x)*t,y+(o.y-y)*t,z+(o.z-z)*t);}
  public double distanceToSqr(Vec3 o){return subtract(o).lengthSqr();} public double distanceTo(Vec3 o){return Math.sqrt(distanceToSqr(o));}
  @Override public boolean equals(Object o){return o instanceof Vec3 v&&v.x==x&&v.y==y&&v.z==z;} @Override public int hashCode(){return Double.hashCode(x)*31+Double.hashCode(y)*7+Double.hashCode(z);}
  @Override public String toString(){return "("+x+", "+y+", "+z+")";}
}''')
stub('net/minecraft/world/phys/AABB', '''public class AABB {
  public final double minX,minY,minZ,maxX,maxY,maxZ;
  public AABB(double a,double b,double c,double d,double e,double f){minX=Math.min(a,d);minY=Math.min(b,e);minZ=Math.min(c,f);maxX=Math.max(a,d);maxY=Math.max(b,e);maxZ=Math.max(c,f);}
  public AABB(Vec3 a,Vec3 b){this(a.x,a.y,a.z,b.x,b.y,b.z);}
  public AABB inflate(double r){return new AABB(minX-r,minY-r,minZ-r,maxX+r,maxY+r,maxZ+r);}
  public boolean contains(Vec3 v){return v.x>=minX&&v.x<maxX&&v.y>=minY&&v.y<maxY&&v.z>=minZ&&v.z<maxZ;}
  public java.util.Optional<Vec3> clip(Vec3 a,Vec3 b){return contains(b)?java.util.Optional.of(b):java.util.Optional.empty();}
}''')
stub('net/minecraft/core/BlockPos', '''public class BlockPos {
  private final int x,y,z; public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
  public static BlockPos containing(double a,double b,double c){return new BlockPos((int)Math.floor(a),(int)Math.floor(b),(int)Math.floor(c));}
  public static BlockPos containing(net.minecraft.world.phys.Vec3 v){return containing(v.x,v.y,v.z);}
  public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
  public long asLong(){return ((long)x<<38)^((long)z<<12)^(y&0xfff);} public String toShortString(){return x+", "+y+", "+z;}
  @Override public boolean equals(Object o){return o instanceof BlockPos p&&p.x==x&&p.y==y&&p.z==z;} @Override public int hashCode(){return (x*31+y)*31+z;}
}''')
stub('net/minecraft/core/Direction', 'public enum Direction { UP, DOWN, NORTH, SOUTH, EAST, WEST }')
stub('net/minecraft/core/particles/SimpleParticleType', 'public class SimpleParticleType {}')
stub('net/minecraft/core/particles/ParticleTypes', 'public class ParticleTypes { public static final SimpleParticleType BUBBLE=new SimpleParticleType(), CLOUD=new SimpleParticleType(); }')
stub('net/minecraft/core/registries/Registries', 'public class Registries { public static final Object DAMAGE_TYPE=new Object(); }')
stub('net/minecraft/nbt/CompoundTag', '''public class CompoundTag {
  private final java.util.Map<String,Object> m=new java.util.HashMap<>();
  public boolean contains(String k){return m.containsKey(k);} public void remove(String k){m.remove(k);}
  public void putBoolean(String k,boolean v){m.put(k,v);} public boolean getBoolean(String k){Object o=m.get(k);return o instanceof Boolean b&&b;}
  public void putInt(String k,int v){m.put(k,v);} public int getInt(String k){Object o=m.get(k);return o instanceof Number n?n.intValue():0;}
  public void putLong(String k,long v){m.put(k,v);} public long getLong(String k){Object o=m.get(k);return o instanceof Number n?n.longValue():0L;}
  public void putDouble(String k,double v){m.put(k,v);} public double getDouble(String k){Object o=m.get(k);return o instanceof Number n?n.doubleValue():0.0;}
  public void putString(String k,String v){m.put(k,v);} public String getString(String k){Object o=m.get(k);return o instanceof String s?s:"";}
}''')
stub('net/minecraft/network/chat/Component', 'public class Component { public final String text; private Component(String t){text=t;} public static Component literal(String t){return new Component(t);} }')
stub('net/minecraft/resources/ResourceLocation', 'public class ResourceLocation { final String v; public ResourceLocation(String v){this.v=v;} public ResourceLocation(String a,String b){this(a+":"+b);} @Override public String toString(){return v;} }')
stub('net/minecraft/resources/ResourceKey', 'public class ResourceKey<T> { final ResourceLocation loc; public ResourceKey(ResourceLocation l){loc=l;} public ResourceLocation location(){return loc;} }')
stub('net/minecraft/sounds/SoundEvent', 'public class SoundEvent {}')
stub('net/minecraft/sounds/SoundSource', 'public enum SoundSource { BLOCKS, NEUTRAL }')
stub('net/minecraft/sounds/SoundEvents', 'public class SoundEvents { public static final SoundEvent BUBBLE_COLUMN_WHIRLPOOL_AMBIENT=new SoundEvent(); }')
stub('net/minecraft/tags/TagKey', 'public class TagKey<T> {}')
stub('net/minecraft/tags/FluidTags', 'public class FluidTags { public static final TagKey<Object> WATER=new TagKey<>(); }')
stub('net/minecraft/util/RandomSource', 'public class RandomSource { public static RandomSource create(){return new RandomSource();} }')
stub('net/minecraft/util/Mth', '''public class Mth {
  public static double atan2(double y,double x){return Math.atan2(y,x);} public static int floor(double v){return (int)Math.floor(v);}
  public static double clamp(double v,double lo,double hi){return v<lo?lo:Math.min(v,hi);} public static int clamp(int v,int lo,int hi){return v<lo?lo:Math.min(v,hi);}
  public static double nextDouble(RandomSource r,double a,double b){return a;}
}''')
stub('net/minecraft/world/InteractionHand', 'public enum InteractionHand { MAIN_HAND, OFF_HAND }')
stub('net/minecraft/world/damagesource/DamageTypes', 'public class DamageTypes { public static final Object EXPLOSION=new Object(); }')
stub('net/minecraft/world/damagesource/DamageSource', 'public class DamageSource { public DamageSource(Object holder){} }')
stub('net/minecraftforge/common/capabilities/Capability', 'public class Capability<T> {}')
stub('net/minecraftforge/common/util/LazyOptional', '''public class LazyOptional<T> { public static <T> LazyOptional<T> empty(){return new LazyOptional<>();}
  public void ifPresent(java.util.function.Consumer<? super T> c){} }''')
stub('net/minecraftforge/registries/ForgeRegistries', '''public class ForgeRegistries { public static final Reg SOUND_EVENTS=new Reg();
  public static class Reg { public net.minecraft.sounds.SoundEvent getValue(net.minecraft.resources.ResourceLocation r){return null;} } }''')
stub('net/minecraft/world/item/Item', 'public class Item {}')
stub('net/minecraft/world/item/ItemStack', '''public class ItemStack {
  public static final ItemStack EMPTY=new ItemStack(null,0); Item item; int count;
  public ItemStack(Item i,int c){item=i;count=c;} public boolean isEmpty(){return item==null||count<=0;} public Item getItem(){return isEmpty()?null:item;}
  public ItemStack split(int n){int k=Math.min(n,count);count-=k;return new ItemStack(item,k);} public int getCount(){return count;}
  public void grow(int n){count+=n;} public void shrink(int n){count-=n;} public int getMaxStackSize(){return 64;}
  public static boolean isSameItemSameTags(ItemStack a,ItemStack b){return a.item==b.item;}
}''')
stub('net/minecraft/world/level/block/Block', 'public class Block { public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(this,false);} }')
stub('net/minecraft/world/level/block/Blocks', 'public class Blocks { public static final Block AIR=new Block(), STONE=new Block(); }')
stub('net/minecraft/world/level/block/state/BlockState', '''public class BlockState {
  final net.minecraft.world.level.block.Block block; final boolean solid;
  public BlockState(net.minecraft.world.level.block.Block b,boolean s){block=b;solid=s;}
  public net.minecraft.world.level.block.Block getBlock(){return block;} public boolean blocksMotion(){return solid;}
}''')
stub('net/minecraft/world/level/material/FluidState', 'public class FluidState { final boolean water; public FluidState(boolean w){water=w;} public boolean is(net.minecraft.tags.TagKey<?> t){return water&&t==net.minecraft.tags.FluidTags.WATER;} }')
stub('net/minecraft/world/level/block/entity/BlockEntity', '''public class BlockEntity {
  final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag(); public int changed;
  public net.minecraft.nbt.CompoundTag getPersistentData(){return data;} public void setChanged(){changed++;}
  public net.minecraft.world.level.block.state.BlockState getBlockState(){return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();}
}''')
stub('net/minecraft/world/level/LevelAccessor', 'public interface LevelAccessor {}')
stub('net/minecraft/world/level/Level', '''import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.state.BlockState;
public class Level implements LevelAccessor {
  public long time; public boolean client; public int waterTop=63; public boolean allLand; public int landTop=60; public int signal;
  public final java.util.Map<BlockPos,BlockState> states=new java.util.HashMap<>();
  public final java.util.Map<BlockPos,net.minecraft.world.level.block.entity.BlockEntity> bes=new java.util.HashMap<>();
  public boolean isClientSide(){return client;} public long getGameTime(){return time;} public int getMinBuildHeight(){return -64;}
  public boolean waterAt(int x,int y,int z){return !allLand&&y<waterTop;}
  public net.minecraft.world.level.material.FluidState getFluidState(BlockPos p){return new net.minecraft.world.level.material.FluidState(waterAt(p.getX(),p.getY(),p.getZ()));}
  public BlockState getBlockState(BlockPos p){BlockState s=states.get(p);if(s!=null)return s;
    return new BlockState(allLand&&p.getY()<landTop?net.minecraft.world.level.block.Blocks.STONE:net.minecraft.world.level.block.Blocks.AIR,allLand&&p.getY()<landTop);}
  public ChunkSource getChunkSource(){return new ChunkSource();}
  public static class ChunkSource { public boolean hasChunk(int x,int z){return true;} }
  public int getBestNeighborSignal(BlockPos p){return signal;}
  public void sendBlockUpdated(BlockPos p,BlockState a,BlockState b,int f){}
  public boolean setBlock(BlockPos p,BlockState s,int f){states.put(p,s);return true;}
  public void playSound(net.minecraft.world.entity.player.Player p,BlockPos pos,net.minecraft.sounds.SoundEvent s,net.minecraft.sounds.SoundSource src,float v,float pitch){}
  public void addParticle(Object t,double a,double b,double c,double d,double e,double f){}
}''')
stub('net/minecraft/server/level/ServerLevel', '''import net.minecraft.world.entity.Entity;
public class ServerLevel extends net.minecraft.world.level.Level {
  public final java.util.List<Entity> spawned=new java.util.ArrayList<>(); public final java.util.List<ServerPlayer> players=new java.util.ArrayList<>();
  public boolean addFreshEntity(Entity e){e.level=this;spawned.add(e);return true;}
  public java.util.List<ServerPlayer> players(){return players;}
  public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension(){return new net.minecraft.resources.ResourceKey<>(new net.minecraft.resources.ResourceLocation("minecraft:overworld"));}
  public int sendParticles(ServerPlayer p,Object t,boolean f,double x,double y,double z,int n,double a,double b,double c,double s){return n;}
  public <T extends Entity> java.util.List<T> getEntitiesOfClass(Class<T> c,net.minecraft.world.phys.AABB box,java.util.function.Predicate<? super T> p){return new java.util.ArrayList<>();}
  public RA registryAccess(){return new RA();}
  public static class RA { public Reg registryOrThrow(Object k){return new Reg();} }
  public static class Reg { public Object getHolderOrThrow(Object k){return k;} }
}''')
stub('net/minecraft/world/entity/EntityType', 'public class EntityType<T> {}')
stub('net/minecraft/world/entity/Entity', '''import net.minecraft.world.phys.Vec3;
public class Entity {
  public net.minecraft.world.level.Level level; public double x,y,z; public Vec3 delta=new Vec3(0,0,0);
  final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();
  public int tickCount; public boolean removed,noGravity,inWater,hasImpulse; public float yRot,xRot; public int rotWrites;
  final java.util.UUID uuid=java.util.UUID.randomUUID(); static int ids; final int id=++ids;
  public Entity(net.minecraft.world.level.Level l){level=l;}
  public net.minecraft.world.level.Level level(){return level;}
  public double getX(){return x;} public double getY(){return y;} public double getZ(){return z;}
  public Vec3 position(){return new Vec3(x,y,z);} public void setPos(double a,double b,double c){x=a;y=b;z=c;}
  public Vec3 getDeltaMovement(){return delta;} public void setDeltaMovement(Vec3 v){delta=v;}
  public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}
  public void discard(){removed=true;} public boolean isRemoved(){return removed;} public boolean isAlive(){return !removed;}
  public void setNoGravity(boolean b){noGravity=b;} public boolean isNoGravity(){return noGravity;} public boolean isInWater(){return inWater;}
  public void setYRot(float r){yRot=r;rotWrites++;} public void setXRot(float r){xRot=r;rotWrites++;} public float getYRot(){return yRot;} public float getXRot(){return xRot;}
  public Vec3 getLookAngle(){double yr=Math.toRadians(yRot),xr=Math.toRadians(xRot);return new Vec3(-Math.sin(yr)*Math.cos(xr),-Math.sin(xr),Math.cos(yr)*Math.cos(xr));}
  public java.util.UUID getUUID(){return uuid;} public int getId(){return id;}
  public net.minecraft.core.BlockPos blockPosition(){return net.minecraft.core.BlockPos.containing(x,y,z);}
  public double distanceToSqr(Vec3 v){return position().distanceToSqr(v);} public void setSilent(boolean b){}
  public <T> net.minecraftforge.common.util.LazyOptional<T> getCapability(net.minecraftforge.common.capabilities.Capability<T> c,net.minecraft.core.Direction d){return net.minecraftforge.common.util.LazyOptional.empty();}
}''')
stub('net/minecraft/world/entity/LivingEntity', 'public class LivingEntity extends Entity { public LivingEntity(net.minecraft.world.level.Level l){super(l);} public boolean hurt(net.minecraft.world.damagesource.DamageSource s,float a){return true;} }')
stub('net/minecraft/world/entity/player/Player', '''import net.minecraft.world.phys.Vec3;
public class Player extends net.minecraft.world.entity.LivingEntity {
  public final java.util.List<String> chat=new java.util.ArrayList<>();
  public Player(net.minecraft.world.level.Level l){super(l);}
  public void displayClientMessage(net.minecraft.network.chat.Component c,boolean bar){chat.add((bar?"[bar]":"[chat]")+c.text);}
  public net.minecraft.world.item.ItemStack getItemInHand(net.minecraft.world.InteractionHand h){return net.minecraft.world.item.ItemStack.EMPTY;}
  public boolean isUnderWater(){return false;} public Vec3 getViewVector(float p){return new Vec3(0,0,1);} public Vec3 getEyePosition(){return position();}
  public Abilities getAbilities(){return new Abilities();} public static class Abilities { public boolean instabuild; }
  public Cooldowns getCooldowns(){return new Cooldowns();} public static class Cooldowns { public void addCooldown(net.minecraft.world.item.Item i,int t){} }
}''')
stub('net/minecraft/server/level/ServerPlayer', 'public class ServerPlayer extends net.minecraft.world.entity.player.Player { public ServerPlayer(net.minecraft.world.level.Level l){super(l);} }')
stub('net/minecraft/world/entity/projectile/AbstractArrow', '''public abstract class AbstractArrow extends net.minecraft.world.entity.Entity {
  public enum Pickup { DISALLOWED, ALLOWED, CREATIVE_ONLY }
  public Pickup pickup=Pickup.ALLOWED;
  protected AbstractArrow(net.minecraft.world.entity.EntityType<?> t,net.minecraft.world.level.Level l){super(l);}
  public void shoot(double dx,double dy,double dz,float v,float inacc){delta=new net.minecraft.world.phys.Vec3(dx,dy,dz).normalize().scale(v);}
  public void setBaseDamage(double d){} public void setKnockback(int k){}
}''')

# ---------------------------------------------------------------- mod services
B = 'com/yourname/radaraddon/'
stub(B + 'BreadMissileVsSafety', '''import net.minecraft.world.entity.Entity;
public class BreadMissileVsSafety { public static final int ARMING_TICKS=25;
  public static boolean skipLaunchInGround(net.minecraft.world.entity.projectile.AbstractArrow a){return false;}
  public static boolean isArmed(Entity e){return e.tickCount>=ARMING_TICKS;}
  public static long launchShipId(Entity e){return 0L;}
  public static boolean rejectOwnShipTarget(Entity e){return false;}
}''')
stub(B + 'RadarAddonLog', '''public class RadarAddonLog { public static final java.util.List<String> lines=new java.util.ArrayList<>();
  public static void info(String m){lines.add(m);} public static void info(String f,Object... a){lines.add(String.format(f,a));}
  public static void warn(String m){lines.add(m);} public static void warn(String f,Object... a){lines.add(String.format(f,a));}
  public static boolean has(String s){for(String l:lines)if(l.contains(s))return true;return false;}
}''')
stub(B + 'IffRegistry', 'public class IffRegistry { public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return false;} }')
stub(B + 'MissileChaseChunkSupport', 'public class MissileChaseChunkSupport { public static void notifyDestroyed(net.minecraft.server.level.ServerLevel l,int id){} }')
stub(B + 'bread/block/entity/HighexplosiveguidedtorpedoblockBlockEntity', '''import net.minecraft.world.item.ItemStack;
public class HighexplosiveguidedtorpedoblockBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
  public final ItemStack[] items={ItemStack.EMPTY};
  public int getContainerSize(){return items.length;} public ItemStack getItem(int i){return items[i];} public void setItem(int i,ItemStack s){items[i]=s;}
  public int getMaxStackSize(){return 64;}
}''')
for name in ('HighexplosiveguidedtorpedotansheEntity', 'HighexplosivetorpedotansheEntity'):
    stub(B + 'bread/entity/' + name, 'public class ' + name + ' extends net.minecraft.world.entity.projectile.AbstractArrow { public ' + name
         + '(net.minecraft.world.entity.EntityType<? extends ' + name + '> t,net.minecraft.world.level.Level l){super(t,l);} }')
stub(B + 'bread/init/MianbaosModernwarfareModBlocks', '''import net.minecraft.world.level.block.Block;import java.util.function.Supplier;
public class MianbaosModernwarfareModBlocks { static final Block G=new Block(), D=new Block();
  public static final Supplier<Block> HIGHEXPLOSIVEGUIDEDTORPEDOBLOCK=()->G, HIGHEXPLOSIVETORPEDOBLOCK=()->D; }''')
stub(B + 'bread/init/MianbaosModernwarfareModItems', '''import net.minecraft.world.item.Item;import java.util.function.Supplier;
public class MianbaosModernwarfareModItems { static final Item G=new Item(), D=new Item();
  public static final Supplier<Item> HIGHEXPLOSIVEGUIDEDTORPEDOITEM=()->G, HIGHEXPLOSIVETORPEDOITEM=()->D; }''')
stub(B + 'bread/init/MianbaosModernwarfareModEntities', '''import net.minecraft.world.entity.EntityType;import java.util.function.Supplier;
import com.yourname.radaraddon.bread.entity.*;
public class MianbaosModernwarfareModEntities {
  public static final Supplier<EntityType<HighexplosiveguidedtorpedotansheEntity>> HIGHEXPLOSIVEGUIDEDTORPEDOTANSHE=EntityType::new;
  public static final Supplier<EntityType<HighexplosivetorpedotansheEntity>> HIGHEXPLOSIVETORPEDOTANSHE=EntityType::new; }''')
stub(B + 'bread/init/MianbaosModernwarfareModParticleTypes', '''import net.minecraft.core.particles.SimpleParticleType;import java.util.function.Supplier;
public class MianbaosModernwarfareModParticleTypes { public static final Supplier<SimpleParticleType> EXPLOSIONLARGE=SimpleParticleType::new, EXPLOSIONSMALL=SimpleParticleType::new; }''')
stub(B + 'bread/network/MianbaosModernwarfareModVariables', '''public class MianbaosModernwarfareModVariables {
  public static final net.minecraftforge.common.capabilities.Capability<PlayerVariables> PLAYER_VARIABLES_CAPABILITY=new net.minecraftforge.common.capabilities.Capability<>();
  public static class PlayerVariables { public boolean camera_shake; public double camera_shake_time; public void syncPlayerVariables(net.minecraft.world.entity.Entity e){} } }''')
stub(B + 'bread/procedures/AgmVsBlastHelper', '''import net.minecraft.world.phys.Vec3;
public class AgmVsBlastHelper { public static Vec3 last; public static int calls;
  public static void sphereBlast(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity s,Vec3 c,float p,long ship,Vec3 imp){calls++;last=c;}
  public static long targetShipId(net.minecraft.world.entity.Entity e){return e.getPersistentData().getLong("target_ship");} }''')
stub(B + 'bread/procedures/RackVsLaunch', '''import net.minecraft.world.phys.Vec3;import net.minecraft.world.entity.Entity;
public class RackVsLaunch { public static RackLaunchSpawn spawn; public static int boosted, ballistic;
  public static RackLaunchSpawn resolve(net.minecraft.world.level.LevelAccessor w,double x,double y,double z,double a,double d,double p){return spawn;}
  public static void stampShipVelocityBeforeSpawn(Entity e,net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){
    boosted++;Vec3 v=e.getDeltaMovement();e.setDeltaMovement(v.add(carrier()).add(v.normalize().scale(0.32)));}
  public static void stampShipVelocityBeforeSpawn(Entity e,net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,boolean barrel){
    if(barrel){stampShipVelocityBeforeSpawn(e,l,p);return;} ballistic++;e.setDeltaMovement(e.getDeltaMovement().add(carrier()));}
  static Vec3 carrier(){Object s=com.yourname.radaraddon.vs2.VS2ReflectionHelper.managing;
    return s==null?new Vec3(0,0,0):com.yourname.radaraddon.vs2.VS2ReflectionHelper.pointVel.scale(1.0/20.0);} }''')
stub(B + 'destruction/BlastWorldPoint', '''import net.minecraft.world.phys.Vec3;
public class BlastWorldPoint { public static boolean transformOk=true; public static final double YARD=2.8e7;
  public static Vec3 worldOrNull(net.minecraft.world.level.Level l,Vec3 p){
    if(p==null||!Double.isFinite(p.x))return null; if(Math.abs(p.x)<1e6)return p; return transformOk?new Vec3(p.x-YARD,p.y+1.0,p.z):null;} }''')
stub(B + 'destruction/LegacyBlastShield', '''import net.minecraft.world.phys.Vec3;
public class LegacyBlastShield {
  public static Vec3 center(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity s,double x,double y,double z){return null;}
  public static float seen(net.minecraft.server.level.ServerLevel l,Vec3 c,net.minecraft.world.entity.Entity e){return 0f;}
  public static double scale(double a,float s){return a*s;} }''')
stub(B + 'destruction/WeaponDestruction', '''public class WeaponDestruction { public static int calls; public static net.minecraft.world.phys.Vec3 last;
  public static boolean beginTerminal(net.minecraft.world.entity.Entity s,net.minecraft.world.phys.Vec3 c,double p){calls++;last=c;return true;} }''')
stub(B + 'munitions/TaovHeBlast', '''public class TaovHeBlast { public static final float TORPEDO_POWER=18.0F; public static net.minecraft.world.phys.Vec3 last;
  public static float aiHePower(net.minecraft.world.entity.Entity s,float f){return f;}
  public static long nearestShipId(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p,double r){last=p;return 0L;} }''')
stub(B + 'munitions/WeaponSpectacle', '''public class WeaponSpectacle { public static net.minecraft.world.phys.Vec3 last;
  public static void from(net.minecraft.world.level.LevelAccessor w,double x,double y,double z,net.minecraft.world.entity.Entity s){last=new net.minecraft.world.phys.Vec3(x,y,z);} }''')
stub(B + 'munitions/WeaponFxGate', 'public class WeaponFxGate { public static boolean skipForeign(net.minecraft.world.entity.Entity e){return false;} }')
stub(B + 'sonar/SonarHoming', '''public class SonarHoming { public static final String NBT_SHIP="sonar_lock_ship"; public static int aims;
  public static void stamp(net.minecraft.world.entity.Entity e,net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){}
  public static boolean maintainAim(net.minecraft.world.entity.Entity e,net.minecraft.server.level.ServerLevel l){aims++;return true;}
  public static boolean stampShip(net.minecraft.world.entity.Entity e,net.minecraft.server.level.ServerLevel l,long ship){return true;} }''')
stub(B + 'vs2/VS2ReflectionHelper', '''import net.minecraft.world.phys.*;
public class VS2ReflectionHelper { public static Object managing; public static Vec3 pointVel=new Vec3(0,0,0);
  public static final java.util.Map<Long,Object> byId=new java.util.HashMap<>(); public static final java.util.Map<Object,AABB> boxes=new java.util.HashMap<>();
  public static final java.util.Map<Object,Long> ids=new java.util.HashMap<>();
  public static Object ship(long id,AABB box){Object o=new Object();byId.put(id,o);boxes.put(o,box);ids.put(o,id);return o;}
  public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level l){return true;}
  public static Object getShipManagingPos(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return managing;}
  public static Object getShipById(net.minecraft.world.level.Level l,long id){return byId.get(id);}
  public static AABB getShipAABB(Object s){return boxes.get(s);}
  public static long getShipId(Object s){Long v=ids.get(s);return v==null?0L:v;}
  public static Vec3 getPointWorldVelocity(Object s,Vec3 p){return pointVel;}
  public static Vec3 getShipNose(Object s){return null;}
  public static Vec3 getShipForward(Object s){return null;} }''')
stub(B + 'vs2/VsShipCache', '''import net.minecraft.world.phys.Vec3;
public class VsShipCache { public static int queries; public static final java.util.List<CachedShip> ships=new java.util.ArrayList<>();
  public static java.util.List<CachedShip> queryAround(net.minecraft.server.level.ServerLevel l,Vec3 o,double r,double minY){queries++;return new java.util.ArrayList<>(ships);}
  public record CachedShip(long id,Vec3 pos,Vec3 vel,double dx,double dy,double dz,long updateTick){} }''')
stub(B + 'world/ExistingBlockEntities', '''public class ExistingBlockEntities {
  public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return l==null?null:l.bes.get(p);} }''')
stub(B + 'torpedo/TorpedoExplosionEffects', '''public class TorpedoExplosionEffects { public static void particles(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 at,boolean water,float size){} public static void sound(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 at,float scale){} }''')
stub(B + 'torpedo/TorpedoAcousticIndex', '''public class TorpedoAcousticIndex { public static int publishes, drops;
  public static void publish(net.minecraft.world.entity.Entity e,long ship){publishes++;} public static void drop(net.minecraft.world.entity.Entity e){drops++;} }''')

PROBE = r'''
import com.yourname.radaraddon.*;
import com.yourname.radaraddon.bread.block.entity.HighexplosiveguidedtorpedoblockBlockEntity;
import com.yourname.radaraddon.bread.entity.*;
import com.yourname.radaraddon.bread.init.*;
import com.yourname.radaraddon.bread.procedures.*;
import com.yourname.radaraddon.destruction.*;
import com.yourname.radaraddon.munitions.*;
import com.yourname.radaraddon.sonar.SonarHoming;
import com.yourname.radaraddon.torpedo.*;
import com.yourname.radaraddon.vs2.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;

public class AirdropProbe {
  static int n; static long clock; static ServerLevel L; static final BlockPos TUBE=new BlockPos(0,100,0);
  static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
  static boolean near(double a,double b){return Math.abs(a-b)<1e-6;}
  static void reset(){
    L=new ServerLevel(); RadarAddonLog.lines.clear(); TorpedoAcousticIndex.publishes=0; TorpedoAcousticIndex.drops=0;
    VsShipCache.queries=0; VsShipCache.ships.clear(); VS2ReflectionHelper.managing=null; VS2ReflectionHelper.byId.clear();
    VS2ReflectionHelper.boxes.clear(); VS2ReflectionHelper.ids.clear(); VS2ReflectionHelper.pointVel=new Vec3(0,0,0);
    RackVsLaunch.boosted=0; RackVsLaunch.ballistic=0; SonarHoming.aims=0; WeaponDestruction.calls=0; WeaponDestruction.last=null;
    AgmVsBlastHelper.calls=0; AgmVsBlastHelper.last=null; TaovHeBlast.last=null; WeaponSpectacle.last=null; BlastWorldPoint.transformOk=true;
  }
  /** Guided tube with 3 rounds; the muzzle (already world space) faces +z. */
  static HighexplosiveguidedtorpedoblockBlockEntity tube(double muzzleY){
    L.states.put(TUBE,MianbaosModernwarfareModBlocks.HIGHEXPLOSIVEGUIDEDTORPEDOBLOCK.get().defaultBlockState());
    HighexplosiveguidedtorpedoblockBlockEntity be=new HighexplosiveguidedtorpedoblockBlockEntity();
    be.items[0]=new ItemStack(MianbaosModernwarfareModItems.HIGHEXPLOSIVEGUIDEDTORPEDOITEM.get(),3); L.bes.put(TUBE,be);
    RackVsLaunch.spawn=new RackLaunchSpawn(0.5,muzzleY,2.6,0,0,1); clock+=1000; L.time=clock; return be;
  }
  static Object carrier(double hullBottom){Object s=VS2ReflectionHelper.ship(7L,new AABB(-6,hullBottom,-10,6,hullBottom+5,10));VS2ReflectionHelper.managing=s;return s;}
  static AbstractArrow fired(){ return (AbstractArrow)L.spawned.get(L.spawned.size()-1); }
  /** One entity tick: vanilla arrow motion (drag 0.99 / 0.6 in water, gravity 0.05), then the trail procedure. */
  static void step(Entity e,boolean guided){
    Vec3 v=e.getDeltaMovement(); e.setPos(e.getX()+v.x,e.getY()+v.y,e.getZ()+v.z);
    e.inWater=L.waterAt((int)Math.floor(e.getX()),(int)Math.floor(e.getY()),(int)Math.floor(e.getZ()));
    double f=e.inWater?0.6:0.99; v=v.scale(f); if(!e.isNoGravity()) v=new Vec3(v.x,v.y-0.05,v.z); e.setDeltaMovement(v);
    e.tickCount++; L.time++; TorpedoFlight.tick(e,guided);
  }
  static AbstractArrow airTorp(boolean guided,double x,double y,double z,Vec3 vel){
    AbstractArrow a=guided?new HighexplosiveguidedtorpedotansheEntity(null,L):new HighexplosivetorpedotansheEntity(null,L);
    a.setPos(x,y,z); a.setDeltaMovement(vel); a.getPersistentData().putBoolean(TorpedoOps.NBT_GUIDED,guided);
    a.getPersistentData().putBoolean(TorpedoAirborne.NBT_AIR,true); return a;
  }
  static double sunk(double muzzleY){ double y=muzzleY; for(int i=1;i<=18&&Math.floor(y)>=63;i++) y=muzzleY-0.7*i; return y; }

  public static void main(String[] args){
    seaTubes(); airSpawnAndFlight(); entryRules(); lifeAndDryCap(); detonation(); refusals();
    System.out.println("torpedo airdrop assertions: "+n+" passed");
  }

  // ---- acceptance 3: surface ships keep the sinkToWater branch
  static void seaTubes(){
    for(int h: new int[]{3,8,12}){
      reset(); HighexplosiveguidedtorpedoblockBlockEntity be=tube(63+h); carrier(62.0);
      ok(TorpedoOps.fireGuidedTube(L,TUBE),"sea tube "+h+" fires");
      AbstractArrow a=fired();
      ok(!a.getPersistentData().contains(TorpedoAirborne.NBT_AIR),"sea tube "+h+": hull touches water, no air drop");
      ok(near(a.getY(),sunk(63+h))&&a.getY()<63,"sea tube "+h+": spawn sunk to water like before ("+a.getY()+")");
      ok(RackVsLaunch.boosted==1&&RackVsLaunch.ballistic==0,"sea tube "+h+": barrel-boost stamp as before");
      ok(TorpedoAcousticIndex.publishes==1,"sea tube "+h+": published on spawn as before");
      ok(near(a.getDeltaMovement().length(),0.9+0.32),"sea tube "+h+": 0.9 launch push kept");
      ok(be.items[0].getCount()==2,"sea tube "+h+": one round used");
      ok(a.getPersistentData().getLong(TorpedoOps.NBT_HOST_SHIP)==7L,"sea tube "+h+": host ship stamped for damage attribution");
    }
    reset(); tube(71);
    ok(TorpedoOps.fireGuidedTube(L,TUBE)&&!fired().getPersistentData().contains(TorpedoAirborne.NBT_AIR)&&fired().getY()<63,"shore tube (no ship) keeps sinkToWater");
    ok(!fired().getPersistentData().contains(TorpedoOps.NBT_HOST_SHIP),"shore tube: no host ship");
    reset(); tube(64.9+5); carrier(64.9);
    ok(TorpedoOps.fireGuidedTube(L,TUBE)&&!fired().getPersistentData().contains(TorpedoAirborne.NBT_AIR),"hull 1.9 above water is still a sea launch");
    reset(); tube(80); carrier(72);
    VS2ReflectionHelper.ship(9L,new AABB(-40,60,-40,40,71.5,40)); VsShipCache.ships.add(new VsShipCache.CachedShip(9L,new Vec3(0,66,0),new Vec3(0,0,0),80,11,80,0));
    ok(TorpedoOps.fireGuidedTube(L,TUBE)&&!fired().getPersistentData().contains(TorpedoAirborne.NBT_AIR),"tube on a ship riding another ship keeps sinkToWater");
  }

  // ---- acceptance 2: air spawn, dry phase, entry, straight run, homing
  static void airSpawnAndFlight(){
    reset(); HighexplosiveguidedtorpedoblockBlockEntity be=tube(95); carrier(90); VS2ReflectionHelper.pointVel=new Vec3(0,0,20);
    ok(TorpedoOps.fireGuidedTube(L,TUBE),"airborne tube drops");
    AbstractArrow a=fired(); var t=a.getPersistentData();
    ok(t.getBoolean(TorpedoAirborne.NBT_AIR)&&near(t.getDouble(TorpedoAirborne.NBT_DROP_Y),95),"air NBT and drop height");
    ok(near(a.getY(),95),"air drop is not sunk to water");
    ok(near(a.getDeltaMovement().z,1.15)&&near(a.getDeltaMovement().y,0)&&near(t.getDouble(TorpedoAirborne.NBT_DROP_V),1.15),"separation 0.15 + carrier 1.0, no barrel boost");
    ok(RackVsLaunch.ballistic==1&&RackVsLaunch.boosted==0,"carrier velocity added once, through the barrelBoost=false stamp");
    ok(TorpedoAcousticIndex.publishes==0,"not published on spawn");
    ok(be.items[0].getCount()==2,"drop uses one round");
    t.putBoolean("坐标模式",true); t.putDouble("target_X",60); t.putDouble("target_Y",61); t.putDouble("target_Z",80);
    VsShipCache.queries=0; a.rotWrites=0; int ticks=0;
    while(!a.isRemoved()&&ticks<400){
      Vec3 before=a.getDeltaMovement(); boolean dryNext=!L.waterAt(0,(int)Math.floor(a.getY()+before.y),0);
      step(a,true); ticks++;
      if(!dryNext) break;
      ok(!a.isNoGravity(),"dry: gravity kept");
      ok(TorpedoAcousticIndex.publishes==0,"dry: no acoustic publish");
      ok(VsShipCache.queries==0,"dry: clipShips not called");
      ok(a.rotWrites==0,"dry: attitude not written");
      ok(near(t.getDouble(TorpedoAirborne.NBT_DRY_VY),a.getDeltaMovement().y),"dry: velocity stored each tick");
      ok(!t.contains(TorpedoAirborne.NBT_WET_TICK),"dry: no wetTick");
    }
    int entry=t.getInt("time");
    ok(t.contains(TorpedoAirborne.NBT_WET_TICK)&&t.getInt(TorpedoAirborne.NBT_WET_TICK)==entry,"first wet tick writes wetTick = time");
    ok(a.isNoGravity()&&!a.isRemoved(),"normal entry goes under water");
    for(int i=1;i<TorpedoDropEnvelope.ARM_RUN_TICKS;i++){
      ok(a.getDeltaMovement().y==0.0&&Math.abs(a.getDeltaMovement().x)<1e-12,"straight run: heading level, not turned to the target (tick "+i+")");
      ok(SonarHoming.aims==0,"straight run: maintainAim not called");
      step(a,true);
    }
    ok(t.getInt("time")-entry==TorpedoDropEnvelope.ARM_RUN_TICKS-1+0,"straight run lasted ARM_RUN_TICKS-1 checked ticks");
    for(int i=0;i<6;i++) step(a,true);
    ok(SonarHoming.aims>0,"after the straight run maintainAim runs");
    ok(a.getDeltaMovement().x>0,"after the straight run the torpedo turns to the target");
    ok(TorpedoAcousticIndex.publishes>0,"under water the torpedo is published");
    ok(VsShipCache.queries>0,"under water and armed clipShips runs");
  }

  // ---- entry rules use the previous dry tick's velocity
  static void entryRules(){
    reset(); AbstractArrow b=airTorp(false,0.5,66.0,0.5,new Vec3(0,-2.6,0));
    step(b,false); ok(!b.isRemoved()&&!b.getPersistentData().contains(TorpedoAirborne.NBT_WET_TICK),"breaker still dry one tick before water");
    step(b,false);
    ok(b.isRemoved()&&RadarAddonLog.has("-> BROKEN"),"entry at the stored dry speed 2.62 breaks (current damped speed would pass)");
    ok(WeaponDestruction.calls==0,"broken torpedo does not explode");

    reset(); AbstractArrow s=airTorp(false,0.5,63.6,0.5,new Vec3(1.8,-0.3,0));
    step(s,false); Vec3 dry=new Vec3(s.getPersistentData().getDouble(TorpedoAirborne.NBT_DRY_VX),s.getPersistentData().getDouble(TorpedoAirborne.NBT_DRY_VY),0);
    step(s,false);
    ok(!s.isRemoved()&&RadarAddonLog.has("-> SKIP"),"shallow entry skips");
    ok(near(s.getDeltaMovement().y,-dry.y*0.5)&&near(s.getDeltaMovement().x,dry.x),"skip: vertical speed reversed and halved");
    ok(!s.getPersistentData().contains(TorpedoAirborne.NBT_WET_TICK)&&!s.isNoGravity(),"skip: still in the dry phase");
    ok(s.getPersistentData().getInt(TorpedoAirborne.NBT_SKIPS)==1,"skip counted");
    step(s,false); ok(TorpedoAcousticIndex.publishes==0&&VsShipCache.queries==0,"after a skip still no publish / clipShips");
  }

  static void lifeAndDryCap(){
    reset(); AbstractArrow a=airTorp(false,0.5,63.9,0.5,new Vec3(0,-0.6,0.8));
    step(a,false); step(a,false);
    int wet=a.getPersistentData().getInt(TorpedoAirborne.NBT_WET_TICK);
    ok(a.getPersistentData().contains(TorpedoAirborne.NBT_WET_TICK)&&wet==2,"normal entry on tick 2");
    while(a.getPersistentData().getInt("time")<TorpedoOps.LIFE_TICKS) step(a,false);
    ok(!a.isRemoved()&&WeaponDestruction.calls==0,"1200 ticks after spawn is not the end of life");
    while(a.getPersistentData().getInt("time")<wet+TorpedoOps.LIFE_TICKS-1) step(a,false);
    ok(!a.isRemoved(),"1199 ticks after entry still running");
    step(a,false);
    ok(a.isRemoved()&&WeaponDestruction.calls==1,"LIFE_TICKS counts from water entry");

    reset(); AbstractArrow d=airTorp(false,0.5,10000,0.5,new Vec3(0,0,0));
    for(int i=0;i<TorpedoDropEnvelope.DRY_MAX_TICKS-1;i++) step(d,false);
    ok(!d.isRemoved(),"dry 199 ticks still falling");
    step(d,false);
    ok(d.isRemoved()&&RadarAddonLog.has("discarded")&&WeaponDestruction.calls==0,"dry phase capped at 200 ticks, discarded without blast");
  }

  static void detonation(){
    reset(); AbstractArrow a=airTorp(true,5,80,5,new Vec3(0,-1,0)); a.tickCount=100; a.getPersistentData().putInt("time",100);
    TorpedoOps.detonate(L,5,64,5,a);
    ok(a.isRemoved()&&WeaponDestruction.calls==0&&AgmVsBlastHelper.calls==0,"dry detonate (onHitBlock) is a dud");
    ok(RadarAddonLog.has("dud on deck"),"dud logged");

    reset(); AbstractArrow s=new HighexplosiveguidedtorpedotansheEntity(null,L); s.tickCount=100;
    TorpedoOps.detonate(L,BlastWorldPoint.YARD+5.0,70,3,s);
    Vec3 w=new Vec3(5.0,71,3);
    ok(w.equals(WeaponDestruction.last)&&w.equals(AgmVsBlastHelper.last)&&w.equals(TaovHeBlast.last)&&w.equals(WeaponSpectacle.last),
       "shipyard point converted to world before every blast use");
    reset(); s=new HighexplosiveguidedtorpedotansheEntity(null,L); s.tickCount=100;
    TorpedoOps.detonate(L,5,62,3,s);
    ok(new Vec3(5,62,3).equals(WeaponDestruction.last),"world point unchanged");
    reset(); BlastWorldPoint.transformOk=false; s=new HighexplosiveguidedtorpedotansheEntity(null,L); s.tickCount=100;
    TorpedoOps.detonate(L,BlastWorldPoint.YARD+5.0,70,3,s);
    ok(s.isRemoved()&&WeaponDestruction.calls==0&&AgmVsBlastHelper.calls==0&&RadarAddonLog.has("abandoned"),"no world point: no blast, discarded, logged");

    reset(); AbstractArrow r=airTorp(true,5,60,5,new Vec3(0,0,1)); r.tickCount=200;
    r.getPersistentData().putInt(TorpedoAirborne.NBT_WET_TICK,100); r.getPersistentData().putInt("time",124);
    TorpedoOps.detonate(L,5,60,5,r);
    ok(!r.isRemoved()&&WeaponDestruction.calls==0&&!r.getPersistentData().getBoolean(TorpedoOps.NBT_BOOM),"arming counts from water entry, not tickCount");
    r.getPersistentData().putInt("time",125);
    TorpedoOps.detonate(L,5,60,5,r);
    ok(r.isRemoved()&&WeaponDestruction.calls==1,"armed 25 ticks after entry");
  }

  static void refusals(){
    reset(); HighexplosiveguidedtorpedoblockBlockEntity be=tube(185); carrier(150);
    ServerPlayer nearP=new ServerPlayer(L); nearP.setPos(0.5,180,20); ServerPlayer farP=new ServerPlayer(L); farP.setPos(0.5,180,80);
    L.players.add(nearP); L.players.add(farP);
    ok(!TorpedoOps.fireGuidedTube(L,TUBE),"122 high is refused");
    ok(L.spawned.isEmpty()&&be.items[0].getCount()==3,"refused: nothing spawned, no round used");
    ok(be.getPersistentData().getLong(TorpedoOps.NBT_LAST_FIRE)==L.getGameTime(),"refused: last-fire stamped so the ticker does not retry every tick");
    ok(RadarAddonLog.has("TOO_HIGH")&&nearP.chat.size()==1&&nearP.chat.get(0).contains("TOO_HIGH")&&farP.chat.isEmpty(),"TOO_HIGH in log and in chat within 32");
    L.time+=TorpedoOps.FIRE_INTERVAL; ok(!TorpedoOps.fireGuidedTube(L,TUBE)&&nearP.chat.size()==1,"same tube within 2 s: no second chat line");
    reset(); tube(95); carrier(90); VS2ReflectionHelper.pointVel=new Vec3(0,0,40);
    ok(!TorpedoOps.fireGuidedTube(L,TUBE)&&RadarAddonLog.has("TOO_FAST"),"2.15 b/t is TOO_FAST");
    reset(); tube(95); carrier(90); L.allLand=true;
    ok(!TorpedoOps.fireGuidedTube(L,TUBE)&&RadarAddonLog.has("NO_WATER_AHEAD"),"over land is NO_WATER_AHEAD");
  }
}
'''


def build_and_run(sources, javac, java, capture=False):
    with tempfile.TemporaryDirectory(prefix='torp-air-') as tmp:
        work = Path(tmp)
        files = []
        for rel, text in sources.items():
            path = work / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding='utf-8')
            files.append(str(path))
        subprocess.run([javac, '--release', '17', '-encoding', 'UTF-8', '-nowarn', '-d', str(work / 'out'), *files], check=True)
        return subprocess.run([java, '-cp', str(work / 'out'), 'AirdropProbe'], capture_output=capture, text=True,
                              check=not capture)


def sources():
    src = dict(S)
    for rel, path in REAL.items():
        src[rel] = path.read_text(encoding='utf-8')
    src['AirdropProbe.java'] = PROBE
    return src


FLIGHT = 'com/yourname/radaraddon/torpedo/TorpedoFlight.java'
OPS = 'com/yourname/radaraddon/torpedo/TorpedoOps.java'
DEMOS = [
    ('dry phase publishes and clips ships', FLIGHT,
     'dryTick(entity, nbt, wet, age);\n\t\t\t\treturn;',
     'dryTick(entity, nbt, wet, age);\n\t\t\t\tif (level instanceof ServerLevel sl0) {'
     ' TorpedoAcousticIndex.publish(entity, 0L); clipShips(sl0, entity); }\n\t\t\t\treturn;',
     'dry: no acoustic publish'),
    ('dry phase clips ships only', FLIGHT,
     'dryTick(entity, nbt, wet, age);\n\t\t\t\treturn;',
     'dryTick(entity, nbt, wet, age);\n\t\t\t\tif (level instanceof ServerLevel sl0) clipShips(sl0, entity);\n\t\t\t\treturn;',
     'dry: clipShips not called'),
    ('entry judged on the damped current velocity', FLIGHT,
     'Vec3 v = nbt.contains(TorpedoAirborne.NBT_DRY_VX)', 'Vec3 v = false',
     'entry at the stored dry speed'),
    ('no straight run after entry', FLIGHT,
     'if (TorpedoAirborne.straightRun(age, wetTick)) {', 'if (false) {',
     'straight run: heading level'),
    ('arming back on tickCount', OPS,
     'if (!TorpedoFlight.airGateOpen(src)) {', 'if (src.tickCount < BreadMissileVsSafety.ARMING_TICKS) {',
     'arming counts from water entry'),
    ('detonate without world conversion', OPS,
     'Vec3 center = BlastWorldPoint.worldOrNull(sl, new Vec3(x, y, z));', 'Vec3 center = new Vec3(x, y, z);',
     'shipyard point converted'),
    ('sea tubes forced to air drop', OPS,
     'if (!TorpedoAirborne.isAirborne(hull.minY, water)) return null;', 'if (false) return null;',
     'sea tube 3: hull touches water'),
]


def main():
    javac, java = tool('javac'), tool('java')
    build_and_run(sources(), javac, java)
    for label, rel, old, new, expect in DEMOS:
        src = sources()
        if src[rel].count(old) != 1:
            raise SystemExit('demo anchor missing: ' + label)
        src[rel] = src[rel].replace(old, new)
        run = build_and_run(src, javac, java, capture=True)
        out = (run.stderr or '') + (run.stdout or '')
        if run.returncode == 0:
            raise SystemExit('demo unexpectedly passed: ' + label)
        if expect not in out:
            raise SystemExit('demo failed on the wrong case: ' + label + '\n' + out[-800:])
        line = next((l for l in out.splitlines() if 'AssertionError' in l), out.strip().splitlines()[-1])
        print('demo (' + label + ') fails as expected:', line.strip())


if __name__ == '__main__':
    main()
