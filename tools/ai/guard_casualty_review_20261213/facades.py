"""Explicit runtime boundaries for the real casualty mixin callbacks and native settlement helper.

Minecraft NBT, MobEffect/Instance and Mixin CallbackInfo/annotations are real dependency classes.
No Mixin transformer is installed: NativeDeathChecks invokes actual callback methods itself.
"""


def sources():
    result = {}

    def put(name, body):
        result[name.replace('.', '/') + '.java'] = 'package ' + name.rpartition('.')[0] + ';\n' + body

    put('net.minecraft.server.MinecraftServer', 'public class MinecraftServer {public boolean sameThread=true;public boolean isSameThread(){return sameThread;}}')
    put('net.minecraft.world.level.Level', 'public class Level {public boolean isClientSide;}')
    put('net.minecraft.server.level.ServerLevel', '''public class ServerLevel extends net.minecraft.world.level.Level {
      public final net.minecraft.server.MinecraftServer server=new net.minecraft.server.MinecraftServer();public boolean live=true;
      public net.minecraft.server.MinecraftServer getServer(){return server;}}''')
    put('net.minecraft.server.level.ServerPlayer', '''public class ServerPlayer {
      public final java.util.List<net.minecraft.world.effect.MobEffectInstance> effects=new java.util.ArrayList<>();
      public boolean addEffect(net.minecraft.world.effect.MobEffectInstance effect){effects.add(effect);return true;}}''')
    put('org.valkyrienskies.core.api.ships.ServerShip', 'public interface ServerShip {}')
    put('org.valkyrienskies.core.api.ships.LoadedServerShip', 'public interface LoadedServerShip extends ServerShip {}')
    put('com.yourname.radaraddon.RadarAddonMod', '''public class RadarAddonMod {
      public static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger("native-death-check");}''')
    put('com.yourname.radaraddon.vs2.VsPhysics', '''public class VsPhysics {public static boolean isLiveLevel(net.minecraft.world.level.Level l){
      return l instanceof net.minecraft.server.level.ServerLevel s&&s.live&&!s.isClientSide;}}''')
    put('net.minecraftforge.fml.ModContainer', 'public class ModContainer {public Object getMod(){return null;}}')
    put('net.minecraftforge.fml.ModList', '''public class ModList {public static ModList get(){return new ModList();}
      public java.util.Optional<ModContainer> getModContainerById(String id){return java.util.Optional.empty();}}''')
    put('com.verr1.taov.foundation.data.battles.AIDestroyType', 'public enum AIDestroyType {NO_MASS,OUT_OF_RANGE,TIME_OUT}')
    put('com.verr1.taov.foundation.data.battles.AIVehicleBlackboard', 'public class AIVehicleBlackboard {public boolean dropLoots=true;}')
    put('com.verr1.taov.util.TaovAISpawningUtils', 'public class TaovAISpawningUtils {public static final Object AI_INFO=new Object();}')
    put('com.verr1.taov.index.TaovEffects', '''public class TaovEffects {
      public static final EffectRef SHIP_PROTECTION_EFFECT=new EffectRef();
      public static class EffectRef {private final net.minecraft.world.effect.MobEffect effect=new net.minecraft.world.effect.MobEffect(net.minecraft.world.effect.MobEffectCategory.BENEFICIAL,0){};
      public net.minecraft.world.effect.MobEffect get(){return effect;}}}''')
    put('com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties', '''public class GroundGuardCasualties {
      public static final String DEAD="GuardCatastrophic";
      public interface State {boolean guard();double mass();boolean dead();void die();}
      public static void managerTick(Object value,double initial,double deadline){if(value instanceof State s&&s.guard()&&s.mass()<=initial*deadline)s.die();}
      public static void managerCrash(Object value){if(value instanceof State s&&s.guard())s.die();}
      public static boolean replacesExplosion(Object value){return value instanceof State s&&s.dead();}}''')
    put('com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity', '''public class AIManagerBlockEntity {
      public net.minecraft.server.level.ServerLevel level=new net.minecraft.server.level.ServerLevel();public boolean removed;
      public net.minecraft.nbt.CompoundTag tag=new net.minecraft.nbt.CompoundTag();public boolean generate=true,protect=true,networkPresent=true;
      public int lootCount=2,duration=200,notifications,loots,changed;public static int passengerReleases;
      public Runnable notificationCallback;public boolean failNotify;public com.verr1.taov.foundation.data.battles.AIDestroyType notified;
      public com.verr1.taov.foundation.data.battles.AIVehicleBlackboard suppliedLootBoard;
      public com.verr1.taov.foundation.data.battles.AIVehicleBlackboard board=new com.verr1.taov.foundation.data.battles.AIVehicleBlackboard();
      public final java.util.List<net.minecraft.server.level.ServerPlayer> players=new java.util.ArrayList<>();
      public final org.valkyrienskies.core.api.ships.LoadedServerShip ship=new org.valkyrienskies.core.api.ships.LoadedServerShip(){};
      public boolean isRemoved(){return removed;}public net.minecraft.world.level.Level getLevel(){return level;}
      public net.minecraft.nbt.CompoundTag getPersistentData(){return tag;}public void setChanged(){changed++;}public long getShipOrGroundID(){return 42;}
      public java.util.Optional<Network> aiNetwork(){return networkPresent?java.util.Optional.of(new Network()):java.util.Optional.empty();}
      public class Network {public Data getAttachedData(){return new Data();}}public class Data {public com.verr1.taov.foundation.data.battles.AIVehicleBlackboard get(Object key){return board;}}
      public org.valkyrienskies.core.api.ships.LoadedServerShip getLoadedServerShip(){return ship;}
      public static void clearPlayerOn(org.valkyrienskies.core.api.ships.ServerShip s,net.minecraft.server.level.ServerLevel l){passengerReleases++;}
      public void sendDestructionMessage(com.verr1.taov.foundation.data.battles.AIDestroyType type){notifications++;notified=type;if(notificationCallback!=null)notificationCallback.run();if(failNotify)throw new IllegalStateException("fixture notification failure");}
      public boolean shouldGenerateLoot(){return generate;}public int lootNums(){return lootCount;}
      public void generateLoots(com.verr1.taov.foundation.data.battles.AIVehicleBlackboard b){loots++;suppliedLootBoard=b;}
      public boolean shouldAddProtection(){return protect;}public int protectionDuration(){return duration;}
      public java.util.List<net.minecraft.server.level.ServerPlayer> getPlayersAround(){return players;}}''')
    return result
