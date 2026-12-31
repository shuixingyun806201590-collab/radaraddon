"""Actual native chase lifetime/tickets and extracted crew trigger/ammo methods.

Minecraft worlds, entities, network, VS conversion and weapon backends are doubles.
No real chunk-loading, flight, graphics or multiplayer-runtime claim.
"""
from pathlib import Path
import shutil, subprocess, tempfile
from test_crew_optical import S as BASE, JAVA, P
from test_crew_fixed_native import method

S={k:BASE[k] for k in ['net/minecraft/nbt/CompoundTag.java','net/minecraft/world/phys/Vec3.java','net/minecraft/core/BlockPos.java']}
def stub(path,body):S[path+'.java']='package '+path.rsplit('/',1)[0].replace('/','.')+';\n'+body
stub('net/minecraft/server/level/TicketType','public class TicketType<T>{public static <T> TicketType<T> create(String s,java.util.Comparator<T> c,int ttl){if(ttl!=40)throw new AssertionError("ticket timeout");return new TicketType<>();}}')
stub('net/minecraft/world/level/ChunkPos','public class ChunkPos {public final int x,z;public ChunkPos(int x,int z){this.x=x;this.z=z;}public long toLong(){return ((long)x<<32)^(z&0xffffffffL);}public int hashCode(){return Long.hashCode(toLong());}public boolean equals(Object o){return o instanceof ChunkPos p&&x==p.x&&z==p.z;}}')
stub('net/minecraft/server/level/ServerLevel','''import java.util.*;import net.minecraft.world.entity.Entity;import net.minecraft.world.level.ChunkPos;
public class ServerLevel {
 public boolean live=true;public long time=100;public final Map<Integer,Entity> entities=new HashMap<>();
 public static final Map<UUID,ServerPlayer> players=new HashMap<>();public final Tickets tickets=new Tickets();
 public long getGameTime(){return time;}public Entity getEntity(int id){return entities.get(id);}
 public ServerLevel getServer(){return this;}public ServerLevel getPlayerList(){return this;}public ServerPlayer getPlayer(UUID id){return players.get(id);}
 public Tickets getChunkSource(){return tickets;}public static class Tickets {
  public final Set<Long> held=new HashSet<>();public int adds,drops;
  public void addRegionTicket(Object t,ChunkPos p,int radius,ChunkPos v,boolean force){if(radius!=4||!force)throw new AssertionError("ticket contract");held.add(p.toLong());adds++;}
  public void removeRegionTicket(Object t,ChunkPos p,int radius,ChunkPos v,boolean force){held.remove(p.toLong());drops++;}
 }}''')
stub('net/minecraft/world/entity/Entity','''public class Entity {public int id;public double x,y,z;public boolean alive=true,removed;public int manual;
 public Entity(int id,double x,double z){this.id=id;this.x=x;this.z=z;}public boolean isAlive(){return alive;}public boolean isRemoved(){return removed;}
 public double getX(){return x;}public double getY(){return y;}public double getZ(){return z;}public int getId(){return id;}public float getBbHeight(){return 1;}
 public net.minecraft.world.phys.Vec3 getDeltaMovement(){return new net.minecraft.world.phys.Vec3(0,0,1);}public net.minecraft.world.phys.Vec3 getLookAngle(){return getDeltaMovement();}}''')
