"""Compile the actual runtime codec/storage/representation adapter against small Minecraft boundary stubs.

Run: python tools/ai/test_munition_runtime.py [--jdk <JDK directory>]
The stubs model NBT values and entity insertion failure; they do not validate Forge events, chunks or rendering.
Compilation output lives in a temporary directory and is removed on exit.
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile


STUBS = {
 # HELI-IRCM: this existing runtime suite has no pod and exercises the legacy seeker
 # fallback. The dedicated effect suite executes the real IR/IRCM boundary instead.
 'com/yourname/radaraddon/guidance/ir/IrSeekerState.java':
  '''package com.yourname.radaraddon.guidance.ir; public class IrSeekerState {
  public long lastStep; public double aimRange;
  public net.minecraft.world.phys.Vec3 aimDir=net.minecraft.world.phys.Vec3.ZERO,aimVel=net.minecraft.world.phys.Vec3.ZERO;}''',
 'com/yourname/radaraddon/guidance/ir/IrSeekerStore.java':
  '''package com.yourname.radaraddon.guidance.ir; public class IrSeekerStore {
  public static IrSeekerState load(net.minecraft.nbt.CompoundTag tag){return new IrSeekerState();}}''',
 'com/yourname/radaraddon/guidance/ir/IrSeekerFlight.java':
  '''package com.yourname.radaraddon.guidance.ir; public class IrSeekerFlight {
  public static boolean owns(net.minecraft.world.entity.Entity e){return false;}
  public static boolean tick(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e){throw new AssertionError("fixture models legacy seeker fallback");}
  public static long ircmTargetShip(IrSeekerState s){return 0;}
  public static net.minecraft.world.phys.Vec3 ircmDirection(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 p,net.minecraft.world.phys.Vec3 v,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 av){throw new AssertionError("no IRCM in runtime fixture");}}''',
 'com/yourname/radaraddon/heliircm/HeliIrcmAutoDispense.java':
  '''package com.yourname.radaraddon.heliircm; public class HeliIrcmAutoDispense {
  public static java.util.UUID released;
  public static void release(net.minecraft.server.level.ServerLevel level,java.util.UUID id){released=id;}}''',
 'com/yourname/radaraddon/heliircm/HeliIrcmService.java':
  '''package com.yourname.radaraddon.heliircm; public class HeliIrcmService {
  public static net.minecraft.world.phys.Vec3 offsetAim(net.minecraft.server.level.ServerLevel l,long ship,java.util.UUID id,net.minecraft.world.phys.Vec3 p,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 v){return a;}}''',
    # Diagnostics are an I/O boundary: probes must not append to the live game log.
    'com/yourname/radaraddon/deadlystrike/DsNdjson.java': '''package com.yourname.radaraddon.deadlystrike;
public final class DsNdjson {public static void log(String id,String where,String message,String json){}}''',
    'com/yourname/radaraddon/guidance/aam/IrLaunchCueService.java': '''package com.yourname.radaraddon.guidance.aam;
public final class IrLaunchCueService {public static final String NBT_SHOT="radaraddon_ir_shot";}''',
    'com/yourname/radaraddon/network/MitlRosterNotice.java': '''package com.yourname.radaraddon.network;
public final class MitlRosterNotice {public static void gone(net.minecraft.server.level.ServerLevel l,java.util.UUID m,net.minecraft.world.entity.Entity e,java.util.UUID o){}}''',
    'com/yourname/radaraddon/guidance/aam/IrShotTrace.java': '''package com.yourname.radaraddon.guidance.aam;
public final class IrShotTrace {public static void note(long shot,String stage,String detail){}
public static void noteEntity(net.minecraft.world.entity.Entity e,String stage,String detail){}}''',
    "com/yourname/radaraddon/eo/OpticalWeaponService.java": 'package com.yourname.radaraddon.eo; public class OpticalWeaponService {public static boolean owns(net.minecraft.world.entity.Entity e){return e!=null&&e.getPersistentData().getBoolean("test_eo_owned");}}',
    "net/minecraft/nbt/Tag.java": r'''package net.minecraft.nbt;
public abstract class Tag { public static final int TAG_COMPOUND=10,TAG_ANY_NUMERIC=99,TAG_DOUBLE=6,TAG_INT=3,TAG_LONG=4,TAG_STRING=8; public abstract Tag copy(); }''',
    "net/minecraft/nbt/CompoundTag.java": r'''package net.minecraft.nbt;
import java.util.*;
public class CompoundTag extends Tag {
 private final Map<String,Object> values=new HashMap<>();
 public void put(String k,Tag v){values.put(k,v);} public void putInt(String k,int v){values.put(k,v);}
 public void putLong(String k,long v){values.put(k,v);} public void putDouble(String k,double v){values.put(k,v);}
 public void putBoolean(String k,boolean v){values.put(k,v);} public void putUUID(String k,UUID v){values.put(k,v);}
 public void putString(String k,String v){values.put(k,v);} public void remove(String k){values.remove(k);}
 public int getInt(String k){return values.get(k) instanceof Number n?n.intValue():0;}
 public long getLong(String k){return values.get(k) instanceof Number n?n.longValue():0;}
 public double getDouble(String k){return values.get(k) instanceof Number n?n.doubleValue():0;}
 public boolean getBoolean(String k){return Boolean.TRUE.equals(values.get(k));}
 public String getString(String k){return values.get(k) instanceof String s?s:"";}
 public boolean hasUUID(String k){return values.get(k) instanceof UUID;}
 public UUID getUUID(String k){return (UUID)values.get(k);}
 public boolean contains(String k){return values.containsKey(k);}
 public void putByteArray(String k,byte[] v){values.put(k,v==null?new byte[0]:v.clone());}
 public byte[] getByteArray(String k){return values.get(k) instanceof byte[] b?b.clone():new byte[0];}
 public void putLongArray(String k,long[] v){values.put(k,v==null?new long[0]:v.clone());}
 public long[] getLongArray(String k){return values.get(k) instanceof long[] a?a.clone():new long[0];}
 public void putIntArray(String k,int[] v){values.put(k,v==null?new int[0]:v.clone());}
 public int[] getIntArray(String k){return values.get(k) instanceof int[] a?a.clone():new int[0];}
 public boolean contains(String k,int t){Object v=values.get(k);return t==TAG_ANY_NUMERIC?v instanceof Number:contains(k);}
 public CompoundTag getCompound(String k){return values.get(k) instanceof CompoundTag c?c:new CompoundTag();}
 public ListTag getList(String k,int t){return values.get(k) instanceof ListTag l?l:new ListTag();}
 public boolean isEmpty(){return values.isEmpty();}
 public CompoundTag copy(){CompoundTag c=new CompoundTag();values.forEach((k,v)->c.values.put(k,v instanceof Tag t?t.copy():v));return c;}
 public boolean equals(Object o){return o instanceof CompoundTag c&&values.equals(c.values);}
 public int hashCode(){return values.hashCode();}
}''',
    "net/minecraft/nbt/ListTag.java": r'''package net.minecraft.nbt;
import java.util.*;
public class ListTag extends Tag implements Iterable<Tag> {
 private final List<Tag> values=new ArrayList<>();
 public boolean add(Tag t){return values.add(t);} public int size(){return values.size();}
 public CompoundTag getCompound(int i){return (CompoundTag)values.get(i);}
 public Tag get(int i){return values.get(i);} public Iterator<Tag> iterator(){return values.iterator();}
 public ListTag copy(){ListTag out=new ListTag();for(Tag t:values)out.add(t.copy());return out;}
 public boolean equals(Object o){return o instanceof ListTag l&&values.equals(l.values);}
 public int hashCode(){return values.hashCode();}
}''',
    "net/minecraft/world/level/saveddata/SavedData.java": r'''package net.minecraft.world.level.saveddata;
import net.minecraft.nbt.CompoundTag;
public abstract class SavedData { public boolean dirty;public void setDirty(){dirty=true;}public abstract CompoundTag save(CompoundTag t); }''',
    "net/minecraft/world/level/storage/DimensionDataStorage.java": r'''package net.minecraft.world.level.storage;
import java.util.*;import java.util.function.*;import net.minecraft.nbt.CompoundTag;import net.minecraft.world.level.saveddata.SavedData;
public class DimensionDataStorage {
 private final Map<String,SavedData> entries=new HashMap<>();
 @SuppressWarnings("unchecked") public <T extends SavedData>T computeIfAbsent(Function<CompoundTag,T> load,Supplier<T> create,String key){return (T)entries.computeIfAbsent(key,k->create.get());}
}''',
    "net/minecraft/world/phys/Vec3.java": r'''package net.minecraft.world.phys;
public class Vec3 {public static final Vec3 ZERO=new Vec3(0,0,0);public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}public double length(){return Math.sqrt(x*x+y*y+z*z);}public double lengthSqr(){return x*x+y*y+z*z;}public Vec3 scale(double n){return new Vec3(x*n,y*n,z*n);}public Vec3 add(Vec3 v){return new Vec3(x+v.x,y+v.y,z+v.z);} }''',
    "net/minecraft/server/level/ServerLevel.java": r'''package net.minecraft.server.level;
import java.util.*;import net.minecraft.world.entity.Entity;import net.minecraft.world.level.storage.DimensionDataStorage;
public class ServerLevel {
 public final Map<UUID,Entity> entities=new HashMap<>(); public boolean rejectAdd;public int adds;public Runnable afterAdd;
 private final DimensionDataStorage storage=new DimensionDataStorage();
 public DimensionDataStorage getDataStorage(){return storage;}public Entity getEntity(UUID id){return entities.get(id);}
 public boolean addFreshEntity(Entity e){adds++;if(rejectAdd||entities.containsKey(e.getUUID()))return false;entities.put(e.getUUID(),e);if(afterAdd!=null)afterAdd.run();return true;}
}''',
    "net/minecraft/world/entity/Entity.java": r'''package net.minecraft.world.entity;
import java.util.*;import net.minecraft.nbt.CompoundTag;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
public class Entity {
 public double xo,yo,zo,xOld,yOld,zOld;public float yRotO,xRotO;public int tickCount;public boolean noGravity;
 private UUID id=UUID.randomUUID();private double x,y,z;private float yaw,pitch;private boolean removed;
 private CompoundTag data=new CompoundTag();public Vec3 velocity=new Vec3(0,0,0);protected final ServerLevel level;
 public Entity(ServerLevel l){level=l;}public UUID getUUID(){return id;}public void setUUID(UUID u){id=u;}
 public CompoundTag getPersistentData(){return data;}public void load(CompoundTag t){data=t.getCompound("ForgeData").copy();if(t.hasUUID("UUID"))id=t.getUUID("UUID");}
 public CompoundTag saveWithoutId(CompoundTag t){t.put("ForgeData",data.copy());t.putUUID("UUID",id);return t;}
 public double getX(){return x;}public double getY(){return y;}public double getZ(){return z;}
 public float getYRot(){return yaw;}public float getXRot(){return pitch;}
 public void setPos(double a,double b,double c){x=a;y=b;z=c;}public void setDeltaMovement(double a,double b,double c){velocity=new Vec3(a,b,c);}
 public void setYRot(float r){yaw=r;}public void setXRot(float r){pitch=r;}public void setNoGravity(boolean v){noGravity=v;}
 public boolean isAlive(){return !removed;} public boolean isRemoved(){return removed;}public void discard(){removed=true;level.entities.remove(id,this);}
}''',
    "net/minecraft/world/entity/projectile/Projectile.java": r'''package net.minecraft.world.entity.projectile;
import net.minecraft.world.entity.Entity;import net.minecraft.server.level.ServerLevel;
public class Projectile extends Entity {private Entity owner;public Projectile(ServerLevel l){super(l);}public void setOwner(Entity e){owner=e;}public Entity getOwner(){return owner;} }''',
    "com/yourname/radaraddon/bread/entity/BombtansheEntity.java": r'''package com.yourname.radaraddon.bread.entity;
import net.minecraft.world.entity.projectile.Projectile;import net.minecraft.server.level.ServerLevel;
public class BombtansheEntity extends Projectile {public BombtansheEntity(Object type,ServerLevel l){super(l);} }''',
    "com/yourname/radaraddon/bread/entity/RocketstanshewuEntity.java": r'''package com.yourname.radaraddon.bread.entity;
import net.minecraft.world.entity.projectile.Projectile;import net.minecraft.server.level.ServerLevel;
public class RocketstanshewuEntity extends Projectile {public RocketstanshewuEntity(Object type,ServerLevel l){super(l);} }''',
    "com/yourname/radaraddon/bread/entity/MediumBombtansheEntity.java": r'''package com.yourname.radaraddon.bread.entity;
import net.minecraft.world.entity.projectile.Projectile;import net.minecraft.server.level.ServerLevel;
public class MediumBombtansheEntity extends Projectile {public MediumBombtansheEntity(Object type,ServerLevel l){super(l);} }''',
    "com/yourname/radaraddon/bread/entity/Closemissile1tansheEntity.java": r'''package com.yourname.radaraddon.bread.entity;
import net.minecraft.world.entity.projectile.Projectile;import net.minecraft.server.level.ServerLevel;
public class Closemissile1tansheEntity extends Projectile {public Closemissile1tansheEntity(Object type,ServerLevel l){super(l);} public void onHitEntity(net.minecraft.world.phys.EntityHitResult hit){} }''',
    "com/yourname/radaraddon/bread/entity/GlidebombtansheEntity.java": r'''package com.yourname.radaraddon.bread.entity;
import net.minecraft.world.entity.projectile.Projectile;import net.minecraft.server.level.ServerLevel;
public class GlidebombtansheEntity extends Projectile {public GlidebombtansheEntity(Object type,ServerLevel l){super(l);} public void onHitEntity(net.minecraft.world.phys.EntityHitResult hit){} }''',
    "com/yourname/radaraddon/bread/init/MianbaosModernwarfareModEntities.java": r'''package com.yourname.radaraddon.bread.init;
public class MianbaosModernwarfareModEntities {public static final Holder BOMBTANSHE=new Holder(),ROCKETSTANSHEWU=new Holder(),MEDIUM_BOMBTANSHE=new Holder(),CLOSEMISSILE_1TANSHE=new Holder(),GLIDEBOMBTANSHE=new Holder();public static class Holder {public Object get(){return this;}} }''',
    "com/yourname/radaraddon/WeaponFlightChunkSupport.java": r'''package com.yourname.radaraddon;
import java.util.UUID;import net.minecraft.server.level.ServerLevel;
public class WeaponFlightChunkSupport {public static void forget(ServerLevel l,UUID u){} }''',
}


from munition_registry_test_support import extend, NAMES as REGISTRY_NAMES
extend(STUBS)

SOURCE = r'''package com.yourname.radaraddon.munition.runtime;
import java.util.*;import java.lang.reflect.*;
import com.yourname.radaraddon.flight.*;
import net.minecraft.nbt.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
public final class RuntimeChecks {
 static int checks;
 static void require(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
 static void same(double a,double b,String label){require(Double.doubleToLongBits(a)==Double.doubleToLongBits(b),label+": "+a+" != "+b);}
 static MunitionRecord sample(){
  MunitionRecord r=new MunitionRecord(UUID.fromString("9c7bdf9d-41f1-4be4-a9ed-8c17414d2c40"),1);
  r.generation=19;r.initialAge=11;r.owner=UUID.randomUUID();r.impactEntity=UUID.randomUUID();
  MunitionState s=r.state;s.positionX=1.25;s.positionY=320.5;s.positionZ=-25.2;s.velocityX=30.5;s.velocityY=-1.7;s.velocityZ=7.4;
  s.quaternionX=.1;s.quaternionY=.2;s.quaternionZ=.3;s.quaternionW=Math.sqrt(.86);
  s.angularVelocityX=.15;s.angularVelocityY=-.26;s.angularVelocityZ=.37;
  s.elapsedSeconds=1.25;s.engineElapsedSeconds=.75;s.fuelMassKg=1.2;s.massKg=r.profile.dryMassKg+s.fuelMassKg;s.enginePhase=2;
  r.command.ignitionRequested=false;r.command.throttle=.65;r.command.bodyTorqueX=1;r.command.bodyTorqueY=-2;r.command.bodyTorqueZ=3;
  r.command.bodyForceX=4;r.command.bodyForceY=-5;r.command.bodyForceZ=6;
  r.pendingImpact=true;r.impact=new Vec3(90.4,100.5,110.6);r.entityData.putString("compatPayload","preserve me");return r;
 }
 static void physicalFields(MunitionRecord a,MunitionRecord b)throws Exception {
  for(Field field:MunitionState.class.getFields())if(!Modifier.isStatic(field.getModifiers())){
   if(field.getType()==double.class)same(field.getDouble(a.state),field.getDouble(b.state),"state "+field.getName());
   else require(field.get(a.state).equals(field.get(b.state)),"state "+field.getName());
  }
  for(Field field:FlightCommand.class.getFields()){
   if(field.getType()==FlightGuidance.class){require(!b.command.guidance.active,"observations refreshed after reload");continue;}
   if(field.getType()==double.class)same(field.getDouble(a.command),field.getDouble(b.command),"command "+field.getName());
   else require(field.get(a.command).equals(field.get(b.command)),"command "+field.getName());
  }
 }
 static CompoundTag container(CompoundTag... records){CompoundTag out=new CompoundTag();ListTag list=new ListTag();for(var t:records)list.add(t);out.put("munitions",list);out.putBoolean("enabled",true);return out;}
 static void roundTrip()throws Exception {
  MunitionRecord original=sample();CompoundTag saved=MunitionCodec.save(original);MunitionRecord loaded=MunitionCodec.load(saved);
  require(loaded!=null,"recognized record loads");physicalFields(original,loaded);
  require(loaded.id.equals(original.id)&&loaded.owner.equals(original.owner)&&loaded.impactEntity.equals(original.impactEntity),"identities preserve");
  require(loaded.generation==20&&loaded.virtual&&loaded.representation==null,"restoration invalidates former representation generation");
  require(loaded.initialAge==11&&loaded.pendingImpact,"initial age and pending impact preserve");
  same(loaded.impact.x,original.impact.x,"impact x");same(loaded.impact.y,original.impact.y,"impact y");same(loaded.impact.z,original.impact.z,"impact z");
  require(loaded.entityData.equals(original.entityData),"compatibility payload copied");
  loaded.entityData.putString("compatPayload","modified");require(saved.getCompound("entity").getString("compatPayload").equals("preserve me"),"loaded payload no alias");
 }
 static void unknownAndDuplicates() {
  CompoundTag first=MunitionCodec.save(sample());CompoundTag duplicate=first.copy();duplicate.putDouble("px",999);
  CompoundTag unknown=first.copy();unknown.putUUID("id",UUID.randomUUID());unknown.putString("profile","future:new_profile");unknown.putInt("profileVersion",73);
  CompoundTag future=first.copy();future.putUUID("id",UUID.randomUUID());future.putInt("schema",88);
  MunitionSavedData data=MunitionSavedData.load(container(first,duplicate,unknown,future));
  require(data.records.size()==1&&data.unread.size()==3,"unsupported and duplicate records quarantined");
  UUID id=first.getUUID("id");same(data.records.get(id).state.positionX,1.25,"duplicate does not overwrite first accepted UUID");
  CompoundTag stored=data.save(new CompoundTag());
  MunitionSavedData twice=MunitionSavedData.load(stored);
  require(twice.records.size()==1&&twice.unread.size()==3,"quarantine survives second load");
  same(twice.records.get(id).state.positionX,1.25,"duplicate stays quarantined across save/load");
  require(twice.records.get(id).generation==21,"restore generation grows monotonically");
  boolean keptUnknown=false,keptFuture=false;for(Tag tag:twice.unread){keptUnknown|=tag.equals(unknown);keptFuture|=tag.equals(future);}
  require(keptUnknown&&keptFuture,"unsupported data preserved verbatim");
  twice.records.get(id).terminated=true;
  MunitionSavedData afterTermination=MunitionSavedData.load(twice.save(new CompoundTag()));
  require(!afterTermination.records.containsKey(id)&&afterTermination.unread.size()==3,"quarantined duplicate never resurrects a terminated logical munition");
 }
 static void malformedRecords() {
  CompoundTag good=MunitionCodec.save(sample());
  String[] keys={"px","mass","fuel","throttle","tx","ix"};
  for(String key:keys){CompoundTag bad=good.copy();bad.putDouble(key,Double.NaN);require(MunitionCodec.load(bad)==null,"reject nonfinite "+key);}
  CompoundTag bad=good.copy();bad.putLong("generation",Long.MAX_VALUE);require(MunitionCodec.load(bad)==null,"reject generation overflow");
  bad=good.copy();bad.putDouble("fuel",10);bad.putDouble("mass",18);require(MunitionCodec.load(bad)==null,"reject excess fuel");
  bad=good.copy();bad.putDouble("mass",99);require(MunitionCodec.load(bad)==null,"reject inconsistent mass");
 }
 static void representationTransactions() {
  ServerLevel level=new ServerLevel();MunitionRecord r=sample();r.pendingImpact=false;r.virtual=true;
  Entity detached=RepresentationAdapter.prepare(level,r);r.representation=detached;
  require(level.entities.isEmpty(),"prepare does not insert an entity");
  long generation=r.generation;
  level.rejectAdd=true;require(!RepresentationAdapter.change(level,r,false),"insertion rejection returns false");
  require(r.representation==detached&&r.virtual&&r.generation==generation&&!detached.isRemoved(),"failed insertion preserves prior representation");
  level.rejectAdd=false;require(RepresentationAdapter.change(level,r,false),"materialize succeeds");
  Entity actual=r.representation;
  require(!r.virtual&&r.generation==generation+1&&actual.getUUID().equals(r.id)&&level.getEntity(r.id)==actual,"identity ownership committed once");
  require(detached.isRemoved()&&detached.getPersistentData().getBoolean(RepresentationAdapter.TRANSFER),"old representation retired as transfer");
  same(actual.getX(),r.state.positionX,"representation position");same(actual.velocity.z,r.state.velocityZ/20,"velocity converted exactly at boundary");
  require(!RepresentationAdapter.change(level,r,false)&&r.generation==generation+1,"same representation mode is no-op");
  require(RepresentationAdapter.change(level,r,true),"virtualize succeeds");
  require(r.virtual&&r.generation==generation+2&&level.entities.isEmpty()&&actual.isRemoved(),"one logical record remains and physical entity removed");
  Entity collision=new Entity(level);collision.setUUID(r.id);level.entities.put(r.id,collision);Entity before=r.representation;
  require(!RepresentationAdapter.change(level,r,false),"duplicate world UUID rejected");
  require(level.getEntity(r.id)==collision&&r.representation==before&&r.generation==generation+2,"duplicate UUID never overwrites world entity or runtime owner");
  level.entities.clear();long reentrantGeneration=r.generation;level.afterAdd=()->{r.generation++;r.terminated=true;};
  require(!RepresentationAdapter.change(level,r,false),"reentrant terminal event rejects stale representation commit");
  require(r.representation==before&&r.virtual&&r.generation==reentrantGeneration+1&&level.entities.isEmpty(),"reentrant rollback preserves authority and removes inserted orphan");
 }
 public static void main(String[] args)throws Exception {
  roundTrip();unknownAndDuplicates();malformedRecords();representationTransactions();
  MunitionRecord tuned=new MunitionRecord(java.util.UUID.randomUUID(),3);
  require(tuned.flightProfile(1,1)==tuned.profile,"default tuning preserves baseline profile identity");
  var four=tuned.flightProfile(4,2);
  require(four==tuned.flightProfile(4,2),"unchanged tuning reuses immutable profile");
  same(four.stageThrustNewtons(0),tuned.profile.stageThrustNewtons(0)*2,"tuned stage thrust");
  require(tuned.flightProfile(1,1)==tuned.profile,"reset restores original, never compounds");
  same(tuned.flightProfile(4,2).stageThrustNewtons(0),four.stageThrustNewtons(0),"repeat edits do not stack");
  MunitionRecord bomb=new MunitionRecord(java.util.UUID.randomUUID(),0);
  require(bomb.flightProfile(4,4)==bomb.profile,"bomb excluded from missile command");
  System.out.println("PASS: "+checks+" runtime codec/storage/representation checks (boundary stubs; game lifecycle not validated).");
 }
}'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", help="JDK 17+ directory")
    args = parser.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        parser.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    source = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
    files = [source / "flight" / (n + ".java") for n in
             ("MunitionProfile", "MunitionState", "FlightCommand", "FlightGuidance", "ControlSurfaceProfile", "FlightMassCenters", "FlightAssemblyInput", "FlightAssemblyModule", "FlightAssemblyEngine", "EnvironmentSnapshot", "FlightStepResult", "FlightScratch")]
    files.extend(source / "munition/runtime" / (n + ".java") for n in
                 ("MunitionRecord", "MunitionHandle", "MunitionCodec", "MunitionSavedData", "RepresentationAdapter", "CloseMissileCommand", "GlideBombGuidance", *REGISTRY_NAMES))
    with tempfile.TemporaryDirectory(prefix="radar-munition-runtime-") as folder:
        generated = []
        for name, body in STUBS.items():
            path = Path(folder) / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding="utf-8")
            generated.append(path)
        runtime_stub = Path(folder) / "com/yourname/radaraddon/munition/runtime/MunitionRuntime.java"
        runtime_stub.parent.mkdir(parents=True, exist_ok=True)
        runtime_stub.write_text("""package com.yourname.radaraddon.munition.runtime;
import net.minecraft.world.entity.Entity;
public final class MunitionRuntime { public static MunitionRecord live(Entity entity){return null;} }
""", encoding="utf-8")
        generated.append(runtime_stub)
        harness = Path(folder) / "RuntimeChecks.java"
        harness.write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder,
                        *map(str, files), *map(str, generated), str(harness)], check=True)
        subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.munition.runtime.RuntimeChecks"], check=True)


if __name__ == "__main__":
    main()
