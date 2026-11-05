"""RAM-1 SeaRAM turret: the REAL SeaRamBlockEntity / SeaRamControl / SeaRamMode / SeaRamAmmoHandler / SeaRamMenuData /
AmLaunch and the REAL IFF rule (MunitionIffRule + MunitionIffFacts) compiled with javac next to game-boundary stubs, then
driven tick by tick: own intercepts (AUTO), target choice with the IFF filter, shoot-look-shoot, the ECS lease and its
fall-back, the four modes, the redstone edge, the hopper / Create feed (11 max, one round type), comparator, menu data and
old-save NBT. Each mutant of the production sources must fail the run. Not a Minecraft compile: Gradle stays "编译待验".
Run: python tools/ai/test_searam_turret.py
"""
import sys
import ecs2_fixtures as fx

S = {}


def stub(name, body):
    S[name] = body


H = "public static class H<T>{final T v;public H(T v){this.v=v;}public T get(){return v;}}"
stub("org.jetbrains.annotations.NotNull", "public @interface NotNull {}")
stub("org.jetbrains.annotations.Nullable", "public @interface Nullable {}")
stub("net.minecraft.core.Direction", "public enum Direction {DOWN,UP,NORTH,SOUTH,WEST,EAST}")
stub("net.minecraft.nbt.CompoundTag", '''public class CompoundTag {public final java.util.Map<String,Object> m=new java.util.HashMap<>();
 public boolean contains(String k){return m.containsKey(k);}public void putFloat(String k,float v){m.put(k,v);}public float getFloat(String k){Object o=m.get(k);return o instanceof Float f?f:0f;}
 public void putByte(String k,byte v){m.put(k,v);}public byte getByte(String k){Object o=m.get(k);return o instanceof Byte b?b:0;} }''')
stub("net.minecraft.network.chat.Component", "public class Component {public final String s;Component(String s){this.s=s;}public static Component translatable(String k){return new Component(k);}public static Component literal(String k){return new Component(k);}}")
stub("net.minecraft.network.protocol.Packet", "public interface Packet<T> {}")
stub("net.minecraft.network.protocol.game.ClientGamePacketListener", "public interface ClientGamePacketListener {}")
stub("net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket", "public class ClientboundBlockEntityDataPacket implements net.minecraft.network.protocol.Packet<ClientGamePacketListener> {public static ClientboundBlockEntityDataPacket create(net.minecraft.world.level.block.entity.BlockEntity b){return new ClientboundBlockEntityDataPacket();}}")
stub("net.minecraft.world.MenuProvider", "public interface MenuProvider {net.minecraft.network.chat.Component getDisplayName();net.minecraft.world.inventory.AbstractContainerMenu createMenu(int i,net.minecraft.world.entity.player.Inventory v,net.minecraft.world.entity.player.Player p);}")
stub("net.minecraft.world.entity.player.Inventory", "public class Inventory {}")
stub("net.minecraft.world.entity.player.Player", "public class Player extends net.minecraft.world.entity.Entity {}")
stub("net.minecraft.world.inventory.AbstractContainerMenu", "public class AbstractContainerMenu {}")
stub("net.minecraft.world.inventory.ContainerData", "public interface ContainerData {int get(int i);void set(int i,int v);int getCount();}")
stub("net.minecraft.world.item.Item", "public class Item {public final String id;public Item(String id){this.id=id;}}")
stub("net.minecraft.world.item.ItemStack", '''public class ItemStack {public static final ItemStack EMPTY=new ItemStack(null,0);public final net.minecraft.world.item.Item item;private int count;
 public ItemStack(net.minecraft.world.item.Item i,int n){item=i;count=n;}public boolean isEmpty(){return item==null||count<=0;}public boolean is(net.minecraft.world.item.Item i){return !isEmpty()&&item==i;}
 public int getCount(){return isEmpty()?0:count;}public ItemStack copy(){return new ItemStack(item,count);}public void shrink(int n){count-=n;} }''')
