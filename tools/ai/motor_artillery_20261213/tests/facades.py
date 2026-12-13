"""Explicit deterministic engine/project boundaries for behavior tests; not game APIs."""
from pathlib import Path

SOURCES = {
'javax/annotation/Nullable': 'public @interface Nullable {}',
'net/minecraft/resources/ResourceLocation': '''public final class ResourceLocation {
 private final String key; public ResourceLocation(String key){this.key=key;} public ResourceLocation(String a,String b){this(a+":"+b);}
 public static ResourceLocation tryParse(String x){return x==null||!x.contains(":")?null:new ResourceLocation(x);}
 public String toString(){return key;} public boolean equals(Object x){return x instanceof ResourceLocation r&&r.key.equals(key);} public int hashCode(){return key.hashCode();}
}''',
'net/minecraft/resources/ResourceKey': '''public final class ResourceKey<T> {
 private final ResourceLocation value; private ResourceKey(ResourceLocation v){value=v;} public static <T> ResourceKey<T> create(Object registry,ResourceLocation v){return new ResourceKey<T>(v);}
 public ResourceLocation location(){return value;} public boolean equals(Object x){return x instanceof ResourceKey<?> k&&k.value.equals(value);} public int hashCode(){return value.hashCode();}
}''',
'net/minecraft/core/registries/Registries': 'public final class Registries {public static final Object DIMENSION=new Object();}',
'net/minecraft/core/BlockPos': '''public record BlockPos(int x,int y,int z) {
 public static final BlockPos ZERO=new BlockPos(0,0,0); public BlockPos immutable(){return this;}
 public static BlockPos containing(net.minecraft.world.phys.Vec3 v){return new BlockPos((int)Math.floor(v.x),(int)Math.floor(v.y),(int)Math.floor(v.z));}
 public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
}''',
'net/minecraft/world/phys/Vec3': '''public final class Vec3 {
 public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0); public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);} public Vec3 add(Vec3 v){return add(v.x,v.y,v.z);}
 public Vec3 subtract(Vec3 v){return add(-v.x,-v.y,-v.z);} public Vec3 scale(double f){return new Vec3(x*f,y*f,z*f);}
 public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());} public Vec3 normalize(){double l=length();return l<1e-12?ZERO:scale(1/l);}
 public double distanceTo(Vec3 v){return subtract(v).length();} public double distanceToSqr(Vec3 v){return subtract(v).lengthSqr();} public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;}
 public String toString(){return x+","+y+","+z;}
}''',
'net/minecraft/util/Mth': 'public final class Mth {public static int clamp(int x,int a,int b){return Math.max(a,Math.min(b,x));} public static double clamp(double x,double a,double b){return Math.max(a,Math.min(b,x));}}',
'net/minecraft/util/RandomSource': '''public final class RandomSource {
 private java.util.Random random=new java.util.Random(987123); public double nextDouble(){return random.nextDouble();} public float nextFloat(){return random.nextFloat();} public void setSeed(long x){random.setSeed(x);}
}''',
'net/minecraft/nbt/Tag': 'public interface Tag {int TAG_COMPOUND=10;}',
'net/minecraft/nbt/ListTag': 'public class ListTag extends java.util.ArrayList<CompoundTag> implements Tag {public CompoundTag getCompound(int i){return get(i);}}',
'net/minecraft/nbt/CompoundTag': '''public class CompoundTag implements Tag {
 public final java.util.Map<String,Object> values=new java.util.HashMap<>();
 public void putInt(String k,int v){values.put(k,v);} public int getInt(String k){return ((Number)values.getOrDefault(k,0)).intValue();}
 public void putLong(String k,long v){values.put(k,v);} public long getLong(String k){return ((Number)values.getOrDefault(k,0L)).longValue();}
 public void putDouble(String k,double v){values.put(k,v);} public double getDouble(String k){return ((Number)values.getOrDefault(k,0.0)).doubleValue();}
 public void putBoolean(String k,boolean v){values.put(k,v);} public boolean getBoolean(String k){return Boolean.TRUE.equals(values.get(k));}
 public void putUUID(String k,java.util.UUID v){values.put(k,v);} public java.util.UUID getUUID(String k){return (java.util.UUID)values.get(k);} public boolean hasUUID(String k){return values.get(k) instanceof java.util.UUID;}
 public void putString(String k,String v){values.put(k,v);} public String getString(String k){return (String)values.getOrDefault(k,"");}
 public void put(String k,Tag v){values.put(k,v);} public ListTag getList(String k,int t){return values.get(k) instanceof ListTag l?l:new ListTag();}
 public boolean contains(String k){return values.containsKey(k);} public void remove(String k){values.remove(k);}
}''',
'net/minecraft/world/level/ChunkPos': 'public final class ChunkPos {public final int x,z; public ChunkPos(int x,int z){this.x=x;this.z=z;} public static long asLong(int x,int z){return ((long)z<<32)|(x&0xffffffffL);}}',
'net/minecraft/world/level/LevelAccessor': 'public interface LevelAccessor {}',
'net/minecraft/world/level/Level': '''public class Level implements LevelAccessor {
 public static final net.minecraft.resources.ResourceKey<Level> OVERWORLD=net.minecraft.resources.ResourceKey.create(null,new net.minecraft.resources.ResourceLocation("minecraft:overworld"));
 protected net.minecraft.resources.ResourceKey<Level> dimension; public boolean isClientSide; public Level(net.minecraft.resources.ResourceKey<Level> d){dimension=d;}
 public net.minecraft.resources.ResourceKey<Level> dimension(){return dimension;} public boolean isClientSide(){return isClientSide;}
}''',
'net/minecraft/world/level/saveddata/SavedData': 'public abstract class SavedData {public boolean dirty;public void setDirty(){dirty=true;}public abstract net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag);}',
'net/minecraft/world/level/storage/DimensionDataStorage': '''public final class DimensionDataStorage {
 public final java.util.Map<String,net.minecraft.world.level.saveddata.SavedData> values=new java.util.HashMap<>();
 public final java.util.Map<String,net.minecraft.nbt.CompoundTag> disk=new java.util.HashMap<>();
 @SuppressWarnings("unchecked") public <T extends net.minecraft.world.level.saveddata.SavedData> T computeIfAbsent(java.util.function.Function<net.minecraft.nbt.CompoundTag,T> loader,java.util.function.Supplier<T> factory,String key){return (T)values.computeIfAbsent(key,k->disk.containsKey(k)?loader.apply(disk.get(k)):factory.get());}
}''',
'net/minecraft/server/players/PlayerList': '''public final class PlayerList {public final java.util.Map<java.util.UUID,net.minecraft.server.level.ServerPlayer> players=new java.util.HashMap<>();public net.minecraft.server.level.ServerPlayer getPlayer(java.util.UUID id){return players.get(id);}}''',
'net/minecraft/server/MinecraftServer': '''public class MinecraftServer {
 public final java.util.Map<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>,net.minecraft.server.level.ServerLevel> levels=new java.util.HashMap<>();public boolean sameThread=true;
 public final net.minecraft.server.players.PlayerList players=new net.minecraft.server.players.PlayerList();
 public net.minecraft.server.level.ServerLevel overworld(){return levels.get(net.minecraft.world.level.Level.OVERWORLD);}
 public net.minecraft.server.level.ServerLevel getLevel(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> key){return levels.get(key);}
 public java.lang.Iterable<net.minecraft.server.level.ServerLevel> getAllLevels(){return levels.values();}public boolean isSameThread(){return sameThread;}public net.minecraft.server.players.PlayerList getPlayerList(){return players;}
}''',
'net/minecraft/server/level/ServerChunkCache': '''public final class ServerChunkCache {public boolean defaultLoaded=true;public final java.util.Set<Long> absent=new java.util.HashSet<>();public int reads;public Object getChunkNow(int x,int z){reads++;return defaultLoaded&&!absent.contains(net.minecraft.world.level.ChunkPos.asLong(x,z))?this:null;}}''',
'net/minecraft/world/level/border/WorldBorder': 'public class WorldBorder {public boolean allows=true;public boolean isWithinBounds(net.minecraft.core.BlockPos p){return allows;}}',
'net/minecraft/server/level/ServerLevel': '''public class ServerLevel extends net.minecraft.world.level.Level {
 public final net.minecraft.server.MinecraftServer server;public boolean live=true,accept=true,throwBefore=false,throwAfter=false,entitiesLoaded=true,ticking=true,cancelAfterJoin=false;public long time;public int addCalls;
 public final java.util.Map<java.util.UUID,net.minecraft.world.entity.Entity> entities=new java.util.HashMap<>();public final java.util.List<net.minecraft.world.entity.Entity> accepted=new java.util.ArrayList<>();public final java.util.List<Long> acceptedAt=new java.util.ArrayList<>();
 public java.util.function.Consumer<net.minecraft.world.entity.Entity> onAdd=e->{};
 public final java.util.Set<Long> notEntityLoaded=new java.util.HashSet<>();public final ServerChunkCache chunks=new ServerChunkCache();public final net.minecraft.world.level.border.WorldBorder border=new net.minecraft.world.level.border.WorldBorder();
 public final net.minecraft.util.RandomSource random=new net.minecraft.util.RandomSource(); public final net.minecraft.world.level.storage.DimensionDataStorage storage=new net.minecraft.world.level.storage.DimensionDataStorage();
 public ServerLevel(net.minecraft.server.MinecraftServer s,net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> d){super(d);server=s;s.levels.put(d,this);}
 public net.minecraft.server.MinecraftServer getServer(){return server;}public long getGameTime(){return time;}public net.minecraft.util.RandomSource getRandom(){return random;}
 public net.minecraft.world.level.storage.DimensionDataStorage getDataStorage(){return storage;}public ServerChunkCache getChunkSource(){return chunks;}public net.minecraft.world.level.border.WorldBorder getWorldBorder(){return border;}
 public boolean areEntitiesLoaded(long key){return entitiesLoaded&&!notEntityLoaded.contains(key);}public boolean isPositionEntityTicking(net.minecraft.core.BlockPos p){return ticking;}
 public net.minecraft.world.entity.Entity getEntity(java.util.UUID id){return entities.get(id);}
 public boolean addFreshEntity(net.minecraft.world.entity.Entity e){addCalls++;if(throwBefore)throw new IllegalStateException("test before insertion");if(!accept)return false;onAdd.accept(e);if(cancelAfterJoin)return false;entities.put(e.getUUID(),e);e.added=true;accepted.add(e);acceptedAt.add(time);if(throwAfter)throw new IllegalStateException("test after insertion");return true;}
}''',
'net/minecraft/world/entity/Entity': '''public class Entity {
 public enum RemovalReason {KILLED(true),DISCARDED(true),UNLOADED_TO_CHUNK(false),UNLOADED_WITH_PLAYER(false),CHANGED_DIMENSION(false);private final boolean destroy;RemovalReason(boolean x){destroy=x;}public boolean shouldDestroy(){return destroy;}}
 protected net.minecraft.world.level.Level level;protected java.util.UUID uuid=java.util.UUID.randomUUID();protected net.minecraft.world.phys.Vec3 position=net.minecraft.world.phys.Vec3.ZERO,velocity=net.minecraft.world.phys.Vec3.ZERO;protected RemovalReason removal;
 public final net.minecraft.nbt.CompoundTag persistent=new net.minecraft.nbt.CompoundTag();public boolean alive=true,noGravity,added;public int discardCalls;
 public Entity(net.minecraft.world.level.Level l){level=l;}public net.minecraft.world.level.Level level(){return level;}public void moveLevel(net.minecraft.world.level.Level l){level=l;}public java.util.UUID getUUID(){return uuid;}public void setUUID(java.util.UUID id){uuid=id;}
 public int getId(){return uuid.hashCode();}public net.minecraft.nbt.CompoundTag getPersistentData(){return persistent;}public void setPos(double x,double y,double z){position=new net.minecraft.world.phys.Vec3(x,y,z);}public net.minecraft.world.phys.Vec3 position(){return position;}
 public double getX(){return position.x;}public double getY(){return position.y;}public double getZ(){return position.z;}public net.minecraft.world.level.ChunkPos chunkPosition(){return new net.minecraft.world.level.ChunkPos((int)Math.floor(position.x)>>4,(int)Math.floor(position.z)>>4);}
 public boolean isAddedToWorld(){return added;}public boolean isRemoved(){return removal!=null;}public RemovalReason getRemovalReason(){return removal;}public void remove(RemovalReason r){removal=r;}public boolean isAlive(){return alive&&!isRemoved();}public void discard(){discardCalls++;remove(RemovalReason.DISCARDED);}
 public void setNoGravity(boolean b){noGravity=b;}public void setDeltaMovement(net.minecraft.world.phys.Vec3 v){velocity=v;}public net.minecraft.world.phys.Vec3 getDeltaMovement(){return velocity;}public void setYRot(float f){}public void setXRot(float f){}
}''',
'net/minecraft/world/entity/EntityType': '''public class EntityType<T extends Entity> {private final java.util.function.Function<net.minecraft.server.level.ServerLevel,T> create;public EntityType(java.util.function.Function<net.minecraft.server.level.ServerLevel,T> c){create=c;}public T create(net.minecraft.server.level.ServerLevel l){return create.apply(l);}}''',
'net/minecraft/world/entity/projectile/Projectile': 'public class Projectile extends net.minecraft.world.entity.Entity {public net.minecraft.world.entity.Entity owner;public Projectile(net.minecraft.world.level.Level l){super(l);}public void setOwner(net.minecraft.world.entity.Entity e){owner=e;}}',
'net/minecraft/world/entity/projectile/AbstractArrow': '''public class AbstractArrow extends Projectile {public enum Pickup{DISALLOWED}public Pickup pickup;public AbstractArrow(net.minecraft.world.level.Level l){super(l);}public void shoot(double x,double y,double z,float s,float spread){setDeltaMovement(new net.minecraft.world.phys.Vec3(x*s,y*s,z*s));}public void setSilent(boolean x){}public void setBaseDamage(double d){}}''',
'net/minecraft/world/entity/player/Inventory': 'public class Inventory {public int balance=100;}',
'net/minecraft/server/level/ServerPlayer': '''public class ServerPlayer extends net.minecraft.world.entity.Entity {public final net.minecraft.world.entity.player.Inventory inventory=new net.minecraft.world.entity.player.Inventory();public java.util.List<String> messages=new java.util.ArrayList<>();public boolean spectator;public ServerPlayer(ServerLevel l){super(l);l.server.players.players.put(getUUID(),this);}public ServerLevel serverLevel(){return (ServerLevel)level();}public net.minecraft.world.entity.player.Inventory getInventory(){return inventory;}public boolean isSpectator(){return spectator;}public void displayClientMessage(net.minecraft.network.chat.Component c,boolean bar){messages.add(c.text());}}''',
'net/minecraft/network/chat/Component': 'public record Component(String text){public static Component literal(String s){return new Component(s);}}',
'net/minecraft/world/item/Item': 'public class Item {}',
'net/minecraft/world/item/ItemStack': '''public class ItemStack {public static final ItemStack EMPTY=new ItemStack(null);public final Item item;public final net.minecraft.nbt.CompoundTag nbt=new net.minecraft.nbt.CompoundTag();public ItemStack(Item i){item=i;}public boolean isEmpty(){return item==null;}public net.minecraft.nbt.CompoundTag getOrCreateTag(){return nbt;}}''',
'net/minecraftforge/registries/ForgeRegistries': '''public final class ForgeRegistries {
 public static class Registry<T>{public final java.util.Map<net.minecraft.resources.ResourceLocation,T> values=new java.util.HashMap<>();public T getValue(net.minecraft.resources.ResourceLocation r){return values.get(r);}}
 public static final Registry<net.minecraft.world.entity.EntityType<?>> ENTITY_TYPES=new Registry<>();public static final Registry<net.minecraft.world.item.Item> ITEMS=new Registry<>();
}''',
'rbasamoyai/createbigcannons/munitions/big_cannon/FuzedBigCannonProjectile': '''public class FuzedBigCannonProjectile extends net.minecraft.world.entity.projectile.Projectile {public net.minecraft.world.item.ItemStack fuze;public float charge;public net.minecraft.world.phys.Vec3 orientation;public FuzedBigCannonProjectile(net.minecraft.world.level.Level l){super(l);}public void setFuze(net.minecraft.world.item.ItemStack f){fuze=f;}public void setOrientation(net.minecraft.world.phys.Vec3 v){orientation=v;}public void setChargePower(float p){charge=p;}}''',
'net/minecraftforge/eventbus/api/EventPriority': 'public enum EventPriority {HIGHEST,HIGH,NORMAL,LOW,LOWEST,MONITOR}',
'net/minecraftforge/eventbus/api/SubscribeEvent': 'public @interface SubscribeEvent {EventPriority priority() default EventPriority.NORMAL;}',
'net/minecraftforge/fml/common/Mod': 'public @interface Mod {public @interface EventBusSubscriber {String modid();Bus bus() default Bus.FORGE;enum Bus{FORGE}}}',
'net/minecraftforge/event/TickEvent': 'public class TickEvent {public enum Phase{START,END}public static final class ServerTickEvent {public final Phase phase;private final net.minecraft.server.MinecraftServer server;public ServerTickEvent(Phase p,net.minecraft.server.MinecraftServer s){phase=p;server=s;}public net.minecraft.server.MinecraftServer getServer(){return server;}}}',
'net/minecraftforge/event/entity/EntityJoinLevelEvent': 'public record EntityJoinLevelEvent(net.minecraft.world.entity.Entity entity,net.minecraft.world.level.Level level){public net.minecraft.world.entity.Entity getEntity(){return entity;}public net.minecraft.world.level.Level getLevel(){return level;}}',
'net/minecraftforge/event/entity/EntityLeaveLevelEvent': 'public record EntityLeaveLevelEvent(net.minecraft.world.entity.Entity entity,net.minecraft.world.level.Level level){public net.minecraft.world.entity.Entity getEntity(){return entity;}public net.minecraft.world.level.Level getLevel(){return level;}}',
'net/minecraftforge/event/level/LevelEvent': 'public class LevelEvent {public static final class Unload {private final net.minecraft.world.level.Level l;public Unload(net.minecraft.world.level.Level l){this.l=l;}public net.minecraft.world.level.Level getLevel(){return l;}}}',
'net/minecraftforge/event/entity/player/PlayerEvent': 'public class PlayerEvent {public static final class PlayerLoggedOutEvent {private final net.minecraft.world.entity.Entity e;public PlayerLoggedOutEvent(net.minecraft.world.entity.Entity e){this.e=e;}public net.minecraft.world.entity.Entity getEntity(){return e;}}}',
'net/minecraft/world/level/Explosion': 'public class Explosion {public net.minecraft.world.entity.Entity getExploder(){return null;}public net.minecraft.world.phys.Vec3 getPosition(){return net.minecraft.world.phys.Vec3.ZERO;}}',
'net/minecraftforge/event/level/ExplosionEvent': 'public class ExplosionEvent {public static class Detonate {public net.minecraft.world.level.Level getLevel(){return null;}public net.minecraft.world.level.Explosion getExplosion(){return new net.minecraft.world.level.Explosion();}public java.util.List<net.minecraft.core.BlockPos> getAffectedBlocks(){return new java.util.ArrayList<>();}}}',
'net/minecraftforge/event/server/ServerStartedEvent': 'public record ServerStartedEvent(net.minecraft.server.MinecraftServer server){public net.minecraft.server.MinecraftServer getServer(){return server;}}',
'net/minecraftforge/server/ServerLifecycleHooks': 'public final class ServerLifecycleHooks {public static net.minecraft.server.MinecraftServer current;public static net.minecraft.server.MinecraftServer getCurrentServer(){return current;}}',
'com/yourname/radaraddon/RadarAddonMod': '''public final class RadarAddonMod {public static final String MOD_ID="radaraddon";public static final Logger LOGGER=new Logger();public static class Logger{public int errors;public void info(String x,Object...o){}public void warn(String x,Object...o){}public void error(String x,Object...o){errors++;}}public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<?>> NAVAL_HE_SHELL_ENTITY=()->new net.minecraft.world.entity.EntityType<>(net.minecraft.world.entity.Entity::new);}''',
'com/yourname/radaraddon/BreadMissileVsSafety': 'public final class BreadMissileVsSafety {public static boolean fail;public static void rememberLaunchContext(net.minecraft.world.entity.Entity e){if(fail)throw new IllegalStateException("test launch hook");}public static void alignLookToDir(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 v,boolean b){}}',
'com/yourname/radaraddon/WeaponFlightChunkSupport': 'public final class WeaponFlightChunkSupport {public static int pulses;public static void pulse(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e){pulses++;}}',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper': 'public final class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return l!=null&&l.live;}}',
'com/yourname/radaraddon/bread/cannon/FarRocketOps': 'public final class FarRocketOps {public static void lockBallistic(net.minecraft.world.entity.Entity e){}}',
'com/yourname/radaraddon/eo/OpticalWeaponService': 'public final class OpticalWeaponService {public static boolean defaultAgmBeforeSpawn(net.minecraft.world.entity.Entity e,Object x){return true;}}',
'com/yourname/radaraddon/item/LaserPointerOps': 'public final class LaserPointerOps {public static final String NBT_LAUNCH_IFF="test_iff";public static Object held(net.minecraft.server.level.ServerPlayer p){return null;}public static boolean isOn(Object x){return false;}}',
'com/yourname/radaraddon/network/MiluHoldSnapPacket': 'public final class MiluHoldSnapPacket {public static final byte HOLD=1,HOT=2,IDLE=0;public final byte state;public MiluHoldSnapPacket(byte s){state=s;}}',
'com/yourname/radaraddon/network/MiluStrikePacket': 'public final class MiluStrikePacket {public net.minecraft.core.BlockPos radio=new net.minecraft.core.BlockPos(1,64,1);public byte ammo=40,kind=4,scatter=4;public int volleys=1;public boolean grief=true;}',
'com/yourname/radaraddon/network/NetworkGuards': 'public final class NetworkGuards {public static boolean isFiniteVec(double x,double y,double z){return Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z);}public static boolean isFiniteVec(net.minecraft.world.phys.Vec3 v){return v!=null&&isFiniteVec(v.x,v.y,v.z);}}',
'com/yourname/radaraddon/network/RadarAddonNetwork': 'public final class RadarAddonNetwork {public static int sent;public static void sendToClient(net.minecraft.server.level.ServerPlayer p,Object o){sent++;}}',
'com/yourname/radaraddon/shipyard/ChequeCurrency': '''public final class ChequeCurrency {public static int charges,refunds;public static boolean itemsPresent(){return true;}public static int balanceInInventory(net.minecraft.world.entity.player.Inventory i){return i.balance;}public static boolean tryTake(net.minecraft.server.level.ServerPlayer p,int n){if(p.inventory.balance<n)return false;p.inventory.balance-=n;charges+=n;return true;}public static void giveChequePoints(net.minecraft.server.level.ServerPlayer p,int n){refunds+=n;p.inventory.balance+=n;}}''',
'com/yourname/radaraddon/radionet/MiluNoGrief': 'public final class MiluNoGrief {public static final String NBT_NOGRIEF="test_no_grief";public static boolean tagged(net.minecraft.world.entity.Entity e){return e!=null&&e.getPersistentData().getBoolean(NBT_NOGRIEF);}public static boolean taggedNear(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 v){return false;}}',
'com/yourname/radaraddon/radionet/MiluStrikeVolleyAudio': 'public final class MiluStrikeVolleyAudio {public static int played;public static Object soundFor(byte k,byte a){return new Object();}public static void playFar(net.minecraft.server.level.ServerLevel l,MiluStrikeJob j,net.minecraft.world.phys.Vec3 v){played++;}}',
'com/yourname/radaraddon/radionet/RadioServerConfig': 'public final class RadioServerConfig {public static boolean grief=true;public static boolean miluAllowGrief(){return grief;}}',
'com/yourname/radaraddon/radionet/RadioStationSnap': 'public final class RadioStationSnap {public int iff=7;public net.minecraft.core.BlockPos pos=new net.minecraft.core.BlockPos(1,64,1);}',
'com/yourname/radaraddon/radionet/RadioNetOps': 'public final class RadioNetOps {public static RadioStationSnap findNear(net.minecraft.server.level.ServerPlayer p){return new RadioStationSnap();}public static boolean nearRadio(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos b){return true;}}',
'com/yourname/radaraddon/radionet/RadioNetIndex': 'public final class RadioNetIndex {public static RadioStationSnap get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos b){return new RadioStationSnap();}}',
'com/yourname/radaraddon/radionet/RadioNetRules': 'public final class RadioNetRules {public static void forget(java.util.UUID id){}}',
'com/yourname/radaraddon/campaign/soldier/SoldierBody': 'public interface SoldierBody {}',
'com/yourname/radaraddon/campaign/soldier/SiegeSoldier': 'public class SiegeSoldier extends net.minecraft.world.entity.Entity implements SoldierBody {public int townId,squadId;public String name="";public boolean wanted=true;public SiegeSoldier(net.minecraft.server.level.ServerLevel l,int t,int s){super(l);townId=t;squadId=s;}public int town(){return townId;}public int squad(){return squadId;}public long stamp(){return -870000L-townId;}}',
'com/yourname/radaraddon/campaign/soldier/SiegeInfantry': '''public final class SiegeInfantry {public static final java.util.Map<Integer,SoldierSquad> squads=new java.util.HashMap<>();public static final java.util.Map<Integer,java.util.Set<SiegeSoldier>> members=new java.util.HashMap<>();public static int sightings,visits;
 public static SoldierSquad squad(SiegeSoldier s){return squads.get(s.squad());}public static java.util.Collection<SiegeSoldier> of(int t){return members.getOrDefault(t,java.util.Set.of());}public static boolean wanted(net.minecraft.server.level.ServerLevel l,SiegeSoldier s){return s.wanted;}
 public static double[] aside(SiegeSoldier s){return null;}public static net.minecraft.world.phys.Vec3 searchSpot(SiegeSoldier s,long now){return null;}public static void visited(SiegeSoldier s){visits++;}public static SoldierSearch searchOf(int t){return null;}public static boolean relocate(net.minecraft.server.level.ServerLevel l,SiegeSoldier s){return false;}public static void sighted(SiegeSoldier s,double x,double z,long now){sightings++;}
}''',
'com/yourname/radaraddon/campaign/soldier/SoldierSearch': 'public final class SoldierSearch {}',
'com/yourname/radaraddon/campaign/soldier/SoldierGroup': '''public interface SoldierGroup {SoldierSquad squad(SoldierBody b);java.util.Collection<? extends SoldierBody> mates(SoldierBody b);double[] aside(SoldierBody b);net.minecraft.world.phys.Vec3 searchSpot(SoldierBody b,long n);void visited(SoldierBody b);SoldierSearch searchOf(SoldierBody b);boolean relocate(net.minecraft.server.level.ServerLevel l,SoldierBody b);void sighted(SoldierBody b,net.minecraft.world.phys.Vec3 aim,java.util.UUID person,long ship,net.minecraft.server.level.ServerLevel l,long now);boolean friendInLine(SoldierBody b,net.minecraft.world.phys.Vec3 eye,net.minecraft.world.phys.Vec3 aim);double referenceDistance(SoldierBody b,net.minecraft.server.level.ServerLevel l);}''',
'com/yourname/radaraddon/campaign/soldier/SoldierPlayers': 'public final class SoldierPlayers {public static java.util.List<net.minecraft.server.level.ServerPlayer> of(net.minecraft.server.level.ServerLevel l){return new java.util.ArrayList<>(l.server.players.players.values());}public static net.minecraft.world.phys.Vec3 at(net.minecraft.server.level.ServerLevel l,net.minecraft.server.level.ServerPlayer p){return p.position();}}',
'com/yourname/radaraddon/campaign/siege/SiegeSightings': 'public final class SiegeSightings {public static final int PERSON=1,HULL=2,SOLDIER=3;public static int reports;public static void report(int town,int type,long id,double x,double y,double z,long time,int via){reports++;}}',
'com/yourname/radaraddon/campaign/soldier/SoldierShout': 'public final class SoldierShout {public static final int URGENT_GAP=100;public static long[] fresh(){return new long[5];}public static boolean allow(long a,long[] b,long c,int d){return true;}public static long record(long a,long[] b,long c,int d){return c;}}',
'com/yourname/radaraddon/campaign/soldier/SoldierDuck': 'public final class SoldierDuck {public int serial;}',
'com/yourname/radaraddon/campaign/soldier/SoldierClaims': 'public final class SoldierClaims {}',
'com/yourname/radaraddon/campaign/soldier/SoldierThreats': 'public final class SoldierThreats {public static final double SPREAD=3;}',
'com/yourname/radaraddon/campaign/soldier/SoldierPatrol': 'public final class SoldierPatrol {public static final int GIVE_UP=300;public static boolean arrived(double x,double z,double[] xs,double[] zs){return false;}}',
'com/yourname/radaraddon/campaign/soldier/SoldierRetreat': 'public final class SoldierRetreat {public static final int MAX_RUN=300,HOLD=100;public static boolean over(long t,double d){return t>=MAX_RUN;}}',
'com/yourname/radaraddon/campaign/soldier/SoldierSmoke': 'public final class SoldierSmoke {public static final int THROW_TIMEOUT=40,RELEASE=10;}',
}