stub('net/minecraft/server/level/ServerPlayer','''public class ServerPlayer extends net.minecraft.world.entity.Entity {
 public final java.util.UUID uuid=java.util.UUID.randomUUID();public ServerLevel world;public boolean spectator;public int packets,dead;public Object seat;
 public final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();
 public ServerPlayer(ServerLevel l){super(100,0,0);world=l;ServerLevel.players.put(uuid,this);}
 public ServerLevel serverLevel(){return world;}public ServerLevel level(){return world;}public java.util.UUID getUUID(){return uuid;}
 public boolean isSpectator(){return spectator;}public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}public Object getVehicle(){return seat;}
 public void displayClientMessage(Object c,boolean b){}
}''')
stub('net/minecraft/util/Mth','public class Mth {public static int floor(double v){return (int)Math.floor(v);}public static double atan2(double a,double b){return Math.atan2(a,b);}}')
stub(P+'vs2/VsPhysics','public class VsPhysics {public static boolean isLiveLevel(net.minecraft.server.level.ServerLevel l){return l!=null&&l.live;}public static Object shipAt(Object l,Object p){return 1L;}public static long shipId(Object s){return (Long)s;}}')
stub(P+'vs2/VS2ReflectionHelper','public class VS2ReflectionHelper {public static net.minecraft.world.phys.Vec3 worldPosForFlightTicket(Object l,double x,double y,double z){return new net.minecraft.world.phys.Vec3(x,y,z);}public static boolean chunkRegionTouchesShipyard(Object l,int x,int z,int r){return false;}}')
stub(P+'client/AgentDebugLog','public class AgentDebugLog {}')
stub(P+'guidance/LaserSpotGuidance','public class LaserSpotGuidance {public static void setManualAim(net.minecraft.world.entity.Entity e,double x,double y,double z){e.manual++;}}')
stub(P+'WeaponFlightChunkSupport','public class WeaponFlightChunkSupport {public static int pulses;public static void pulse(Object l,Object e){pulses++;}}')
stub(P+'network/MissileChaseStatePacket','public record MissileChaseStatePacket(boolean live){public static MissileChaseStatePacket dead(){return new MissileChaseStatePacket(false);}public static MissileChaseStatePacket alive(int id,double x,double y,double z,float yaw,float pitch){return new MissileChaseStatePacket(true);}}')
stub(P+'network/RadarAddonNetwork','public class RadarAddonNetwork {public static void sendToClient(net.minecraft.server.level.ServerPlayer p,MissileChaseStatePacket m){p.packets++;if(!m.live())p.dead++;}}')
stub('net/minecraft/network/chat/Component','public class Component {public static Component translatable(String s){return new Component();}}')
stub(P+'crew/CrewSeatEntity','public record CrewSeatEntity(net.minecraft.core.BlockPos seatPos,int seatRole){}')
S[P+'crew/CrewSeatAssign.java']=BASE[P+'crew/CrewSeatAssign.java']
stub(P+'crew/CrewGunReadout','public record CrewGunReadout(boolean ready,int reason){}')
stub(P+'crew/CrewGunBackend','''public class CrewGunBackend {
 public static final CrewGunBackend NONE=new CrewGunBackend();public int fires,selections;public boolean he,locked,pending;
 public boolean present(Object l,Object s){return true;}public boolean supportsAmmoSelection(Object l,Object s){return true;}public int owner(Object l,Object s){return 0;}
 public boolean ammoLocked(Object l,Object s){return locked;}public int[] rounds(Object l,Object s,long n){return new int[]{5,5,0};}
 public void he(Object l,Object s,boolean b){he=b;selections++;}public boolean selectedHe(Object l,Object s){return he;}
 public boolean firePending(Object l,Object s){return pending;}public CrewGunReadout readout(Object l,Object s){return new CrewGunReadout(true,0);}
 public boolean fire(Object l,Object s,long n){fires++;return true;}}
''')
stub(P+'crew/CrewGunSession','public class CrewGunSession {public CrewGunBackend backend=new CrewGunBackend();public long weaponEpoch=1,ammoRequestAt=-1,pendingSince=Long.MIN_VALUE;public int fireSeen,ammoSeen;public boolean wantHe;}')
stub(P+'crew/CrewGunCand','public record CrewGunCand(net.minecraft.server.level.ServerPlayer player){public net.minecraft.server.level.ServerLevel level(){return player.serverLevel();}public Object ship(){return 1L;}}')
stub(P+'crew/CrewGunIntent','public record CrewGunIntent(int fireSeq,int ammoSeq,boolean view){}')
stub(P+'crew/CrewGunLast','public record CrewGunLast(long shipId,long at,CrewGunIntent intent){}')
stub(P+'crew/CrewGunRules','''public class CrewGunRules {public static final int OWNER_FREE=0,FW_FIRE=1,FW_EXPIRED=2,INTENT_FRESH=12;
 public static boolean pressed(int a,int b){return b>a;}public static boolean ammoToggle(boolean he,int a,int b){return !he;}
 public static int fireWindow(long since,long now,boolean ready){return since==Long.MIN_VALUE?0:ready?1:2;}}''')
