"""Explicit deterministic engine boundaries; these are not a running Minecraft server."""
FACADES = {
'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
public static final Vec3 ZERO=new Vec3(0,0,0);public double distanceToSqr(Vec3 p){return (x-p.x)*(x-p.x)+(y-p.y)*(y-p.y)+(z-p.z)*(z-p.z);}
public double lengthSqr(){return distanceToSqr(ZERO);}public Vec3 normalize(){return scale(1/Math.sqrt(lengthSqr()));}
public Vec3 scale(double n){return new Vec3(x*n,y*n,z*n);}public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
}''',
'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;
public class AABB {private final Vec3 center;public AABB(Vec3 a,Vec3 b){center=a;}public AABB inflate(double d){return this;}
public Vec3 getCenter(){return center;}public double distanceToSqr(Vec3 p){return center.distanceToSqr(p);}}''',
'net/minecraft/core/BlockPos.java': '''package net.minecraft.core; import net.minecraft.world.phys.Vec3;
public record BlockPos(int x,int y,int z) {public static BlockPos containing(Vec3 p){return new BlockPos((int)Math.floor(p.x),(int)Math.floor(p.y),(int)Math.floor(p.z));}
public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}}''',
'net/minecraft/world/phys/HitResult.java': '''package net.minecraft.world.phys; public class HitResult {public enum Type {BLOCK,MISS,ENTITY} public Type getType(){return Type.BLOCK;}}''',
'net/minecraft/world/phys/BlockHitResult.java': '''package net.minecraft.world.phys; import net.minecraft.core.BlockPos;
public class BlockHitResult extends HitResult {public final Vec3 at;public BlockHitResult(Vec3 p){at=p;}
public Vec3 getLocation(){return at;}public BlockPos getBlockPos(){return BlockPos.containing(at);}}''',
'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt;public class CompoundTag {private final java.util.Map<String,Boolean> m=new java.util.HashMap<>();
public boolean getBoolean(String k){return m.getOrDefault(k,false);}public void putBoolean(String k,boolean v){m.put(k,v);}}''',
'net/minecraft/world/level/Level.java': 'package net.minecraft.world.level;public class Level {}',
'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity;import net.minecraft.world.level.Level;import net.minecraft.world.phys.Vec3;import net.minecraft.nbt.CompoundTag;
public class Entity {private final Level level;public Vec3 at=Vec3.ZERO,v=new Vec3(1,0,0);public boolean removed;public final CompoundTag data=new CompoundTag();
public Entity(Level l){level=l;}public Level level(){return level;}public boolean isAlive(){return !removed;}public boolean isRemoved(){return removed;}
public void discard(){removed=true;}public Vec3 position(){return at;}public Vec3 getDeltaMovement(){return v;}public void setDeltaMovement(Vec3 p){v=p;}
public CompoundTag getPersistentData(){return data;}public java.util.UUID getUUID(){return new java.util.UUID(1,2);}public int getId(){return 7;}}''',
'net/minecraft/world/entity/LivingEntity.java': '''package net.minecraft.world.entity;import net.minecraft.world.level.Level;import net.minecraft.world.phys.AABB;
public class LivingEntity extends Entity {public int hurts;public float damage;public LivingEntity(Level l){super(l);}public boolean isSpectator(){return false;}
public AABB getBoundingBox(){return new AABB(at,at);}public boolean hurt(Object source,float value){hurts++;damage=value;return true;}}''',
'net/minecraft/world/entity/projectile/AbstractArrow.java': '''package net.minecraft.world.entity.projectile;import net.minecraft.world.entity.Entity;import net.minecraft.world.level.Level;
public class AbstractArrow extends Entity {public AbstractArrow(Level l){super(l);}public Entity getOwner(){return null;}}''',
'net/minecraft/world/entity/player/Player.java': '''package net.minecraft.world.entity.player;import net.minecraft.world.entity.LivingEntity;import net.minecraft.world.level.Level;import net.minecraft.world.phys.Vec3;
public class Player extends LivingEntity {public Vec3 viewer;public Player(Level l){super(l);}}''',
'net/minecraft/network/protocol/Packet.java': 'package net.minecraft.network.protocol;public interface Packet<T> {}',
'net/minecraft/core/Holder.java': 'package net.minecraft.core;public record Holder<T>(T value) {public static <T> Holder<T> direct(T t){return new Holder<>(t);}}',
'net/minecraft/core/particles/ParticleOptions.java': 'package net.minecraft.core.particles;public interface ParticleOptions {}',
'net/minecraft/core/particles/SimpleParticleType.java': 'package net.minecraft.core.particles;public record SimpleParticleType(String name) implements ParticleOptions {}',
'net/minecraft/core/particles/ParticleTypes.java': 'package net.minecraft.core.particles;public class ParticleTypes {public static final SimpleParticleType FLASH=new SimpleParticleType("flash");}',
'net/minecraft/network/protocol/game/ClientboundLevelParticlesPacket.java': '''package net.minecraft.network.protocol.game;import net.minecraft.network.protocol.Packet;import net.minecraft.core.particles.ParticleOptions;
public record ClientboundLevelParticlesPacket(ParticleOptions type,boolean overrideLimiter,double x,double y,double z,float dx,float dy,float dz,float speed,int count) implements Packet<Object> {}''',
'net/minecraft/network/protocol/game/ClientboundSoundPacket.java': '''package net.minecraft.network.protocol.game;import net.minecraft.network.protocol.Packet;import net.minecraft.core.Holder;import net.minecraft.sounds.*;
public record ClientboundSoundPacket(Holder<SoundEvent> sound,SoundSource source,double x,double y,double z,float volume,float pitch,long seed) implements Packet<Object> {}''',
'net/minecraft/server/level/ServerPlayer.java': '''package net.minecraft.server.level;import net.minecraft.world.entity.player.Player;import net.minecraft.world.level.Level;import net.minecraft.network.protocol.Packet;
public class ServerPlayer extends Player {public Listener connection=new Listener();public ServerPlayer(Level l){super(l);}public static class Listener {
public Transport connection=new Transport();public final java.util.List<Packet<?>> sent=new java.util.ArrayList<>();public void send(Packet<?> p){
if(connection==null||connection.channel()==null||!connection.isConnected())throw new AssertionError("send on invalid client connection");sent.add(p);}}
public static class Transport {public Object channel=new Object();public boolean active=true;public Object channel(){return channel;}public boolean isConnected(){return active;}}}''',
'net/minecraftforge/common/util/FakePlayer.java': '''package net.minecraftforge.common.util;import net.minecraft.server.level.ServerPlayer;import net.minecraft.world.level.Level;
public class FakePlayer extends ServerPlayer {public FakePlayer(Level l){super(l);}}''',
'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;import java.util.*;import java.util.function.Predicate;import net.minecraft.world.level.Level;import net.minecraft.world.entity.*;import net.minecraft.world.phys.*;
import net.minecraft.core.BlockPos;import net.minecraft.core.Holder;import net.minecraft.core.particles.ParticleOptions;import net.minecraft.sounds.*;import net.minecraft.network.protocol.game.*;
public class ServerLevel extends Level {public boolean live=true;public final Random random=new Random(1);public final List<ServerPlayer> players=new ArrayList<>();public final List<LivingEntity> mobs=new ArrayList<>();
public final List<Entity> spawned=new ArrayList<>();public List<ServerPlayer> players(){return players;}public boolean addFreshEntity(Entity e){spawned.add(e);return true;}
public List<LivingEntity> getEntitiesOfClass(Class<LivingEntity> c,AABB b,Predicate<LivingEntity> p){return mobs.stream().filter(p).toList();}
public DamageSources damageSources(){return new DamageSources();}public static class DamageSources {public Object explosion(Entity e,Entity owner){return new Object();}}
public void sendParticles(ParticleOptions t,double x,double y,double z,int count,double dx,double dy,double dz,double speed){var at=new Vec3(x,y,z);
 for(var p:players)if(p.position().distanceToSqr(at)<32*32)p.connection.send(new ClientboundLevelParticlesPacket(t,false,x,y,z,(float)dx,(float)dy,(float)dz,(float)speed,count));}
public void playSound(Object p,BlockPos b,SoundEvent e,SoundSource s,float v,float pitch){playSound(p,b.x()+.5,b.y()+.5,b.z()+.5,e,s,v,pitch);}
public void playSound(Object ignored,double x,double y,double z,SoundEvent e,SoundSource s,float v,float pitch){var at=new Vec3(x,y,z);for(var p:players)
 if(p.position().distanceToSqr(at)<e.getRange(v)*e.getRange(v))p.connection.send(new ClientboundSoundPacket(Holder.direct(e),s,x,y,z,v,pitch,1));}}