_BREAD_NAMES='MORTARTANSHE MORTARFIRETANSHE MORTARGASTANSHE MORTARSMOKETANSHE MORTARAIRBURSTTANSHE MORTARLASERGUIDEDTANSHE LITTLEBOMB BOMBTANSHE MEDIUM_BOMBTANSHE FIRE_BOMBTANSHE CLUSTERBOMBTANSHE JDAM_1TANSHE JDAM_2_TANSHE GLIDEBOMBTANSHE EARTHPENETRATORBOMBTANSHE HIGHRESISTANCEBOMBTANSHE MISSILETANSHE MISSILE_2TANSHE AGM_1TANSHE AGM_2TANSHE AGM_3TANSHE AGM_4TANSHE CRUISEMISSILETANSHE GROUNDMISSILETANSHE FARROCKETEXPLOSIONTANSHE FARROCKETFIRETANSHE FARROCKETWPTANSHE FARROCKETCLUSTERTANSHE FARROCKETLASERGUIDEDTANSHE'.split()
SOURCES['com/yourname/radaraddon/bread/init/MianbaosModernwarfareModEntities']='public final class MianbaosModernwarfareModEntities {'+''.join('public static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<?>> '+n+'=()->new net.minecraft.world.entity.EntityType<>(net.minecraft.world.entity.Entity::new);' for n in _BREAD_NAMES)+'}'

def write(root):
    result=[]
    for name,body in SOURCES.items():
        p=Path(root)/(name+'.java');p.parent.mkdir(parents=True,exist_ok=True)
        p.write_text('package '+name.rsplit('/',1)[0].replace('/','.')+';\n'+body+'\n')
        result.append(p)
    return result