stub("net.minecraft.world.phys.AABB", "public class AABB {public AABB(net.minecraft.core.BlockPos p){}public AABB inflate(double d){return this;}}")
stub("net.minecraft.world.level.block.state.properties.Property", "public class Property<T> {public final String name;public Property(String n){name=n;}}")
stub("net.minecraft.world.level.block.state.properties.IntegerProperty", "public class IntegerProperty extends Property<Integer> {public IntegerProperty(String n){super(n);}public static IntegerProperty create(String n,int a,int b){return new IntegerProperty(n);}}")
stub("net.minecraft.world.level.block.state.properties.DirectionProperty", "public class DirectionProperty extends Property<net.minecraft.core.Direction> {public DirectionProperty(String n){super(n);}}")
stub("net.minecraft.world.level.block.state.BlockState", '''public class BlockState {final java.util.Map<Object,Object> v=new java.util.HashMap<>();
 public <T> boolean hasProperty(net.minecraft.world.level.block.state.properties.Property<T> p){return v.containsKey(p);}
 @SuppressWarnings("unchecked") public <T> T getValue(net.minecraft.world.level.block.state.properties.Property<T> p){return (T)v.get(p);}
 public <T,V extends T> BlockState setValue(net.minecraft.world.level.block.state.properties.Property<T> p,V x){BlockState s=new BlockState();s.v.putAll(v);s.v.put(p,x);return s;} }''')
stub("net.minecraft.world.level.block.entity.BlockEntityType", "public class BlockEntityType<T> {}")
stub("net.minecraft.world.level.Level", '''public class Level {public boolean isClientSide;public long time=1000;public long getGameTime(){return time;}
 public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> bes=new java.util.HashMap<>();
 public boolean setBlock(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,int f){var b=bes.get(p);if(b!=null)b.setBlockState(s);return true;}
 public void sendBlockUpdated(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState a,net.minecraft.world.level.block.state.BlockState b,int f){} }''')
stub("net.minecraft.server.level.ServerLevel", '''public class ServerLevel extends net.minecraft.world.level.Level {public int areaCode;public final java.util.List<net.minecraft.world.entity.Entity> spawned=new java.util.ArrayList<>();
 public final java.util.Map<Integer,net.minecraft.world.entity.Entity> ents=new java.util.HashMap<>();
 public net.minecraft.world.entity.Entity getEntity(int id){return ents.get(id);}
 public boolean addFreshEntity(net.minecraft.world.entity.Entity e){spawned.add(e);ents.put(e.getId(),e);return true;}
 public void playSound(net.minecraft.world.entity.player.Player p,net.minecraft.core.BlockPos b,net.minecraft.sounds.SoundEvent s,net.minecraft.sounds.SoundSource c,float v,float q){} }''')
stub("net.minecraft.sounds.SoundEvent", "public class SoundEvent {}")
stub("net.minecraft.sounds.SoundSource", "public enum SoundSource {BLOCKS}")
stub("net.minecraft.world.entity.EntityType", "public class EntityType<T> {}")
stub("net.minecraft.world.entity.Entity", '''public class Entity {static int next=100;public final int id=next++;public final java.util.UUID uuid=java.util.UUID.randomUUID();public net.minecraft.world.phys.Vec3 pos=net.minecraft.world.phys.Vec3.ZERO;public boolean alive=true,threat;
 public long launchShip;public int stamp;public java.util.UUID lock;
 public int getId(){return id;}public java.util.UUID getUUID(){return uuid;}public net.minecraft.world.phys.Vec3 position(){return pos;}public boolean isAlive(){return alive;} }''')
stub("net.minecraft.world.entity.projectile.AbstractArrow", '''public class AbstractArrow extends net.minecraft.world.entity.Entity {public net.minecraft.world.phys.Vec3 dir;
 public void setPos(double x,double y,double z){pos=new net.minecraft.world.phys.Vec3(x,y,z);}public void shoot(double x,double y,double z,float v,float s){dir=new net.minecraft.world.phys.Vec3(x,y,z);}
 public void setSilent(boolean b){}public void setBaseDamage(double d){}public void setKnockback(int k){} }''')
stub("net.minecraftforge.common.capabilities.Capability", "public class Capability<T> {}")
stub("net.minecraftforge.common.capabilities.ForgeCapabilities", "public class ForgeCapabilities {public static final Capability<net.minecraftforge.items.IItemHandler> ITEM_HANDLER=new Capability<>();}")
stub("net.minecraftforge.common.util.LazyOptional", '''public class LazyOptional<T> {private java.util.function.Supplier<T> s;private boolean valid=true;LazyOptional(java.util.function.Supplier<T> s){this.s=s;}
 public static <T> LazyOptional<T> of(java.util.function.Supplier<T> s){return new LazyOptional<>(s);}public static <T> LazyOptional<T> empty(){return new LazyOptional<>(null);}
 public boolean isPresent(){return valid&&s!=null;}public T get(){return s.get();}public void invalidate(){valid=false;}@SuppressWarnings("unchecked") public <X> LazyOptional<X> cast(){return (LazyOptional<X>)this;} }''')