''',
'net/minecraft/sounds/SoundEvent.java': 'package net.minecraft.sounds;public record SoundEvent(String id,float fixedRange) {public float getRange(float volume){return fixedRange>0?fixedRange:16*Math.max(volume,1);}}',
'net/minecraft/sounds/SoundSource.java': 'package net.minecraft.sounds;public enum SoundSource {NEUTRAL,BLOCKS}',
'net/minecraft/resources/ResourceLocation.java': 'package net.minecraft.resources;public record ResourceLocation(String namespace,String path) {}',
'net/minecraftforge/registries/ForgeRegistries.java': '''package net.minecraftforge.registries;import net.minecraft.resources.ResourceLocation;import net.minecraft.sounds.SoundEvent;
public class ForgeRegistries {public static final Sounds SOUND_EVENTS=new Sounds();public static class Sounds {public SoundEvent getValue(ResourceLocation id){return new SoundEvent(id.path(),0);}}}''',
'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.player.Player;import net.minecraft.world.phys.Vec3;
public class VsPhysics {public static boolean isLiveLevel(ServerLevel l){return l.live;}public static Vec3 viewerPosition(Player p){return p.viewer==null?p.position():p.viewer;}}''',
'com/yourname/radaraddon/bread/init/MianbaosModernwarfareModParticleTypes.java': '''package com.yourname.radaraddon.bread.init;import net.minecraft.core.particles.SimpleParticleType;
public class MianbaosModernwarfareModParticleTypes {public record Ref(SimpleParticleType get) {}public static final Ref EXPLOSIONSMALL=new Ref(new SimpleParticleType("explosionsmall"));
public static final Ref SHRAPNELTRAILPARTICLE_2=new Ref(new SimpleParticleType("shrapneltrailparticle_2"));}''',
'com/yourname/radaraddon/bread/init/MianbaosModernwarfareModEntities.java': '''package com.yourname.radaraddon.bread.init;
public class MianbaosModernwarfareModEntities {public record Ref(Object get) {}public static final Ref SHRAPNEL=new Ref(new Object());}''',
'com/yourname/radaraddon/destruction/BlastWorldPoint.java': '''package com.yourname.radaraddon.destruction;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
public class BlastWorldPoint {public static Vec3 transformed;public static boolean missing;public static Vec3 worldOrNull(ServerLevel l,Vec3 p){return missing?null:transformed==null?p:transformed;}}''',
'com/yourname/radaraddon/BreadMissileVsSafety.java': '''package com.yourname.radaraddon;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
public class BreadMissileVsSafety {public static boolean own;public static boolean isOwnShipBlast(Entity e,Vec3 p){return own;}}''',
'com/yourname/radaraddon/bread/block/SingleUsePanel.java': '''package com.yourname.radaraddon.bread.block;import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;
public class SingleUsePanel {public static boolean absorb;public static int consumed;public static boolean consume(ServerLevel l,BlockPos p){if(absorb){consumed++;return true;}return false;}}''',
'com/yourname/radaraddon/bread/rpg/BreadRpgBlockBreak.java': '''package com.yourname.radaraddon.bread.rpg;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.*;
public class BreadRpgBlockBreak {public static int calls;public static boolean heat;public static BlockHitResult hit;public static int apply(ServerLevel l,BlockHitResult h,Vec3 d,boolean shaped){calls++;heat=shaped;hit=h;return h==null?0:4;}}''',
'com/yourname/radaraddon/bread/entity/ShrapnelEntity.java': '''package com.yourname.radaraddon.bread.entity;import net.minecraft.world.entity.Entity;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
public class ShrapnelEntity extends Entity {public double damage;public boolean silent;public ShrapnelEntity(Object type,double x,double y,double z,ServerLevel l){super(l);at=new Vec3(x,y,z);}
public void setBaseDamage(double d){damage=d;}public void setSilent(boolean s){silent=s;}}''',
'com/yourname/radaraddon/ActiveMissileIndex.java': '''package com.yourname.radaraddon;import net.minecraft.server.level.ServerLevel;public class ActiveMissileIndex {public static int removed;public static void remove(ServerLevel l,java.util.UUID id){removed++;}}''',
'com/yourname/radaraddon/MissileChaseChunkSupport.java': '''package com.yourname.radaraddon;import net.minecraft.server.level.ServerLevel;public class MissileChaseChunkSupport {public static int destroyed;public static void notifyDestroyed(ServerLevel l,int id){destroyed++;}}''',
'com/yourname/radaraddon/bread/hardkill/BreadApsThreats.java': 'package com.yourname.radaraddon.bread.hardkill;public class BreadApsThreats {public static int kills;public static void noteKill(){kills++;}}',
}