stub(P+'crew/CrewAmmoStore','public class CrewAmmoStore {public static int[] counts(Object l,Object s,long n,boolean b){return new int[]{5,5,0};}}')
stub(P+'crew/CrewSeats','public class CrewSeats {public static void log(Object...args){}}')
stub(P+'crew/CrewOpticalStations','public class CrewOpticalStations {public static boolean controls(Object p,long ship,long epoch){return false;}}')
# New exact vehicle sessions are a separate path; legacy regression keeps explicit authority/index/network boundaries.
S['net/minecraft/world/entity/Entity.java']=S['net/minecraft/world/entity/Entity.java'].replace('public int id;', 'public java.util.UUID uuid=java.util.UUID.randomUUID();public net.minecraft.server.level.ServerLevel world;public java.util.UUID getUUID(){return uuid;}public net.minecraft.server.level.ServerLevel level(){return world;}public net.minecraft.world.phys.Vec3 position(){return new net.minecraft.world.phys.Vec3(x,y,z);}public int id;')
S[P+'vs2/VsPhysics.java']=S[P+'vs2/VsPhysics.java'].replace('public static boolean isLiveLevel','public static net.minecraft.world.phys.Vec3 viewerPosition(net.minecraft.server.level.ServerPlayer p){return p.position();}public static boolean isLiveLevel')
stub(P+'crew/CrewFlightAccess','public class CrewFlightAccess {public static boolean valid(net.minecraft.server.level.ServerPlayer p,long s,java.util.UUID g){return false;}}')
stub(P+'munitions/ChaseableMunitions','public class ChaseableMunitions {public static boolean isChaseable(net.minecraft.world.entity.Entity e){return false;}}')
stub(P+'crew/CrewFlightOrigins','public class CrewFlightOrigins {public static boolean belongs(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,long s){return false;}}')
stub(P+'ActiveMissileIndex','public class ActiveMissileIndex {public static net.minecraft.world.entity.Entity resolve(net.minecraft.server.level.ServerLevel l,java.util.UUID u){return null;}}')
stub(P+'flight/MunitionKinematics','public class MunitionKinematics {public static net.minecraft.world.phys.Vec3 worldPos(net.minecraft.world.entity.Entity e){return e.position();}public static net.minecraft.world.phys.Vec3 worldDelta(net.minecraft.world.entity.Entity e){return e.getDeltaMovement();}}')
stub('net/minecraftforge/network/PacketDistributor','public class PacketDistributor {public static final PacketDistributor PLAYER=new PacketDistributor();public Object with(java.util.function.Supplier<?> s){return s.get();}}')
stub(P+'crew/CrewNetwork','public class CrewNetwork {public static final CrewNetwork CHANNEL=new CrewNetwork();public void send(Object p,Object m){throw new AssertionError("legacy session sent crew pose");}}')
stub(P+'crew/CrewFlightPosePacket','public record CrewFlightPosePacket(long ship,long request,java.util.UUID id,com.yourname.radaraddon.network.MissileChaseStatePacket pose){}')

gun=(JAVA/(P+'crew/CrewGun.java')).read_text(encoding='utf-8')
methods='\n'.join(method(gun,k) for k in ['public static void selectAmmo(ServerPlayer p, long','private static int triggerAndAmmo('])
viewers=gun[gun.index('List<CrewGunCand> viewers = new ArrayList<>();',gun.index('private static void step(')):gun.index('@Nullable CrewGunCand ctl = null;',gun.index('private static void step('))]
stub(P+'crew/CrewFlightProbe','''import java.util.*;import net.minecraft.server.level.*;import net.minecraft.network.chat.Component;import com.yourname.radaraddon.vs2.VsPhysics;
public class CrewFlightProbe {public static final Map<Long,CrewGunSession> SESSIONS=new HashMap<>();public static final Map<UUID,CrewGunLast> INTENTS=new HashMap<>();
'''+methods+'''public static int trigger(CrewGunSession s,ServerPlayer p,int fire,int ammo){return triggerAndAmmo(1,s,new CrewGunCand(p),new CrewGunIntent(fire,ammo,true),new int[]{5,5,0},p.serverLevel().time);}
public static List<CrewGunCand> viewers(List<CrewGunCand> cands,long shipId,long now){'''+viewers+'return viewers;}}')