stub("net.minecraftforge.items.IItemHandler", '''public interface IItemHandler {int getSlots();net.minecraft.world.item.ItemStack getStackInSlot(int s);net.minecraft.world.item.ItemStack insertItem(int s,net.minecraft.world.item.ItemStack st,boolean sim);
 net.minecraft.world.item.ItemStack extractItem(int s,int n,boolean sim);int getSlotLimit(int s);boolean isItemValid(int s,net.minecraft.world.item.ItemStack st);}''')
stub("net.minecraft.world.level.block.entity.BlockEntity", '''public class BlockEntity {protected net.minecraft.world.level.Level level;protected final net.minecraft.core.BlockPos worldPosition;private net.minecraft.world.level.block.state.BlockState state;public int changed;
 public BlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> t,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){worldPosition=p;state=s;}
 public void setLevel(net.minecraft.world.level.Level l){level=l;l.bes.put(worldPosition,this);}public net.minecraft.world.level.Level getLevel(){return level;}
 public net.minecraft.core.BlockPos getBlockPos(){return worldPosition;}public net.minecraft.world.level.block.state.BlockState getBlockState(){return state;}public void setBlockState(net.minecraft.world.level.block.state.BlockState s){state=s;}
 public void setChanged(){changed++;}public boolean isRemoved(){return false;}
 protected void saveAdditional(net.minecraft.nbt.CompoundTag t){}public void load(net.minecraft.nbt.CompoundTag t){}public net.minecraft.nbt.CompoundTag saveWithoutMetadata(){var t=new net.minecraft.nbt.CompoundTag();saveAdditional(t);return t;}
 public net.minecraft.nbt.CompoundTag getUpdateTag(){return new net.minecraft.nbt.CompoundTag();}
 public <T> net.minecraftforge.common.util.LazyOptional<T> getCapability(net.minecraftforge.common.capabilities.Capability<T> c,net.minecraft.core.Direction d){return net.minecraftforge.common.util.LazyOptional.empty();}
 public void invalidateCaps(){}public void reviveCaps(){}public net.minecraft.world.phys.AABB getRenderBoundingBox(){return null;}
 public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket(){return null;} }''')
# radaraddon boundary (signatures from the named sources)
stub("com.yourname.radaraddon.antimissile.SeaRamBlock", "public class SeaRamBlock {public static final net.minecraft.world.level.block.state.properties.IntegerProperty AMMO=net.minecraft.world.level.block.state.properties.IntegerProperty.create(\"ammo\",0,11);public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING=new net.minecraft.world.level.block.state.properties.DirectionProperty(\"facing\");}")
stub("com.yourname.radaraddon.antimissile.AmRegistry", "public class AmRegistry {" + H + "public static final H<net.minecraft.world.level.block.entity.BlockEntityType<SeaRamBlockEntity>> SEARAM_BE=new H<>(new net.minecraft.world.level.block.entity.BlockEntityType<>());}")
stub("com.yourname.radaraddon.antimissile.SeaRamMenu", "public class SeaRamMenu extends net.minecraft.world.inventory.AbstractContainerMenu {public SeaRamMenu(int i,net.minecraft.world.entity.player.Inventory v,net.minecraft.core.BlockPos p,net.minecraft.world.inventory.ContainerData d){}}")
stub("com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems", "public class MianbaosModernwarfareModItems {" + H + "public static final H<net.minecraft.world.item.Item> PORTABLEANTIMISSILEMISSILE=new H<>(new net.minecraft.world.item.Item(\"portableantimissilemissile\"));}")
stub("com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities", "public class MianbaosModernwarfareModEntities {" + H + "public static final H<net.minecraft.world.entity.EntityType<com.yourname.radaraddon.bread.entity.PortableantimissilemissiletansheEntity>> PORTABLEANTIMISSILEMISSILETANSHE=new H<>(new net.minecraft.world.entity.EntityType<>());}")
stub("com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds", "public class MianbaosModernwarfareModSounds {" + H + "public static final H<net.minecraft.sounds.SoundEvent> APS_FIRE=new H<>(new net.minecraft.sounds.SoundEvent()),MISSILELAUNCH=new H<>(new net.minecraft.sounds.SoundEvent());}")
stub("com.yourname.radaraddon.bread.entity.PortableantimissilemissiletansheEntity", "public class PortableantimissilemissiletansheEntity extends net.minecraft.world.entity.projectile.AbstractArrow {public PortableantimissilemissiletansheEntity(net.minecraft.world.entity.EntityType<?> t,net.minecraft.world.level.Level l){}}")
stub("com.yourname.radaraddon.bread.procedures.RackVsLaunch", "public class RackVsLaunch {public static void stampShipVelocityBeforeSpawn(net.minecraft.world.entity.Entity e,net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){}}")
stub("com.yourname.radaraddon.ActiveMissileSnap", "public record ActiveMissileSnap(java.util.UUID id) {}")
stub("com.yourname.radaraddon.ActiveMissileIndex", '''public class ActiveMissileIndex {public static final java.util.List<net.minecraft.world.entity.Entity> all=new java.util.ArrayList<>();
 public static java.util.List<ActiveMissileSnap> query(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 at,double r){var o=new java.util.ArrayList<ActiveMissileSnap>();for(var e:all)if(e.isAlive()&&e.position().distanceTo(at)<=r)o.add(new ActiveMissileSnap(e.getUUID()));return o;}
 public static net.minecraft.world.entity.Entity resolve(net.minecraft.server.level.ServerLevel l,java.util.UUID id){for(var e:all)if(e.getUUID().equals(id))return e;return null;} }''')
