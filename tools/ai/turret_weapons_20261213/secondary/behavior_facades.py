"""Explicit Minecraft/Create/VS/native weapon boundaries for the full secondary controller source.
Native ammo/shot implementations have separate HMG tests; here configured outcomes observe their actual call sites.
"""
FACADES={}
def java(package,name,body):
    FACADES[package.replace('.','/')+'/'+name+'.java']='package '+package+'; public '+body
G='com.yourname.radaraddon.ai.ground';T=G+'.tac';B='com.yourname.radaraddon.bread.block';R='com.yourname.radaraddon.rcws';C='com.yourname.radaraddon.contraption.weapon';V='net.minecraft.world.phys';L='net.minecraft.server.level'
java(V,'Vec3','''class Vec3 {
 public final double x,y,z;public static final Vec3 ZERO=new Vec3(0,0,0);public Vec3(double a,double b,double c){x=a;y=b;z=c;}
 public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);}public Vec3 add(double a,double b,double c){return add(new Vec3(a,b,c));}public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);}public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}public double dot(Vec3 o){return x*o.x+y*o.y+z*o.z;}public double lengthSqr(){return dot(this);}public double length(){return Math.sqrt(lengthSqr());}public Vec3 normalize(){return length()<1e-12?ZERO:scale(1/length());}public double distanceToSqr(Vec3 o){return subtract(o).lengthSqr();}public double distanceTo(Vec3 o){return Math.sqrt(distanceToSqr(o));}
}''')
java(V,'AABB','''class AABB {
 public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(Vec3 a,Vec3 b){minX=Math.min(a.x,b.x);minY=Math.min(a.y,b.y);minZ=Math.min(a.z,b.z);maxX=Math.max(a.x,b.x);maxY=Math.max(a.y,b.y);maxZ=Math.max(a.z,b.z);}
 public AABB minmax(AABB b){return new AABB(new Vec3(Math.min(minX,b.minX),Math.min(minY,b.minY),Math.min(minZ,b.minZ)),new Vec3(Math.max(maxX,b.maxX),Math.max(maxY,b.maxY),Math.max(maxZ,b.maxZ)));}
 public AABB inflate(double d){return new AABB(new Vec3(minX-d,minY-d,minZ-d),new Vec3(maxX+d,maxY+d,maxZ+d));}
 public boolean contains(Vec3 p){return p.x>=minX&&p.x<=maxX&&p.y>=minY&&p.y<=maxY&&p.z>=minZ&&p.z<=maxZ;}
 public java.util.Optional<Vec3> clip(Vec3 a,Vec3 b){double lo=0,hi=1;double[] p={a.x,a.y,a.z},d={b.x-a.x,b.y-a.y,b.z-a.z},mn={minX,minY,minZ},mx={maxX,maxY,maxZ};for(int i=0;i<3;i++){if(Math.abs(d[i])<1e-10){if(p[i]<mn[i]||p[i]>mx[i])return java.util.Optional.empty();continue;}double u=(mn[i]-p[i])/d[i],v=(mx[i]-p[i])/d[i];lo=Math.max(lo,Math.min(u,v));hi=Math.min(hi,Math.max(u,v));if(lo>hi)return java.util.Optional.empty();}return java.util.Optional.of(a.add(b.subtract(a).scale(lo)));}
}''')
java('net.minecraft.core','BlockPos','record BlockPos(int x,int y,int z){public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}}')
java('net.minecraft.core','Direction','enum Direction { SOUTH;public float toYRot(){return 0;} }')
java('net.minecraft.resources','ResourceLocation','record ResourceLocation(String value){public String getNamespace(){return value.split(":")[0];}public String getPath(){return value.split(":")[1];}}')
java('net.minecraft.world.level.block.state','BlockState','class BlockState { public final String id;public BlockState(String s){id=s;}public Object getBlock(){return id;}public boolean hasProperty(Object p){return true;}public net.minecraft.core.Direction getValue(Object p){return net.minecraft.core.Direction.SOUTH;} }')
java('net.minecraftforge.registries','ForgeRegistries','class ForgeRegistries {public static final Registry BLOCKS=new Registry();public static class Registry{public net.minecraft.resources.ResourceLocation getKey(Object b){return new net.minecraft.resources.ResourceLocation((String)b);}}}')
java('net.minecraft.nbt','CompoundTag','class CompoundTag {public final java.util.Map<String,Long> values=new java.util.HashMap<>();public long getLong(String k){return values.getOrDefault(k,0L);}public void putLong(String k,long v){values.put(k,v);}public boolean contains(String k){return values.containsKey(k);}public void remove(String k){values.remove(k);}}')
java('net.minecraft.world.level','Level','class Level {public boolean isClientSide;}')
java('net.minecraft.world.level.block.entity','BlockEntity','''class BlockEntity {
 public boolean removed;public net.minecraft.world.level.Level level;public net.minecraft.core.BlockPos pos;public net.minecraft.world.level.block.state.BlockState state;public long ship=42;public int changes;public final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}
 public BlockEntity(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,String id){level=l;pos=p;state=new net.minecraft.world.level.block.state.BlockState(id);}
 public boolean isRemoved(){return removed;}public net.minecraft.world.level.Level getLevel(){return level;}public net.minecraft.core.BlockPos getBlockPos(){return pos;}public net.minecraft.world.level.block.state.BlockState getBlockState(){return state;}public void setChanged(){changes++;}
}''')
java('net.minecraft.world.entity','Entity','class Entity { public int id;public boolean dead,removed;public boolean isAlive(){return !dead;}public boolean isRemoved(){return removed;} }')
java('net.minecraft.world.entity','LivingEntity','class LivingEntity extends Entity {}')
java(L,'ServerPlayer','class ServerPlayer extends net.minecraft.world.entity.LivingEntity {public Object containerMenu;public boolean exempt;}')
java('net.minecraftforge.common.util','FakePlayer','class FakePlayer extends net.minecraft.server.level.ServerPlayer {}')
java('net.minecraft.world.level.entity','EntityTypeTest','class EntityTypeTest<B,T extends B>{public static <B,T extends B> EntityTypeTest<B,T> forClass(Class<T> cls){return new EntityTypeTest<>();}}')
java('net.minecraft.server','MinecraftServer','class MinecraftServer {public final Players players=new Players();public boolean sameThread=true;public boolean isSameThread(){return sameThread;}public Players getPlayerList(){return players;}public static class Players{public final java.util.List<net.minecraft.server.level.ServerPlayer> list=new java.util.ArrayList<>();public java.util.List<net.minecraft.server.level.ServerPlayer> getPlayers(){return list;}}}')
java(L,'ServerLevel','''class ServerLevel extends net.minecraft.world.level.Level {
 public final net.minecraft.server.MinecraftServer server=new net.minecraft.server.MinecraftServer();public long time=100;public boolean live=true,loaded=true,terrain=true;public int clipCount,updates;public final java.util.Map<Integer,net.minecraft.world.entity.Entity> entities=new java.util.HashMap<>();public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> blocks=new java.util.HashMap<>();public final java.util.List<com.yourname.radaraddon.campaign.soldier.SiegeSoldier> friends=new java.util.ArrayList<>();
 public net.minecraft.server.MinecraftServer getServer(){return server;}public long getGameTime(){return time;}public net.minecraft.world.entity.Entity getEntity(int id){return entities.get(id);}public Chunks getChunkSource(){return new Chunks();}public class Chunks{public Object getChunkNow(int x,int z){return terrain?this:null;}}
 public void sendBlockUpdated(Object p,Object a,Object b,int f){updates++;}
 @SuppressWarnings("unchecked") public <T extends net.minecraft.world.entity.Entity> void getEntities(net.minecraft.world.level.entity.EntityTypeTest<net.minecraft.world.entity.Entity,T> type,net.minecraft.world.phys.AABB b,java.util.function.Predicate<T> pred,java.util.List<? super T> out,int max){for(var s:friends)if(pred.test((T)s)){out.add((T)s);if(out.size()>=max)break;}}
}''')
java('com.yourname.radaraddon.campaign.soldier','SiegeSoldier','class SiegeSoldier extends net.minecraft.world.entity.LivingEntity {private final java.util.UUID uuid=java.util.UUID.randomUUID();public java.util.UUID getUUID(){return uuid;}public net.minecraft.world.phys.AABB body=new net.minecraft.world.phys.AABB(new net.minecraft.world.phys.Vec3(0,0,5),new net.minecraft.world.phys.Vec3(1,2,6));public net.minecraft.world.phys.AABB getBoundingBox(){return body;}}')
java('com.yourname.radaraddon.campaign','CampaignSavedData','class CampaignSavedData {public static CampaignSavedData get(Object l){return new CampaignSavedData();}}')
java('com.yourname.radaraddon.campaign','CampaignIntel','class CampaignIntel {public static boolean exempt(CampaignSavedData d,net.minecraft.server.level.ServerPlayer p){return p.exempt;}}')
java('com.yourname.radaraddon','RadarAddonMod','class RadarAddonMod {public static Log LOGGER=new Log();public static class Log{public void warn(String s,Object...args){throw new AssertionError("unexpected production exception: "+java.util.Arrays.toString(args));}}}')
java('com.yourname.radaraddon.vs2','VsPhysics','''class VsPhysics {
 public static net.minecraft.world.phys.Vec3 velocity=net.minecraft.world.phys.Vec3.ZERO;
 public static boolean isLiveLevel(net.minecraft.world.level.Level l){return l instanceof net.minecraft.server.level.ServerLevel s&&s.live;}
 public static Object loadedShipById(net.minecraft.server.level.ServerLevel l,long id){return l.loaded&&id==42?Long.valueOf(id):null;}
 public static Object shipAt(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){var b=l.blocks.get(p);return b==null?null:Long.valueOf(b.ship);}
 public static long shipId(Object ship){return (Long)ship;}public static net.minecraft.world.phys.Vec3 pointVelocity(Object ship,net.minecraft.world.phys.Vec3 p){return velocity;}
}''')
java('com.yourname.radaraddon.vs2','VS2ReflectionHelper','class VS2ReflectionHelper {public static net.minecraft.server.level.ServerLevel resolveShipyardLevel(Object s,net.minecraft.server.level.ServerLevel l){return l;}}')
java('com.yourname.radaraddon.vs2','WorldShipRayClip','class WorldShipRayClip {public static boolean blocked;public static Hit clip(net.minecraft.server.level.ServerLevel l,Object a,Object b,long own){l.clipCount++;return new Hit(blocked);}public record Hit(boolean blocked){public boolean miss(){return !blocked;}}}')
java('com.yourname.radaraddon.world','ExistingBlockEntities','class ExistingBlockEntities {public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.blocks.get(p);}}')
java('com.yourname.radaraddon.crew','CrewShipScan','class CrewShipScan {public static int scans;public static boolean staleCell;public static void forEach(net.minecraft.server.level.ServerLevel l,Object ship,java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> f){scans++;for(var b:l.blocks.values())if(staleCell||b.ship==(Long)ship)f.accept(b);}}')
java('com.yourname.radaraddon.crew','CrewGun','class CrewGun {public static boolean owns;public static boolean crewOwnsMount(Object l,Object p){return owns;}}')
java(C,'WeaponAddress','record WeaponAddress(int entityId,java.util.UUID entityUuid,net.minecraft.core.BlockPos local){}')
java(C,'WeaponMount','''class WeaponMount {
 public final net.minecraft.world.level.block.entity.BlockEntity be;public final WeaponAddress address;public final net.minecraft.core.BlockPos original;public final net.minecraft.world.phys.Vec3 world;public long ship=42;
 public WeaponMount(net.minecraft.world.level.block.entity.BlockEntity b,WeaponAddress a,net.minecraft.core.BlockPos p,net.minecraft.world.phys.Vec3 w){be=b;address=a;original=p;world=w;}
 public net.minecraft.world.level.block.entity.BlockEntity blockEntity(){return be;}public WeaponAddress address(){return address;}public long motherShipId(){return ship;}public net.minecraft.world.level.Level level(){return be.getLevel();}public net.minecraft.core.BlockPos original(){return original;}public net.minecraft.world.level.block.state.BlockState state(){return be.state;}
 public net.minecraft.world.phys.Vec3 point(net.minecraft.world.phys.Vec3 p){return p.subtract(new net.minecraft.world.phys.Vec3(original.x(),original.y(),original.z())).add(world);}
}''')
java(C,'ContraptionWeapons','''class ContraptionWeapons {
 public static final java.util.List<WeaponMount> mounts=new java.util.ArrayList<>();public static WeaponMount current;public static int dirty;
 public static java.util.List<WeaponMount> all(Object l){return java.util.List.copyOf(mounts);}public static WeaponMount resolve(Object l,WeaponAddress a){return mounts.stream().filter(m->m.level()==l&&m.address().equals(a)).findFirst().orElse(null);}
 public static void run(WeaponMount m,Runnable r){call(m,()->{r.run();return null;});}public static <T>T call(WeaponMount m,java.util.function.Supplier<T> f){WeaponMount before=current;current=m;try{return f.get();}finally{current=before;}}
 public static boolean changed(net.minecraft.world.level.block.entity.BlockEntity b){for(var m:mounts)if(m.be==b){dirty++;return true;}return false;}
}''')
java(B,'BreadHmgBlock','class BreadHmgBlock {public static final Object FACING=new Object();}')
java(B,'BreadHmgGun','interface BreadHmgGun {Object operator();int belt();void setBelt(int n);long reloadUntil();void setReloadUntil(long t);java.util.List<String> items();double aimYaw();double aimPitch();void setAim(double y,double p);long lastShotTick();int fireIntervalTicks();}')
java(B,'BreadHmgCbcRound','class BreadHmgCbcRound {public static final float SPEED=8;public static final int LIFE=100;public static final double SPAWN_AHEAD=.2;}')
java(B,'BreadHmgAmmo','class BreadHmgAmmo {public static int boxes(java.util.List<String> items){return items.size();}}')
java(B,'BreadHmgAim','''class BreadHmgAim {
 public static net.minecraft.core.BlockPos lastPos;
 public static net.minecraft.world.phys.Vec3[] pose(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.core.Direction f,double yaw,double pitch){lastPos=p;var b=new net.minecraft.world.phys.Vec3(p.x(),p.y(),p.z());var m=com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.current;if(m!=null)b=m.point(b);var d=BreadHmgRules.dir(f.toYRot(),yaw,pitch);return new net.minecraft.world.phys.Vec3[]{b,new net.minecraft.world.phys.Vec3(d[0],d[1],d[2])};}
 public static net.minecraft.world.phys.Vec3 toBuilt(Object l,Object p,net.minecraft.world.phys.Vec3 d){return d;}
}''')
java(B,'BreadHmgFire','''class BreadHmgFire {
 public static int calls;public static boolean accepted=true;public static net.minecraft.core.BlockPos lastPos;
 public static boolean fire(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState state,net.minecraft.world.level.block.entity.BlockEntity be){calls++;lastPos=p;if(!accepted)return false;var gun=(com.yourname.radaraddon.ai.ground.secondary.TestHmg)be;gun.rounds--;gun.shot=l.time;return true;}
}''')
java('com.yourname.radaraddon.bread.world.inventory','HeavymachinegunguiMenu','class HeavymachinegunguiMenu {public net.minecraft.world.level.block.entity.BlockEntity block;public HeavymachinegunguiMenu(net.minecraft.world.level.block.entity.BlockEntity b){block=b;}}')
java(R,'RcwsStationBlockEntity','''class RcwsStationBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public static final int MG_BOX=250;public int ammo=5,left,shots,begin,end;public boolean manual,accepted=true;public net.minecraft.world.phys.Vec3 muzzle=net.minecraft.world.phys.Vec3.ZERO,look=new net.minecraft.world.phys.Vec3(0,0,1);
 public RcwsStationBlockEntity(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,String id){super(l,p,id);}public boolean heavy(){return false;}public net.minecraft.world.phys.Vec3 worldMuzzle(){return muzzle;}public net.minecraft.world.phys.Vec3 worldLook(){return look;}public boolean loadGun(int n){if(ammo>0||n<=0)return false;ammo=n;return true;}public int gunAmmo(){return ammo;}public int gunLeft(){return left;}public void fireGun(net.minecraft.server.level.ServerLevel l,Object owner){if(accepted){ammo--;shots++;left=2;}}
}''')
java(R,'RcwsCrewControl','class RcwsCrewControl {public static boolean manual(RcwsStationBlockEntity s){return s.manual;}public static void begin(RcwsStationBlockEntity s,Object l){s.begin++;}public static void end(RcwsStationBlockEntity s,Object l){s.end++;}public static void service(RcwsStationBlockEntity s){}public static boolean aim(RcwsStationBlockEntity s,Object l,net.minecraft.world.phys.Vec3 point,long t){s.look=point.subtract(s.worldMuzzle()).normalize();return true;}}')
java(T,'GroundObs','class GroundObs {public long id;public int kind;public GroundObs(long i,int k){id=i;kind=k;}}')
java(T,'GroundPicture','class GroundPicture {public double hp=1;}')
java(T,'GroundMemory','class GroundMemory {public GroundTrack track;public GroundTrack target(){return track;}}')
java(T,'GroundOrder','class GroundOrder {public long aimId;public boolean coax;}')
java(T,'GroundPlanner','class GroundPlanner {public boolean lane=true;public boolean laneClear(GroundPicture p,double x,double z){return lane;}}')
java(T,'GroundTactician','class GroundTactician {public GroundMemory memory=new GroundMemory();public GroundOrder order=new GroundOrder();public GroundPlanner planner=new GroundPlanner();public GroundTacRules rules=new GroundTacRules();}')
java(G+'.secondary','TestHmg','''class TestHmg extends net.minecraft.world.level.block.entity.BlockEntity implements com.yourname.radaraddon.bread.block.BreadHmgGun {
 public int rounds=5;public long reload=Long.MIN_VALUE,shot=Long.MIN_VALUE;public Object owner;public double yaw,pitch;public java.util.List<String> boxes=new java.util.ArrayList<>();
 public TestHmg(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,String id){super(l,p,id);}public Object operator(){return owner;}public int belt(){return rounds;}public void setBelt(int n){rounds=n;}public long reloadUntil(){return reload;}public void setReloadUntil(long t){reload=t;}public java.util.List<String> items(){return boxes;}public double aimYaw(){return yaw;}public double aimPitch(){return pitch;}public void setAim(double y,double p){yaw=y;pitch=p;}public long lastShotTick(){return shot;}public int fireIntervalTicks(){return 3;}
}''')

java(G+'.secondary','GroundTankAps','class GroundTankAps {public static int calls,releases;public static boolean supported(net.minecraft.world.level.block.entity.BlockEntity be){return be!=null&&be.getBlockState().id.equals("radaraddon:aps_type_1_green");}public static void service(net.minecraft.server.level.ServerLevel l,long ship,net.minecraft.world.level.block.entity.BlockEntity b,com.yourname.radaraddon.contraption.weapon.WeaponMount m,long now){calls++;}public static void release(net.minecraft.world.level.block.entity.BlockEntity b){if(b!=null)releases++;}}')
java(G+'.secondary','GroundUr77Guns','class GroundUr77Guns {public static int calls;public static boolean supported(net.minecraft.world.level.block.entity.BlockEntity be){return be!=null&&be.getBlockState().id.equals("radaraddon:ur77_launcher");}public static boolean service(net.minecraft.server.level.ServerLevel l,long ship,net.minecraft.world.level.block.entity.BlockEntity b,com.yourname.radaraddon.contraption.weapon.WeaponMount m,net.minecraft.world.phys.Vec3 target,net.minecraft.world.phys.Vec3 velocity,long now){calls++;return target!=null;}}')