TEST='''package com.yourname.radaraddon;
import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import com.yourname.radaraddon.crew.*;import java.util.*;
public class CrewFlightTest {
 static int checks;static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static boolean chasing(ServerPlayer p){return MissileChaseChunkSupport.isChasingPlayer(p);}
 static void start(ServerPlayer p,int id){MissileChaseChunkSupport.start(p.world,p,id);}
 public static void main(String[] args){
  var a=new ServerLevel();var b=new ServerLevel();var p=new ServerPlayer(a);var q=new ServerPlayer(b);
  var e=new Entity(7,32,48);a.entities.put(7,e);b.entities.put(7,new Entity(7,64,80));
  p.data.putBoolean("missile_chase_cam",true);ok(!chasing(p),"stale NBT is not authority");
  MissileChaseChunkSupport.start(a,null,7);MissileChaseChunkSupport.start(b,p,7);ok(!chasing(p),"wrong world start rejected");
  start(p,7);start(q,7);ok(chasing(p)&&chasing(q)&&a.tickets.held.size()==1&&b.tickets.held.size()==1,"both worlds own tickets");
  MissileChaseChunkSupport.tickLevel(b);ok(chasing(p)&&a.tickets.drops==0,"other world tick must not remove first session");
  MissileChaseChunkSupport.notifyDestroyed(b,7);ok(chasing(p)&&!chasing(q)&&b.tickets.held.isEmpty(),"same entity id destruction stays in world");
  start(q,7);int beforeLeave=b.tickets.drops;
  MissileChaseChunkSupport.notifyDestroyed(b,7,true);
  ok(!chasing(q)&&!q.data.getBoolean("missile_chase_cam")&&b.tickets.drops==beforeLeave,"leave notifies now without ticket IO");
  MissileChaseChunkSupport.tickLevel(a);ok(b.tickets.drops==beforeLeave,"wrong dimension cannot drain");
  MissileChaseChunkSupport.tickLevel(b);ok(b.tickets.drops==beforeLeave+1&&b.tickets.held.isEmpty(),"deferred drop on owning tick");
  start(q,7);MissileChaseChunkSupport.notifyDestroyed(b,7,true);start(q,7);
  MissileChaseChunkSupport.tickLevel(b);ok(b.tickets.drops==beforeLeave+1&&b.tickets.held.size()==1,"replacement keeps shared ticket");
  MissileChaseChunkSupport.releaseAllIn(b);ok(chasing(p)&&!chasing(q)&&!q.data.getBoolean("missile_chase_cam"),"world unload owns only its sessions");
  int drops=a.tickets.drops;p.world=b;start(p,7);ok(a.tickets.drops==drops+1&&a.tickets.held.isEmpty()&&chasing(p),"replacement drops old world ticket");
  MissileChaseChunkSupport.release(a,p.uuid);ok(b.tickets.held.isEmpty()&&!chasing(p)&&!p.data.getBoolean("missile_chase_cam"),"release with caller world drops actual owner ticket");
  p.world=a;start(p,7);a.time=260;ok(chasing(p),"pulse freshness inclusive");a.time=261;ok(!chasing(p),"stale input cannot claim turret");
  MissileChaseChunkSupport.tickLevel(a);ok(a.tickets.held.isEmpty(),"stale tick releases ticket");
  start(p,7);a.time--;ok(!chasing(p),"clock rollback cannot retain authority");MissileChaseChunkSupport.tickLevel(a);ok(a.tickets.held.isEmpty(),"rollback releases");
  start(p,7);p.spectator=true;ok(!chasing(p),"spectator cannot hold controls");MissileChaseChunkSupport.tickLevel(a);ok(a.tickets.held.isEmpty()&&!p.data.getBoolean("missile_chase_cam"),"spectator cleanup");p.spectator=false;
  start(p,7);p.world=b;ok(!chasing(p),"world transfer immediately loses authority");MissileChaseChunkSupport.tickLevel(a);ok(a.tickets.held.isEmpty(),"departed world cleans ticket");p.world=a;
  start(p,7);p.alive=false;MissileChaseChunkSupport.tickLevel(a);ok(!chasing(p)&&a.tickets.held.isEmpty(),"death releases own ticket");p.alive=true;
  start(p,7);p.world=b;MissileChaseChunkSupport.clientPulse(b,p,7);ok(chasing(p)&&a.tickets.held.isEmpty()&&b.tickets.held.size()==1,"heartbeat after transfer rebinds actual world");
  MissileChaseChunkSupport.clientPulse(a,p,7);ok(chasing(p)&&a.tickets.held.isEmpty(),"wrong world heartbeat cannot move session");
  MissileChaseChunkSupport.release(b,p.uuid);p.world=a;
  start(p,7);ServerLevel.players.remove(p.uuid);MissileChaseChunkSupport.tickLevel(a);ok(a.tickets.held.isEmpty()&&!chasing(p),"disconnect releases ticket");ServerLevel.players.put(p.uuid,p);
  a.live=false;start(p,7);ok(!chasing(p)&&a.tickets.held.isEmpty(),"fake world rejected");a.live=true;
  start(p,7);e.x=96;MissileChaseChunkSupport.tickLevel(a);ok(a.tickets.held.contains(new net.minecraft.world.level.ChunkPos(6,3).toLong())&&a.tickets.held.size()==1,"moving target replaces ticket");
  MissileChaseChunkSupport.setSessionAim(p.uuid,1,0,0);MissileChaseChunkSupport.tickLevel(a);ok(e.manual==1&&WeaponFlightChunkSupport.pulses>0,"native steering and flight lease retained");
  e.x=8193;MissileChaseChunkSupport.tickLevel(a);ok(!chasing(p)&&a.tickets.held.isEmpty(),"native range exit retained");e.x=32;
  start(p,99);for(int i=0;i<198;i++){a.time++;MissileChaseChunkSupport.clientPulse(a,p,-1);MissileChaseChunkSupport.tickLevel(a);}
  ok(chasing(p)&&a.tickets.held.size()==1,"missing entity grace retained through 199 ticks");a.time++;MissileChaseChunkSupport.clientPulse(a,p,-1);MissileChaseChunkSupport.tickLevel(a);
  ok(!chasing(p)&&a.tickets.held.isEmpty(),"missing entity grace expires at 200");
  var s=new CrewGunSession();CrewFlightProbe.SESSIONS.put(1L,s);p.seat=new CrewSeatEntity(new net.minecraft.core.BlockPos(0,0,0),1);q.world=a;
  start(p,7);CrewFlightProbe.selectAmmo(p,1,1);CrewFlightProbe.trigger(s,p,5,6);
  ok(s.backend.selections==0&&s.backend.fires==0,"actual crew trigger and ammo reject live chase");
  ok(s.fireSeen==5&&s.ammoSeen==6&&s.pendingSince==Long.MIN_VALUE,"chase consumes old trigger edges");
  var pc=new CrewGunCand(p);var qc=new CrewGunCand(q);for(var c:List.of(pc,qc))CrewFlightProbe.INTENTS.put(c.player().uuid,new CrewGunLast(1,a.time,new CrewGunIntent(5,6,true)));
  var viewers=CrewFlightProbe.viewers(List.of(pc,qc),1,a.time);ok(viewers.size()==1&&viewers.get(0)==qc,"other crew can control while operator chases");
  MissileChaseChunkSupport.release(a,p.uuid);CrewFlightProbe.trigger(s,p,5,6);ok(s.backend.fires==0&&s.backend.selections==0,"old inputs not replayed after chase");
  CrewFlightProbe.trigger(s,p,6,7);ok(s.backend.fires==1&&s.backend.selections==1,"fresh trigger and ammo work after release");
  a.time++;s.backend.locked=true;CrewFlightProbe.selectAmmo(p,1,0);ok(s.backend.selections==1,"native loading ammo lock retained");
  System.out.println("PASS "+checks+" native world/ticket/crew-input checks; explicit engine and backend boundaries");
 }
}'''