stub("com.yourname.radaraddon.vs2.VsPhysics", '''public class VsPhysics {public static boolean isLiveLevel(net.minecraft.server.level.ServerLevel l){return true;}public static Object shipAt(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return null;}
 public static long shipId(Object s){return 0L;}public static net.minecraft.world.phys.Vec3 pointToWorld(Object s,net.minecraft.world.phys.Vec3 v,boolean b){return v;}
 public static net.minecraft.world.phys.Vec3 directionToLocal(Object s,net.minecraft.world.phys.Vec3 v,boolean b){return v;}public static net.minecraft.world.phys.Vec3 directionToWorld(Object s,net.minecraft.world.phys.Vec3 v,boolean b){return v;} }''')
stub("com.yourname.radaraddon.aps.ApsInterceptorGuidance", '''public class ApsInterceptorGuidance {public static final double MAX_SEEK_M=400.0;
 public static double rangeScale(net.minecraft.world.entity.Entity e){return 1.0;}public static double seekRange(net.minecraft.world.entity.Entity i,net.minecraft.world.entity.Entity t){return MAX_SEEK_M*rangeScale(i);}
 public static boolean isValidThreat(net.minecraft.world.entity.Entity e){return e!=null&&e.isAlive()&&e.threat;}
 public static void tagLock(net.minecraft.world.entity.Entity i,net.minecraft.world.entity.Entity t){if(i!=null&&t!=null)i.lock=t.getUUID();} }''')
# IncomingMunitionFilter.ignoreForWarnAndAps: same order as the source (interceptor out, then LaunchIdentity.facts -> the REAL MunitionIffRule).
stub("com.yourname.radaraddon.combat.IncomingMunitionFilter", '''public class IncomingMunitionFilter {
 public static boolean ignoreForWarnAndAps(net.minecraft.server.level.ServerLevel l,long own,net.minecraft.world.phys.Vec3 at,net.minecraft.world.entity.Entity e){
  if(e==null||!e.isAlive())return true;if(e instanceof com.yourname.radaraddon.bread.entity.PortableantimissilemissiletansheEntity)return true;
  MunitionIffFacts f=new MunitionIffFacts();f.ownShipId=own;f.ownCode=MunitionIffRule.ownCode(own,0,0,l.areaCode);f.launchShip=e.launchShip;f.stampCode=e.stamp;
  return MunitionIffRule.friendly(f);} }''')

VEC_EXTRA = ('public static Vec3 atBottomCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY(),p.getZ()+.5);} '
             'public Vec3 add(Vec3 b)')

