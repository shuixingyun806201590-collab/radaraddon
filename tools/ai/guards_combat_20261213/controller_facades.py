"""Explicit engine, target-feed and native-weapon boundaries; actual controller/core/gate are never replaced."""
FACADES={}
def add(name,body):
    path=name.replace('.','/')+'.java';FACADES[path]='package '+name.rsplit('.',1)[0]+';\n'+body+'\n'
N='net.minecraft.'; G='com.yourname.radaraddon.ai.ground.'
add(N+'nbt.CompoundTag','''public class CompoundTag {public final java.util.Map<String,Object> values=new java.util.HashMap<>();
 public long getLong(String k){return values.get(k) instanceof Number n?n.longValue():0;}public void putLong(String k,long v){values.put(k,v);}public int getInt(String k){return (int)getLong(k);}public void putInt(String k,int v){putLong(k,v);}
 public boolean hasUUID(String k){return values.get(k) instanceof java.util.UUID;}public boolean contains(String k){return values.containsKey(k);}public void remove(String k){values.remove(k);}public boolean getBoolean(String k){return Boolean.TRUE.equals(values.get(k));}public void putBoolean(String k,boolean b){values.put(k,b);}
 public String getString(String k){return values.get(k) instanceof String s?s:"";}public void putString(String k,String s){values.put(k,s);}public void put(String k,CompoundTag t){values.put(k,t.copy());}public CompoundTag getCompound(String k){return values.get(k) instanceof CompoundTag t?t:new CompoundTag();}
 public CompoundTag copy(){var r=new CompoundTag();for(var e:values.entrySet())r.values.put(e.getKey(),e.getValue() instanceof CompoundTag t?t.copy():e.getValue());return r;}
}''')
add(N+'core.BlockPos','public record BlockPos(int x,int y,int z){public BlockPos immutable(){return this;}public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}}')
add(N+'core.Direction','public enum Direction {NORTH,WEST}')
add(N+'world.level.block.HorizontalDirectionalBlock','public class HorizontalDirectionalBlock {public static final Object FACING=new Object();}')
add(N+'world.level.block.state.BlockState','public class BlockState {public boolean hasProperty(Object p){return true;}public net.minecraft.core.Direction getValue(Object p){return net.minecraft.core.Direction.WEST;}}')
add(N+'world.level.Level','public class Level {public boolean isClientSide;}')
add(N+'server.MinecraftServer','public class MinecraftServer {public boolean sameThread=true;public boolean isSameThread(){return sameThread;}}')
add(N+'server.level.ServerLevel','''public class ServerLevel extends net.minecraft.world.level.Level {public final net.minecraft.server.MinecraftServer server=new net.minecraft.server.MinecraftServer();public long time;public boolean live=true,loaded=true,visible=true;public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> blocks=new java.util.LinkedHashMap<>();public net.minecraft.world.phys.Vec3 center=net.minecraft.world.phys.Vec3.ZERO;public net.minecraft.server.MinecraftServer getServer(){return server;}public long getGameTime(){return time;}}''')
add(N+'world.level.block.entity.BlockEntity','''public class BlockEntity {public net.minecraft.world.level.Level level;protected net.minecraft.core.BlockPos worldPosition;private final net.minecraft.world.level.block.state.BlockState state;private boolean removed;public long ship=42;public int changes;private net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();
 public BlockEntity(Object type,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){worldPosition=p;state=s;}public net.minecraft.world.level.Level getLevel(){return level;}public net.minecraft.core.BlockPos getBlockPos(){return worldPosition;}public net.minecraft.world.level.block.state.BlockState getBlockState(){return state;}public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}public void setChanged(){changes++;}public boolean isRemoved(){return removed;}
 public void load(net.minecraft.nbt.CompoundTag t){data=t.getCompound("ForgeData").copy();}protected void saveAdditional(net.minecraft.nbt.CompoundTag t){t.put("ForgeData",data);}public net.minecraft.nbt.CompoundTag saveWithoutMetadata(){var t=new net.minecraft.nbt.CompoundTag();saveAdditional(t);return t;}public void onLoad(){}public void setRemoved(){removed=true;}public void onChunkUnloaded(){}
}''')
add('com.yourname.radaraddon.RadarAddonMod','public class RadarAddonMod {public static final String MOD_ID="radaraddon";}')
add('com.yourname.radaraddon.vs2.VsPhysics','''public class VsPhysics {
 public static boolean isLiveLevel(net.minecraft.world.level.Level l){return l instanceof net.minecraft.server.level.ServerLevel s&&s.live;}public static Object shipAt(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){if(!(l instanceof net.minecraft.server.level.ServerLevel s)||!s.loaded)return null;var b=s.blocks.get(p);return b==null?null:b.ship;}
 public static long shipId(Object s){return s==null?0:(Long)s;}public static Object loadedShipById(net.minecraft.server.level.ServerLevel l,long id){return l.loaded&&id>0?id:null;}public static net.minecraft.world.level.Level shipLevel(net.minecraft.world.level.Level l,Object s){return l;}
 public static net.minecraft.world.phys.Vec3 worldPos(Object s){return net.minecraft.world.phys.Vec3.ZERO;}public static net.minecraft.world.phys.AABB worldBounds(Object s){return null;}
}''')
add('com.yourname.radaraddon.world.ExistingBlockEntities','''public class ExistingBlockEntities {public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return l instanceof net.minecraft.server.level.ServerLevel s?s.blocks.get(p):null;}}''')
add('com.yourname.radaraddon.crew.CrewShipScan','''public class CrewShipScan {public static void forEach(net.minecraft.server.level.ServerLevel l,Object ship,java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> c){for(var b:l.blocks.values())if(b.ship==(Long)ship)c.accept(b);}}''')
add('com.yourname.radaraddon.arena.TaovAiBridge','public class TaovAiBridge {public static boolean inPool;public static boolean pooled(long id){return inPool;}}')
add(G+'GroundPilots','''public class GroundPilots {public static int ticks,broken,unloaded;public static void coreTick(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.core.Direction d,String s){ticks++;}public static void coreBroken(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.core.Direction d){broken++;}public static void coreUnloaded(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){unloaded++;}}''')
add(G+'core.GroundCores','public class GroundCores {public static void loaded(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){}public static void removed(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){}}')
add(G+'core.GroundCoreRegistry','public class GroundCoreRegistry {public static java.util.function.Supplier<Object> CORE_BE=()->null;}')
add(G+'ifv.GroundIfvCombat','public class GroundIfvCombat {public static void coreRemoved(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){}public static void coreTick(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,String s){}}')
add(G+'body.GroundTankSpawner','public class GroundTankSpawner {public static boolean building;public static boolean building(net.minecraft.server.level.ServerLevel l,long id){return building;}}')
add(G+'GroundTacSight','public class GroundTacSight {public static GroundTacSight of(net.minecraft.server.level.ServerLevel l){return new GroundTacSight();}public void own(long id,net.minecraft.world.phys.AABB box){}}')
add(G+'GroundOpticalSight','public class GroundOpticalSight {final net.minecraft.server.level.ServerLevel level;public GroundOpticalSight(net.minecraft.server.level.ServerLevel l,GroundTacSight t){level=l;}public boolean rayClear(double a,double b,double c,double d,double e,double f){return level.visible;}}')
add(G+'ifv.GroundIfvTargets','''public class GroundIfvTargets {public static final java.util.List<GroundIfvTarget> feed=new java.util.ArrayList<>();public static boolean friendly,valid=true;public static int gathers,refreshes;
 public static final int MAX_CANDIDATES=32; public static int gatherNearest(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 p,double range,GroundIfvTarget[] out){gathers++;int n=Math.min(feed.size(),out.length);for(int i=0;i<n;i++)out[i]=feed.get(i);return n;}
 public static GroundIfvTarget refresh(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3 p,double range,GroundIfvTarget t){refreshes++;return valid&&feed.contains(t)?t:null;}
 public static boolean friendlyInPath(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.phys.Vec3[] path,GroundIfvTarget t){return friendly;}
}''')
add('com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity','public class BreadApsBlockEntity {}')
add(G+'secondary.GroundGuardDevices','''public class GroundGuardDevices {public static int defenses,attacks,authorized,releases;public static String lastTarget;private final net.minecraft.world.level.block.entity.BlockEntity core;
 public GroundGuardDevices(long id,net.minecraft.world.level.block.entity.BlockEntity c){core=c;if(!c.getPersistentData().contains("GuardApsRemaining"))c.getPersistentData().putInt("GuardApsRemaining",4);}
 public void defend(net.minecraft.server.level.ServerLevel l,long now){defenses++;}public void attack(net.minecraft.server.level.ServerLevel l,long now,net.minecraft.world.phys.Vec3 p,com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget t,boolean can){attacks++;lastTarget=t==null?null:t.key();if(can&&t!=null)authorized++;}
 public int apsRemaining(){return core.getPersistentData().getInt("GuardApsRemaining");}public void capApsRemaining(int n){core.getPersistentData().putInt("GuardApsRemaining",Math.min(apsRemaining(),Math.max(0,n)));}public void apsRoundSpent(net.minecraft.server.level.ServerLevel l,com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity b){capApsRemaining(apsRemaining()-1);}public void release(net.minecraft.server.level.ServerLevel l,long now){releases++;}public int shots(){return authorized;}
}''')
add(G+'guards.NativeGunBoundary','''public class NativeGunBoundary implements GroundGuardGun {public static boolean found=true,manual,solved=true,ready=true,lane=true;public static String unsolvable="";public static int fires,aims,idles,releases,finds;public static String lastTarget;private boolean solution;
 public boolean available(){return found;}public boolean manual(){return manual;}public void aim(com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget t){aims++;lastTarget=t.key();solution=solved&&!t.key().equals(unsolvable);}public void idle(){idles++;}public net.minecraft.world.phys.Vec3 muzzle(){return new net.minecraft.world.phys.Vec3(0,2,0);}public net.minecraft.world.phys.Vec3[] path(){return lane?new net.minecraft.world.phys.Vec3[]{muzzle(),new net.minecraft.world.phys.Vec3(0,2,50)}:null;}public boolean hasSolution(){return solution;}public boolean ready(){return ready&&!manual;}public boolean fire(){fires++;return true;}public void release(){releases++;}public String status(){return "native ready";}
}''')
add(G+'guards.GroundGuardCannon','''final class GroundGuardCannon extends NativeGunBoundary {static GroundGuardCannon find(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.level.block.entity.BlockEntity c){finds++;return found?new GroundGuardCannon():null;}}''')
add(G+'guards.GroundGuardHeavyGun','''final class GroundGuardHeavyGun extends NativeGunBoundary {static GroundGuardHeavyGun find(net.minecraft.server.level.ServerLevel l,long id){finds++;return found?new GroundGuardHeavyGun():null;}}''')
add('net.minecraftforge.event.TickEvent','public class TickEvent {public enum Phase {START,END}public static class ServerTickEvent {public Phase phase;public ServerTickEvent(Phase p){phase=p;}}}')
add('net.minecraftforge.event.level.LevelEvent','public class LevelEvent {public static class Unload {final Object level;public Unload(Object l){level=l;}public Object getLevel(){return level;}}}')
add('net.minecraftforge.event.server.ServerStoppedEvent','public class ServerStoppedEvent {}')
add('net.minecraftforge.eventbus.api.SubscribeEvent','public @interface SubscribeEvent {}')
add('net.minecraftforge.fml.common.Mod','public @interface Mod {public @interface EventBusSubscriber {String modid();Bus bus();public enum Bus {FORGE}}}')
# New terminal-damage module has its own real-core integration suite; ordinary targeting cases use a healthy vehicle.
add(G+'guards.GroundGuardCasualties','''public final class GroundGuardCasualties {
 public static boolean tick(net.minecraft.server.level.ServerLevel l,com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity c,String model){return true;}
 public static void coreUnloaded(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){}
}''')

add('com.yourname.radaraddon.campaign.FriendlyArmor','''public final class FriendlyArmor {
 public static boolean ready(net.minecraft.server.level.ServerLevel l,long id,com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity c){return !c.getPersistentData().getBoolean("SupportCease");}
}''')