def main():
 files={**S,P+'CrewFlightTest.java':TEST}
 for name in ['MissileChaseChunkSupport','MissileChaseSession']:files[P+name+'.java']=(JAVA/(P+name+'.java')).read_text(encoding='utf-8')
 javac=shutil.which('javac');java=str(Path(javac).with_name('java.exe'))
 with tempfile.TemporaryDirectory(prefix='crew-flight-') as tmp:
  out=Path(tmp);paths=[]
  for path,body in files.items():
   f=out/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
  def compile(paths):
   r=subprocess.run([javac,'-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
  run=[java,'-cp',str(out/'classes'),'com.yourname.radaraddon.CrewFlightTest'];compile(paths)
  r=subprocess.run(run,cwd=out,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
  mutations=[('MissileChaseChunkSupport','if (en.getValue().level != level) continue;',''),('MissileChaseChunkSupport','s.level != level || s.entityId != entityId','s.entityId != entityId'),('MissileChaseChunkSupport','if (s.level != level) continue;',''),('MissileChaseChunkSupport','dropChaseTicket(prev.level, prev.ticketPos);','dropChaseTicket(level, prev.ticketPos);'),('MissileChaseChunkSupport',' && now-s.lastClientPulse<=STALE_TICKS',''),('crew/CrewFlightProbe',' || com.yourname.radaraddon.MissileChaseChunkSupport.isChasingPlayer(ctl.player())',''),('crew/CrewFlightProbe',' || com.yourname.radaraddon.MissileChaseChunkSupport.isChasingPlayer(p)',''),('crew/CrewFlightProbe','&& !com.yourname.radaraddon.MissileChaseChunkSupport.isChasingPlayer(c.player())','')]
  for name,old,new in mutations:
   key=P+name+'.java';f=out/key;assert old in files[key],old;f.write_text(files[key].replace(old,new,1),encoding='utf-8');compile([str(f)])
   r=subprocess.run(run,cwd=out,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(name,old,r.stdout,r.stderr);print('KILLED',old)
   f.write_text(files[key],encoding='utf-8');compile([str(f)])
if __name__=='__main__':main()