HARNESS = r'''
import com.yourname.radaraddon.antimissile.*;import com.yourname.radaraddon.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.world.phys.*;import net.minecraft.world.item.*;import net.minecraft.nbt.*;
public class TurretRun {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static ServerLevel l;static SeaRamBlockEntity be;static final BlockPos P=new BlockPos(0,64,0),CONSOLE=new BlockPos(10,65,-20);
 static SeaRamBlockEntity fresh(int ammo){return fresh(ammo,P);}
 static SeaRamBlockEntity fresh(int ammo,BlockPos at){l=new ServerLevel();ActiveMissileIndex.all.clear();
  var st=new net.minecraft.world.level.block.state.BlockState().setValue(SeaRamBlock.FACING,Direction.NORTH).setValue(SeaRamBlock.AMMO,ammo);
  be=new SeaRamBlockEntity(at,st);be.setLevel(l);return be;}
 static Entity missile(double x,double y,double z){Entity e=new Entity();e.threat=true;e.pos=new Vec3(x,y,z);ActiveMissileIndex.all.add(e);return e;}
 static void run(int ticks){for(int i=0;i<ticks;i++){l.time++;SeaRamBlockEntity.tick(l,P,be.getBlockState(),be);}}
 static int shots(){return l.spawned.size();}
 static void redstone(boolean on){try{var m=SeaRamBlockEntity.class.getDeclaredMethod("redstone",boolean.class);m.setAccessible(true);m.invoke(be,on);}catch(Exception x){throw new RuntimeException(x);}}
 public static void main(String[] a){
  // ---- NBT: an old save has no RamMode key and loads AUTO; the key round-trips; old keys untouched.
  fresh(11);var old=new CompoundTag();old.putFloat("Yaw",90f);old.putFloat("Pitch",5f);be.load(old);
  req(be.mode()==SeaRamMode.AUTO&&be.yaw()==90f,"pre-RAM-1 save loads as AUTO");
  be.setMode(SeaRamMode.REDSTONE);var t=be.saveWithoutMetadata();req(t.getByte(SeaRamBlockEntity.NBT_MODE)==2&&t.contains("Yaw")&&t.contains("Pitch"),"RamMode saved next to the old keys");
  fresh(11);be.load(t);req(be.mode()==SeaRamMode.REDSTONE,"RamMode loads");
  var bad=new CompoundTag();bad.putByte(SeaRamBlockEntity.NBT_MODE,(byte)99);fresh(11);be.load(bad);req(be.mode()==SeaRamMode.AUTO,"unknown code -> AUTO");

  // ---- AUTO own intercept: hostile in reach is engaged within one search period; the lock is the threat.
  fresh(11);Entity h=missile(0,80,-200);run(SeaRamControl.AUTO_SCAN_TICKS);
  req(shots()==1&&be.ammo()==10&&((Entity)l.spawned.get(0)).lock.equals(h.getUUID()),"AUTO fires one locked round ("+shots()+")");
  req(be.lastResult()==SeaRamControl.R_LAUNCHED&&be.lastSource()==SeaRamControl.S_AUTO&&be.cooldown()>0,"result / source / cooldown");
  req(be.lastTargetDist()>150&&be.lastTargetDist()<250,"last target distance "+be.lastTargetDist());
  float bearing=be.lastTargetYaw();req(Math.abs(Math.abs(bearing)-180f)<1f,"target to the north: yaw 180 ("+bearing+")");
  // shoot-look-shoot: the round is still flying at the same threat -> no second round even after the cooldown.
  run(SeaRamBlockEntity.COOLDOWN_TICKS+SeaRamControl.AUTO_SCAN_TICKS*2);req(shots()==1,"looks while its round is flying");
  ((Entity)l.spawned.get(0)).alive=false;run(SeaRamControl.AUTO_SCAN_TICKS);req(shots()==2&&be.ammo()==9,"miss -> shoots again");
  // out of reach: nothing.
  fresh(11);missile(0,64,-600);run(40);req(shots()==0,"no round at a threat beyond 400");
  req(be.fireAt(l,ActiveMissileIndex.all.get(0),SeaRamControl.S_ECS)==null&&be.lastResult()==SeaRamControl.R_OUT_OF_REACH,"ECS order beyond reach refused");

  // ---- IFF: a closer friendly (same IFF area code) is skipped for the farther hostile; friendly only = no launch.
  fresh(11);l.areaCode=7;Entity fr=missile(0,70,-60);fr.stamp=7;Entity ho=missile(0,70,-300);run(SeaRamControl.AUTO_SCAN_TICKS);
  req(shots()==1&&((Entity)l.spawned.get(0)).lock.equals(ho.getUUID()),"friendly skipped, hostile engaged");
  fresh(11);l.areaCode=7;Entity fr2=missile(0,70,-80);fr2.stamp=7;run(40);req(shots()==0,"only friendly in the sky: no launch");
  // an ECS order at a friendly munition is refused by the turret's own IFF check
  req(be.fireAt(l,fr2,SeaRamControl.S_ECS)==null&&be.lastResult()==SeaRamControl.R_FRIENDLY&&shots()==0,"ECS order at a friendly refused");
  fresh(11);Entity own=missile(0,70,-80);own.launchShip=0;own.stamp=0;l.areaCode=0;
  req(be.fireAt(l,own,SeaRamControl.S_ECS)!=null&&be.lastSource()==SeaRamControl.S_ECS,"unset codes never match: an unknown round is engaged");

  // ---- ECS lease: listed by a console -> no own intercepts; lease runs out -> back to AUTO.
  req(SeaRamControl.LEASE_TICKS>40&&SeaRamControl.LEASE_TICKS<=100,"lease outlives the 40-tick idle scan, falls back within 5 s");
  fresh(11);be.notifyEcs(CONSOLE);missile(0,80,-200);run(SeaRamControl.LEASE_TICKS-1);
  req(shots()==0&&be.ecsHeld()&&CONSOLE.equals(be.ecsConsole()),"leased: own intercepts off");
  run(SeaRamControl.AUTO_SCAN_TICKS+1);req(!be.ecsHeld()&&be.ecsConsole()==null&&shots()==1,"lease timed out -> local AUTO fires");
  fresh(11);be.notifyEcs(CONSOLE);missile(0,80,-200);run(10);be.releaseEcs(new BlockPos(1,1,1));req(be.ecsHeld(),"another console cannot release it");
  be.releaseEcs(CONSOLE);run(SeaRamControl.AUTO_SCAN_TICKS);req(!be.ecsHeld()&&shots()==1,"release -> local at once");
  // leased: the ECS order fires (cooldown and ammo respected)
  fresh(11);be.notifyEcs(CONSOLE);Entity th=missile(0,80,-200);req(be.fireAt(l,th,SeaRamControl.S_ECS)!=null&&be.lastSource()==SeaRamControl.S_ECS,"ECS order fires");
  req(be.fireAt(l,th,SeaRamControl.S_ECS)==null&&be.lastResult()==SeaRamControl.R_COOLDOWN,"cooldown respected");
  fresh(0);be.notifyEcs(CONSOLE);req(be.fireAt(l,missile(0,80,-200),SeaRamControl.S_ECS)==null&&be.lastResult()==SeaRamControl.R_NO_AMMO,"empty respected");

  // ---- modes
  fresh(11);be.setMode(SeaRamMode.ECS);missile(0,80,-200);run(60);req(shots()==0,"ECS mode: no own intercepts without a lease");
  redstone(true);redstone(false);req(shots()==0&&be.lastResult()==SeaRamControl.R_MODE,"ECS mode ignores redstone");
  be.notifyEcs(CONSOLE);req(be.ecsHeld(),"ECS mode takes the lease");
  fresh(11);be.setMode(SeaRamMode.REDSTONE);missile(0,80,-200);run(60);req(shots()==0,"REDSTONE mode: no own intercepts");
  be.notifyEcs(CONSOLE);req(!be.ecsHeld()&&!be.ecsAccepts(),"REDSTONE mode refuses the lease");
  redstone(true);req(shots()==1&&be.lastSource()==SeaRamControl.S_REDSTONE,"rising edge fires");
  run(SeaRamBlockEntity.COOLDOWN_TICKS+1);redstone(true);req(shots()==1,"held signal does not refire");
  redstone(false);redstone(true);req(shots()==2,"next edge fires");
  fresh(11);be.setMode(SeaRamMode.OFF);missile(0,80,-200);run(60);redstone(true);be.notifyEcs(CONSOLE);
  req(shots()==0&&!be.ecsHeld()&&be.lastResult()==SeaRamControl.R_MODE,"OFF: nothing fires");
  fresh(11);missile(0,80,-200);be.notifyEcs(CONSOLE);redstone(true);req(shots()==0,"AUTO but leased: redstone waits for ECS");
  fresh(11);be.notifyEcs(CONSOLE);be.setMode(SeaRamMode.REDSTONE);req(!be.ecsHeld(),"leaving an ECS mode drops the lease");
  fresh(11);redstone(true);req(shots()==0&&be.lastResult()==SeaRamControl.R_NO_TARGET,"redstone with an empty sky: no round wasted");

  // ---- feed (hopper / Create): sides and bottom, one round type, 11 max, nothing out
  fresh(0);var top=be.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER,Direction.UP);
  var side=be.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER,Direction.NORTH);
  var bottom=be.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER,Direction.DOWN);
  req(!top.isPresent()&&side.isPresent()&&bottom.isPresent(),"feed on the sides and the bottom only");
  net.minecraftforge.items.IItemHandler hnd=(net.minecraftforge.items.IItemHandler)side.get();
  Item round=com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems.PORTABLEANTIMISSILEMISSILE.get();
  req(hnd.insertItem(0,new ItemStack(new Item("rim7_sea_sparrow"),4),false).getCount()==4&&be.ammo()==0,"other rounds refused");
  req(hnd.insertItem(0,new ItemStack(round,4),true).isEmpty()&&be.ammo()==0,"simulate changes nothing");
  req(hnd.insertItem(0,new ItemStack(round,4),false).isEmpty()&&be.ammo()==4,"4 in");
  var rest=hnd.insertItem(0,new ItemStack(round,16),false);req(be.ammo()==11&&rest.getCount()==9,"fills to 11, returns 9");
  req(hnd.insertItem(0,new ItemStack(round,1),false).getCount()==1&&be.ammo()==11,"full: refuses");
  req(hnd.extractItem(0,5,false).isEmpty()&&be.ammo()==11,"nothing comes out");
  req(hnd.getStackInSlot(0).getCount()==11&&hnd.getSlotLimit(0)==11&&hnd.isItemValid(0,new ItemStack(round,1))&&!hnd.isItemValid(0,new ItemStack(new Item("x"),1)),"slot view");
  be.invalidateCaps();req(!side.isPresent(),"capability invalidated with the block");
  // comparator: 0 empty, 15 full, each round a step
  int prev=-1;for(int k=0;k<=11;k++){int c=SeaRamControl.comparator(k);req(c>prev&&c>=0&&c<=15,"comparator step "+k);prev=c;}
  req(SeaRamControl.comparator(0)==0&&SeaRamControl.comparator(11)==15,"comparator ends");

  // ---- menu data: shorts only, ECS station as an offset
  fresh(7,new BlockPos(300,60,-400));be.notifyEcs(new BlockPos(310,61,-420));var d=be.menuData();
  req(d.getCount()==SeaRamControl.DATA_COUNT&&d.get(SeaRamControl.D_AMMO)==7&&d.get(SeaRamControl.D_LEASED)==1,"menu ammo / lease");
  req(d.get(SeaRamControl.D_ECS_DX)==10&&d.get(SeaRamControl.D_ECS_DY)==1&&d.get(SeaRamControl.D_ECS_DZ)==-20,"ECS station offset");
  req(d.get(SeaRamControl.D_SHOT_AGE)==-1&&d.get(SeaRamControl.D_LEASE_LEFT)==SeaRamControl.LEASE_TICKS,"never fired / lease left");
  for(int i=0;i<d.getCount();i++)req(d.get(i)>=-32768&&d.get(i)<=32767,"slot "+i+" fits a short");
  System.out.println("PASS searam turret "+n);
 }
}
'''

