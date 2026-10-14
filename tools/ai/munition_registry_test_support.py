"""Common-side Minecraft boundary additions for the registry regression harnesses."""
NAMES=('MunitionVisualStyle','MunitionImpactHandler','MunitionDefinition','MunitionCatalog','MunitionTypes','MunitionGuidanceAdapter','MunitionProfileSource','MunitionContact','MunitionContactState','MunitionContactDecision','MunitionContactHandler')

def extend(stubs, client=False):
    def augment(name,text):
        body=stubs[name];n=body.rfind('}');stubs[name]=body[:n]+text+body[n:]
    stubs.setdefault('net/minecraft/world/level/Level.java','package net.minecraft.world.level; public class Level {}')
    stubs.setdefault('net/minecraft/server/level/ServerLevel.java','package net.minecraft.server.level; public class ServerLevel extends net.minecraft.world.level.Level {}')
    name='net/minecraft/server/level/ServerLevel.java'
    stubs[name]=stubs[name].replace('class ServerLevel {','class ServerLevel extends net.minecraft.world.level.Level {')
    stubs.setdefault('com/yourname/radaraddon/vs2/WorldShipRayHit.java','package com.yourname.radaraddon.vs2; public record WorldShipRayHit(net.minecraft.world.phys.Vec3 location,boolean miss){}')
    if 'getGameTime()' not in stubs['net/minecraft/server/level/ServerLevel.java']:
        augment('net/minecraft/server/level/ServerLevel.java',' public long getGameTime(){return 0;}')
    if ' level()' not in stubs['net/minecraft/world/entity/Entity.java']:
        augment('net/minecraft/world/entity/Entity.java',' public net.minecraft.world.level.Level level(){return level;}')
    if client:
        name='net/minecraft/client/multiplayer/ClientLevel.java'
        stubs[name]=stubs[name].replace('class ClientLevel implements','class ClientLevel extends net.minecraft.world.level.Level implements')
        name='net/minecraft/world/entity/Entity.java'
        stubs[name]=stubs[name].replace('Object type,net.minecraft.client.multiplayer.ClientLevel world){this.world=world;',
            'Object type,net.minecraft.world.level.Level world){this.world=(net.minecraft.client.multiplayer.ClientLevel)world;')
    else:
        name='net/minecraft/world/entity/Entity.java'
        stubs[name]=stubs[name].replace('Entity(ServerLevel l){level=l;}','Entity(net.minecraft.world.level.Level l){level=(ServerLevel)l;}')
        name='net/minecraft/world/entity/projectile/Projectile.java'
        stubs[name]=stubs[name].replace('Projectile(ServerLevel l)','Projectile(net.minecraft.world.level.Level l)')
    stubs.setdefault('net/minecraft/world/phys/EntityHitResult.java','package net.minecraft.world.phys; public class EntityHitResult {public EntityHitResult(net.minecraft.world.entity.Entity e,Vec3 p){}}')
    stubs.setdefault('com/yourname/radaraddon/BombDropSafe.java','package com.yourname.radaraddon; public class BombDropSafe {public static boolean blockDetonation(net.minecraft.world.entity.Entity e){return false;} public static boolean suppressGuidance(net.minecraft.world.entity.Entity e){return false;}}')
    if 'suppressGuidance' not in stubs['com/yourname/radaraddon/BombDropSafe.java']:
        augment('com/yourname/radaraddon/BombDropSafe.java',' public static boolean suppressGuidance(net.minecraft.world.entity.Entity e){return false;}')
    stubs.setdefault('com/yourname/radaraddon/vs2/VS2ReflectionHelper.java','package com.yourname.radaraddon.vs2; public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return true;}}')
    stubs.setdefault('com/yourname/radaraddon/guidance/GuidanceAuthority.java','package com.yourname.radaraddon.guidance; public class GuidanceAuthority {public static boolean shouldSkipBreadHoming(net.minecraft.world.entity.Entity e){return false;}}')
    stubs.setdefault('com/yourname/radaraddon/guidance/JdamGpsSteer.java','package com.yourname.radaraddon.guidance; public class JdamGpsSteer {public static boolean coordMode(net.minecraft.world.entity.Entity e){return false;}}')
    stubs.setdefault('com/yourname/radaraddon/guidance/LaserSpotGuidance.java','package com.yourname.radaraddon.guidance; public class LaserSpotGuidance {public static final String NBT_MANUAL="manual",NBT_MANUAL_DX="dx",NBT_MANUAL_DY="dy",NBT_MANUAL_DZ="dz"; public static net.minecraft.world.phys.Vec3 resolveLaserPoint(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e){return null;}}')
    stubs.setdefault('com/yourname/radaraddon/AamDropSafe.java','package com.yourname.radaraddon; public class AamDropSafe {public static boolean isDud(net.minecraft.world.entity.Entity e){return false;} public static boolean inFreefall(net.minecraft.world.entity.Entity e){return false;}}')
    augment('com/yourname/radaraddon/AamDropSafe.java',' public static final int GROUND_DESPAWN_TICKS=900; public static boolean isDropTagged(net.minecraft.world.entity.Entity e){return e.getPersistentData().getBoolean("drop");} public static void becomeDud(net.minecraft.world.entity.Entity e){e.getPersistentData().putBoolean("dud",true);}')
    stubs['com/yourname/radaraddon/AamDropSafe.java']=stubs['com/yourname/radaraddon/AamDropSafe.java'].replace('isDud(net.minecraft.world.entity.Entity e){return false;}','isDud(net.minecraft.world.entity.Entity e){return e!=null && e.getPersistentData().getBoolean("dud");}').replace('inFreefall(net.minecraft.world.entity.Entity e){return false;}','inFreefall(net.minecraft.world.entity.Entity e){return e!=null && e.getPersistentData().getBoolean("drop") && e.tickCount<=10;}')
    stubs.setdefault('com/yourname/radaraddon/MissileGuidanceSystem.java','package com.yourname.radaraddon; public class MissileGuidanceSystem { public static void refreshLogicalSeeker(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e){} }')
    stubs.setdefault('com/yourname/radaraddon/eo/OpticalWeaponService.java','package com.yourname.radaraddon.eo; public class OpticalWeaponService {public static boolean owns(net.minecraft.world.entity.Entity e){return false;}}')
    stubs.setdefault('com/yourname/radaraddon/guidance/AgmSeaSkim.java','package com.yourname.radaraddon.guidance; public class AgmSeaSkim {public static boolean cruise(net.minecraft.world.entity.Entity e,double h){return false;} public static net.minecraft.world.phys.Vec3 cruiseAim(net.minecraft.world.level.Level l,net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 p,net.minecraft.world.phys.Vec3 t){return t;}}')
    stubs.setdefault('com/yourname/radaraddon/ordnance/OrdinanceTrail.java','package com.yourname.radaraddon.ordnance; public class OrdinanceTrail {public static int calls; public static void logical(OrdinanceMissileEntity e,net.minecraft.world.phys.Vec3 axis){calls++;}}')
    stubs.setdefault('org/joml/Vector3d.java' ,'package org.joml; public class Vector3d {public double x,y,z; public Vector3d(){} public Vector3d(double x,double y,double z){this.x=x;this.y=y;this.z=z;} public Vector3d cross(Vector3d v,Vector3d dest){return dest;}}')
    stubs.setdefault('org/joml/Quaterniond.java','package org.joml; public class Quaterniond {public double x,y,z,w=1; public Quaterniond(){} public Quaterniond(double x,double y,double z,double w){this.x=x;this.y=y;this.z=z;this.w=w;} public Quaterniond rotationTo(Vector3d a,Vector3d b){return this;} public Vector3d transform(Vector3d v){return v;} public Quaterniond invert(){return this;}}')
    for name in ('BombtansheEntity','RocketstanshewuEntity','MediumBombtansheEntity','Closemissile1tansheEntity','GlidebombtansheEntity','Agm1tansheEntity','Agm2tansheEntity','Agm3tansheEntity','Agm4tansheEntity'):
        key=f'com/yourname/radaraddon/bread/entity/{name}.java'
        stubs[key]=stubs[key].replace('Object type,ServerLevel l','Object type,net.minecraft.world.level.Level l').replace('net.minecraft.client.multiplayer.ClientLevel','net.minecraft.world.level.Level')
        if 'onHitEntity(' not in stubs[key]:augment(key,'public void onHitEntity(net.minecraft.world.phys.EntityHitResult hit){}')
    for name in ('BombexplodeProcedure','Rocket_explodeProcedure','MediumBombexplodeProcedure','CloseMissileexplodeProcedure','GlideBombexplodeProcedure','AgmexplodeProcedure','Agm2explodeProcedure'):
        key=f'com/yourname/radaraddon/bread/procedures/{name}.java'
        stubs.setdefault(key,f'package com.yourname.radaraddon.bread.procedures; public class {name} {{public static void execute(net.minecraft.server.level.ServerLevel l,double x,double y,double z,net.minecraft.world.entity.Entity e){{}}}}')
    if client:
        entity_key='net/minecraft/world/entity/Entity.java'
        if 'Entity(net.minecraft.world.level.Level level)' not in stubs[entity_key]:
            augment(entity_key,' public Entity(net.minecraft.world.level.Level level){this(null,level);} ')
    mod='com/yourname/radaraddon/RadarAddonMod.java'
    stubs.setdefault(mod,'package com.yourname.radaraddon; public class RadarAddonMod {public static final String MOD_ID="test";}')
    if 'ORDINANCE_MISSILE' not in stubs[mod]:
        augment(mod,' public static final EntityReg ORDINANCE_MISSILE=new EntityReg(); public static class EntityReg { public Object get(){return null;} }')
    stubs.setdefault('com/yourname/radaraddon/ordnance/OrdinanceMissileEntity.java','''package com.yourname.radaraddon.ordnance;
public class OrdinanceMissileEntity extends net.minecraft.world.entity.Entity {
 public byte[] layout=new byte[0];
 public OrdinanceMissileEntity(Object type, net.minecraft.world.level.Level level){super(level);}
 public void setLayout(byte[] kinds){layout=kinds==null?new byte[0]:kinds.clone();}
 public byte[] layout(){return layout;}
 public boolean lit; public boolean engineLit(){return lit;} public void setEngineLit(boolean v){lit=v;}
}''')
    stubs.setdefault('com/yourname/radaraddon/ordnance/OrdinanceAssembly.java','''package com.yourname.radaraddon.ordnance;
public final class OrdinanceAssembly {
 public static final int KIND=5;
 public static com.yourname.radaraddon.flight.MunitionProfile resolve(net.minecraft.nbt.CompoundTag tag){return com.yourname.radaraddon.flight.MunitionProfile.prototypeOrdinance();}
 public static boolean blocksDetonation(net.minecraft.world.entity.Entity e){return false;}
 public static boolean eligible(net.minecraft.world.entity.Entity e){return false;}
 public static boolean armorPiercing(byte[] layout){return false;}
}''')
    stubs.setdefault('com/yourname/radaraddon/ordnance/OrdinanceContact.java','''package com.yourname.radaraddon.ordnance;
public final class OrdinanceContact {
 public static com.yourname.radaraddon.munition.runtime.MunitionContactDecision commit(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,com.yourname.radaraddon.munition.runtime.MunitionContact c,com.yourname.radaraddon.munition.runtime.MunitionContactState s){return com.yourname.radaraddon.munition.runtime.MunitionContactDecision.DETONATE;}
}''')
    stubs.setdefault('com/yourname/radaraddon/ordnance/OrdinanceIgnition.java','''package com.yourname.radaraddon.ordnance;
public final class OrdinanceIgnition {
 public static void observe(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,com.yourname.radaraddon.flight.MunitionState s,com.yourname.radaraddon.flight.FlightCommand c){}
}''')
    stubs.setdefault('com/yourname/radaraddon/ordnance/OrdinanceWarhead.java','''package com.yourname.radaraddon.ordnance;
public final class OrdinanceWarhead { public static void detonate(OrdinanceMissileEntity missile){} }''')