REAL = ["antimissile/SeaRamBlockEntity.java", "antimissile/SeaRamControl.java", "antimissile/SeaRamMode.java",
        "antimissile/SeaRamGeometry.java", "antimissile/SeaRamAmmoHandler.java", "antimissile/SeaRamMenuData.java",
        "antimissile/AmLaunch.java", "antimissile/AmPendingThreat.java", "combat/MunitionIffRule.java", "combat/MunitionIffFacts.java"]

# (file, production text, mutant text): every one must make the run fail.
MUTANTS = [
    ("antimissile/SeaRamControl.java", "return mode == SeaRamMode.AUTO && !leased;", "return mode == SeaRamMode.AUTO;"),
    ("antimissile/SeaRamControl.java", "return mode == SeaRamMode.REDSTONE || (mode == SeaRamMode.AUTO && !leased);", "return mode == SeaRamMode.AUTO && !leased;"),
    ("antimissile/SeaRamControl.java", "return mode == SeaRamMode.AUTO || mode == SeaRamMode.ECS;", "return mode != SeaRamMode.OFF;"),
    ("antimissile/SeaRamControl.java", "Math.min(offered, SeaRamGeometry.CELLS - Math.max(0, ammo))", "offered"),
    ("antimissile/SeaRamControl.java", "if (ammo >= SeaRamGeometry.CELLS) return 15;", "if (ammo >= SeaRamGeometry.CELLS) return 14;"),
    ("antimissile/SeaRamControl.java", "LEASE_TICKS = 60;", "LEASE_TICKS = 6000;"),
    ("antimissile/SeaRamBlockEntity.java", "mode = tag.contains(NBT_MODE) ? SeaRamMode.fromCode(tag.getByte(NBT_MODE)) : SeaRamMode.AUTO;", "mode = SeaRamMode.fromCode(tag.getByte(NBT_MODE) + 3);"),
    ("antimissile/SeaRamBlockEntity.java", "} else if (IncomingMunitionFilter.ignoreForWarnAndAps(sl, VsPhysics.shipId(ship), centre, threat)) {", "} else if (false) {"),
    ("antimissile/SeaRamBlockEntity.java", "if (SeaRamControl.holdForLastShot(same, prev != null && prev.isAlive())) return;", ""),
    ("antimissile/SeaRamBlockEntity.java", "if (ecsConsole == null || console == null || ecsConsole.equals(console)) {", "if (false) {"),
    ("antimissile/SeaRamBlockEntity.java", "if (cap == ForgeCapabilities.ITEM_HANDLER && side != Direction.UP)", "if (cap == ForgeCapabilities.ITEM_HANDLER)"),
    ("antimissile/SeaRamBlockEntity.java", "if (threat.position().distanceTo(centre) > ApsInterceptorGuidance.seekRange(null, threat)) return note(SeaRamControl.R_OUT_OF_REACH, source);", ""),
    ("antimissile/SeaRamAmmoHandler.java", "if (slot != 0 || stack.isEmpty() || !SeaRamBlockEntity.isAmmo(stack)) return stack;", "if (slot != 0 || stack.isEmpty()) return stack;"),
    ("antimissile/SeaRamAmmoHandler.java", "if (!simulate) be.addRounds(take);", "be.addRounds(take);"),
    ("antimissile/AmLaunch.java", "if (!ApsInterceptorGuidance.isValidThreat(e) || com.yourname.radaraddon.combat.IncomingMunitionFilter.ignoreForWarnAndAps(level, ownShip, at, e)) continue;",
     "if (!ApsInterceptorGuidance.isValidThreat(e)) continue;"),
    ("combat/MunitionIffRule.java", "return f.stampCode == c ||", "return "),
    ("antimissile/SeaRamMenuData.java", "SeaRamControl.s16(c.getX() - p.getX())", "SeaRamControl.s16(c.getX())"),
]


def tree(over=None):
    t = fx.base_tree()
    t.files["net/minecraft/world/phys/Vec3.java"] = t.files["net/minecraft/world/phys/Vec3.java"].replace("public Vec3 add(Vec3 b)", VEC_EXTRA, 1)
    for k, v in S.items():
        t.add(k, v)
    for rel in REAL:
        t.real(rel)
    if over:
        rel, old, new = over
        key = fx.PKG + rel
        assert t.files[key].count(old) == 1, (rel, old)
        t.files[key] = t.files[key].replace(old, new)
    t.raw("TurretRun.java", HARNESS)
    return t


def main():
    ok, out = fx.compile_run(tree(), "TurretRun")
    print("\n".join(x for x in out.strip().splitlines() if "Picked up" not in x)[-3000:])
    if not ok:
        return 1
    caught = 0
    for m in MUTANTS:
        ok2, out2 = fx.compile_run(tree(m), "TurretRun")
        if ok2:
            print("MUTANT SURVIVED:", m[0], m[1][:70])
            return 1
        if out2.startswith("COMPILE"):
            print("MUTANT DOES NOT COMPILE (bad mutant):", m[0], m[1][:70], out2[:600])
            return 1
        caught += 1
    print("PASS searam turret mutants %d/%d caught" % (caught, len(MUTANTS)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
