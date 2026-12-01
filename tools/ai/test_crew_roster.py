"""Execute actual vehicle flight service, origins, seat access and native exact-camera sessions.
Engine/world/index/VS/transport are explicit fixtures. Real codec/NBT checks are separate.
"""
from pathlib import Path
import re,shutil,subprocess,tempfile
from test_crew_flight import S as BASE,JAVA,P
S=dict(BASE)
def stub(path,body):S[path+'.java']='package '+path.rsplit('/',1)[0].replace('/','.')+';\n'+body
stub('net/minecraft/nbt/ListTag','public class ListTag extends java.util.ArrayList<CompoundTag>{public CompoundTag getCompound(int i){return get(i);}}')
S['net/minecraft/nbt/CompoundTag.java']=S['net/minecraft/nbt/CompoundTag.java'].replace('public class CompoundTag {','public class CompoundTag {public ListTag getList(String k,int type){Object o=m.get(k);return o instanceof ListTag l?l:new ListTag();}')
stub('net/minecraft/world/level/saveddata/SavedData','public abstract class SavedData {public boolean dirty;public void setDirty(){dirty=true;}public abstract net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag n);}')
stub('net/minecraft/network/chat/Component','public record Component(String value){public String getString(){return value;}public static Component literal(String s){return new Component(s);}public static Component translatable(String s){return literal(s);}}')
S['net/minecraft/nbt/CompoundTag.java']=S['net/minecraft/nbt/CompoundTag.java'].replace('public void put(String k,CompoundTag v)', 'public void put(String k,Object v)')
S['net/minecraft/world/entity/Entity.java']=S['net/minecraft/world/entity/Entity.java'].replace('public int id;', '''public final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();public boolean follow=true;public double vx,vy,vz=1;
 public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}public net.minecraft.network.chat.Component getName(){return net.minecraft.network.chat.Component.literal("round "+id);}public int id;''').replace('new net.minecraft.world.phys.Vec3(0,0,1)','new net.minecraft.world.phys.Vec3(vx,vy,vz)')
S['net/minecraft/server/level/ServerLevel.java']=S['net/minecraft/server/level/ServerLevel.java'].replace('public boolean live=true;', '''public static ServerLevel root;public boolean loaded=true,campaign;public int role=1;public long ship=1;public boolean live=true;
 public final Storage storage=new Storage();public boolean isSameThread(){return true;}public ServerLevel overworld(){return root==null?this:root;}public Storage getDataStorage(){return storage;}
 public boolean hasChunkAt(Object pos){return loaded;}public State getBlockState(Object pos){return new State(new com.yourname.radaraddon.crew.CrewSeatBlock(role));}public record State(Object getBlock) {public Object getBlock(){return getBlock;}}
 public static class Storage{public final Map<String,net.minecraft.world.level.saveddata.SavedData> data=new HashMap<>();@SuppressWarnings("unchecked")public <T extends net.minecraft.world.level.saveddata.SavedData>T computeIfAbsent(java.util.function.Function<net.minecraft.nbt.CompoundTag,T> load,java.util.function.Supplier<T> create,String key){return (T)data.computeIfAbsent(key,k->create.get());}}
''').replace('public ServerLevel getServer(){return this;}','public ServerLevel getServer(){return root==null?this:root;}')
S['net/minecraft/server/level/ServerPlayer.java']=S['net/minecraft/server/level/ServerPlayer.java'].replace('public Object seat;', 'public Object seat;public final java.util.List<Object> sent=new java.util.ArrayList<>();public net.minecraft.world.phys.Vec3 eye=new net.minecraft.world.phys.Vec3(0,0,0);')
stub('net/minecraft/world/level/Level','public class Level {}')
S['net/minecraft/server/level/ServerLevel.java']=S['net/minecraft/server/level/ServerLevel.java'].replace('public class ServerLevel {','public class ServerLevel extends net.minecraft.world.level.Level {')
S['net/minecraft/world/entity/Entity.java']=S['net/minecraft/world/entity/Entity.java'].replace('public net.minecraft.server.level.ServerLevel level()', 'public net.minecraft.world.level.Level level()')
stub('net/minecraftforge/server/ServerLifecycleHooks','public class ServerLifecycleHooks {public static net.minecraft.server.level.ServerLevel getCurrentServer(){return net.minecraft.server.level.ServerLevel.root;}}')
stub(P+'crew/CrewSeatBlock','public record CrewSeatBlock(int role){}')
stub(P+'crew/backend/CrewCampaignUnits','public class CrewCampaignUnits {public static boolean campaignUnit(net.minecraft.server.level.ServerLevel l,long id){return l.campaign;}}')
stub(P+'vs2/VsPhysics','''public class VsPhysics {public static boolean isLiveLevel(net.minecraft.server.level.ServerLevel l){return l!=null&&l.live;}
 public static Object shipAt(Object l,Object p){long id=((net.minecraft.server.level.ServerLevel)l).ship;return id<=0?null:id;}public static long shipId(Object s){return (Long)s;}
 public static net.minecraft.world.phys.Vec3 viewerPosition(net.minecraft.server.level.ServerPlayer p){return p.eye;}}''')
S[P+'crew/CrewGunRules.java']=S[P+'crew/CrewGunRules.java']
stub(P+'crew/CrewRules','public class CrewRules {public static boolean inWorld(double x,double z){return Math.abs(x)<8e6&&Math.abs(z)<8e6;}}')
stub(P+'BreadMissileVsSafety','public class BreadMissileVsSafety {public static long launchShipId(net.minecraft.world.entity.Entity e){return e.data.getLong("launch_ship");}}')
stub(P+'combat/LaunchIdentity','public class LaunchIdentity {public static long hostShip(net.minecraft.world.entity.Entity e){return e.data.getLong("host");}public static long fromShip(net.minecraft.world.entity.Entity e){return e.data.getLong("from");}}')
stub(P+'munitions/ChaseableMunitions','public class ChaseableMunitions {public static boolean isChaseable(net.minecraft.world.entity.Entity e){return e.follow;}}')
stub(P+'ActiveMissileIndex','''import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;
public class ActiveMissileIndex {
 public static final Map<ServerLevel,Map<UUID,ActiveMissileSnap>> rows=new IdentityHashMap<>();public static final Map<ServerLevel,Map<UUID,Entity>> logical=new IdentityHashMap<>();
 public static List<ActiveMissileSnap> all(ServerLevel l){return new ArrayList<>(rows.getOrDefault(l,Map.of()).values());}
 public static void put(ServerLevel l,Entity e){rows.computeIfAbsent(l,k->new HashMap<>()).put(e.getUUID(),new ActiveMissileSnap(e.getUUID(),e.position(),l.time));}
 public static Entity resolve(ServerLevel l,UUID id){var virtual=logical.getOrDefault(l,Map.of()).get(id);if(virtual!=null)return virtual;for(var e:l.entities.values())if(e.getUUID().equals(id))return e;return null;}
}''')
stub(P+'crew/CrewNetwork','public class CrewNetwork {public static final CrewNetwork CHANNEL=new CrewNetwork();public void send(Object p,Object m){((net.minecraft.server.level.ServerPlayer)p).sent.add(m);}}')
packet=(JAVA/(P+'network/MissileChaseStatePacket.java')).read_text(encoding='utf-8');packet=packet[:packet.index('    public static void encode(')]+'}\n';packet=re.sub(r'^import .*;\s*$', '',packet,flags=re.M)
S[P+'network/MissileChaseStatePacket.java']=packet
S[P+'network/RadarAddonNetwork.java']=S[P+'network/RadarAddonNetwork.java'].replace('!m.live()','!m.alive')
names=['ActiveMissileSnap','MissileChaseChunkSupport','MissileChaseSession','crew/CrewFlightOrigins','crew/CrewFlightAccess','crew/CrewFlightOption','crew/CrewFlightWindow','crew/CrewFlights']
FILES={P+n+'.java':(JAVA/(P+n+'.java')).read_text(encoding='utf-8')for n in names}
for n in ['CrewFlightPacket','CrewFlightPagePacket','CrewFlightEnterPacket','CrewFlightPosePacket']:
 s=(JAVA/(P+'crew/'+n+'.java')).read_text(encoding='utf-8');s=s[:s.index('    public static void encode(')]+'}\n';s=re.sub(r'^import .*;\s*$', '',s,flags=re.M)
 s=s.replace('package com.yourname.radaraddon.crew;','package com.yourname.radaraddon.crew;\nimport java.util.*;import net.minecraft.network.chat.Component;import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.network.MissileChaseStatePacket;')
 FILES[P+'crew/'+n+'.java']=s
TEST='''package com.yourname.radaraddon.crew;
import com.yourname.radaraddon.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.nbt.*;import net.minecraft.world.phys.*;import java.util.*;
public class CrewRosterTest {
 static int checks;static long request;static void ok(boolean b,String msg){checks++;if(!b)throw new AssertionError(msg);}
 static void ask(ServerPlayer p,int action,int page,UUID id){p.world.time+=5;CrewFlights.handle(p,new CrewFlightPacket(1,++request,action,page,id==null?CrewFlightOrigins.INITIAL:id));}
 static Object last(ServerPlayer p){return p.sent.get(p.sent.size()-1);}
 static Entity round(ServerLevel l,int id,long ship){var e=new Entity(id,id*8,0);e.world=l;e.uuid=new UUID(0,id);e.data.putLong("launch_ship",ship);CrewFlightOrigins.stamp(e);l.entities.put(id,e);ActiveMissileIndex.put(l,e);return e;}
 static void fresh(ServerLevel l){for(var e:l.entities.values())ActiveMissileIndex.put(l,e);for(var e:ActiveMissileIndex.logical.getOrDefault(l,Map.of()).values())ActiveMissileIndex.put(l,e);}
 public static void main(String[] args){
  var a=new ServerLevel();ServerLevel.root=a;var b=new ServerLevel();var p=new ServerPlayer(a);p.seat=new CrewSeatEntity(new net.minecraft.core.BlockPos(0,0,0),1);
  for(int i=1;i<=25;i++)round(a,i,1);round(a,50,2);var stale=round(a,51,1);ActiveMissileIndex.rows.get(a).put(stale.uuid,new ActiveMissileSnap(stale.uuid,stale.position(),0));
  var denied=new Entity(52,40,0);denied.world=a;denied.data.putLong("launch_ship",1);CrewFlightOrigins.stamp(denied);
  ask(p,0,0,null);var page=(CrewFlightPagePacket)last(p);
  ok(page.total()==25&&page.entries().size()==6,"full vehicle population exceeds personal twelve slots and rejects stale/foreign/unadmitted entries");
  ok(a.tickets.adds==0,"browsing creates no chase ticket");
  ask(p,0,Integer.MAX_VALUE,null);page=(CrewFlightPagePacket)last(p);ok(page.page()==4&&page.entries().size()==1&&page.entries().get(0).id().equals(new UUID(0,25)),"last page reachable without global cap");
  int sent=p.sent.size();CrewFlights.handle(p,new CrewFlightPacket(2,1,0,0,CrewFlightOrigins.INITIAL));ok(p.sent.size()==sent,"other vehicle request rejected");
  a.loaded=false;ask(p,0,0,null);ok(p.sent.size()==sent,"unloaded seat cannot load chunks for access");a.loaded=true;
  a.role=2;ask(p,0,0,null);ok(p.sent.size()==sent,"seat entity role must equal physical block role");a.role=1;
  a.campaign=true;ask(p,0,0,null);ok(p.sent.size()==sent,"campaign unit not available");a.campaign=false;
  a.live=false;ask(p,0,0,null);ok(p.sent.size()==sent,"fake level rejected");a.live=true;
  ok(!MissileChaseChunkSupport.startExact(b,p,round(b,70,1),1,CrewFlightOrigins.INITIAL,900),"direct entry cannot move a player session into another world");
  ok(!MissileChaseChunkSupport.startExact(a,p,a.entities.get(50),1,CrewFlightOrigins.INITIAL,901),"direct entry requires the same launch provenance as directory");
  fresh(a);var e=a.entities.get(1);p.x=90_000_000;ask(p,1,0,e.uuid);
  var entry=(CrewFlightEnterPacket)last(p);ok(entry.id().equals(e.uuid)&&MissileChaseChunkSupport.isChasingPlayer(p),"entry uses exact identity and world-space viewer, not shipyard player coordinate");
  ok(a.tickets.held.size()==1,"exact entry owns normal temporary ticket");
  ok(MissileChaseChunkSupport.exactPulse(p,50)&&e.uuid.equals(MissileChaseChunkSupport.exactTarget(p,1)),"legacy entity ID cannot replace exact target");
  MissileChaseChunkSupport.setSessionAim(p.uuid,1,0,0);MissileChaseChunkSupport.tickLevel(a);ok(e.manual==0,"observation cannot set native manual steering");
  var virtual=new Entity(900,160,0);virtual.uuid=e.uuid;virtual.world=a;virtual.data.putLong("launch_ship",1);CrewFlightOrigins.stamp(virtual);a.entities.remove(1);
  ActiveMissileIndex.logical.computeIfAbsent(a,k->new HashMap<>()).put(virtual.uuid,virtual);ActiveMissileIndex.put(a,virtual);a.time+=2;MissileChaseChunkSupport.tickLevel(a);
  var pose=(CrewFlightPosePacket)last(p);ok(pose.id().equals(e.uuid)&&pose.pose().entityId==900&&pose.pose().x==160,"virtual representation resolved by UUID after entity ID replacement");
  ok(pose.request()==entry.request(),"poses retain entry correlation");
  MissileChaseChunkSupport.crewPulse(p,1,entry.request()+1,e.uuid,true);ok(MissileChaseChunkSupport.isChasingPlayer(p),"stale stop cannot close current entry");
  fresh(a);ask(p,2,0,e.uuid);var next=(CrewFlightEnterPacket)last(p);ok(next.id().equals(new UUID(0,2)),"next traverses server vehicle list");
  fresh(a);ask(p,3,0,next.id());ok(((CrewFlightEnterPacket)last(p)).id().equals(e.uuid),"previous returns through logical round");
  long nonce=((CrewFlightEnterPacket)last(p)).request();a.time+=159;MissileChaseChunkSupport.crewPulse(p,1,nonce,e.uuid,false);a.time++;MissileChaseChunkSupport.tickLevel(a);ok(MissileChaseChunkSupport.isChasingPlayer(p),"correlated heartbeat extends view");
  p.seat=null;MissileChaseChunkSupport.tickLevel(a);ok(!MissileChaseChunkSupport.isChasingPlayer(p)&&a.tickets.held.isEmpty(),"leaving seat releases exact view immediately");p.seat=new CrewSeatEntity(new net.minecraft.core.BlockPos(0,0,0),1);
  fresh(a);a.entities.get(2).follow=false;ask(p,1,0,new UUID(0,2));page=(CrewFlightPagePacket)last(p);ok(page.entries().stream().anyMatch(v->v.id().equals(new UUID(0,2))&&v.status()==2),"unsupported round listed honestly without invented camera");
  a.entities.get(3).x=9000;fresh(a);ask(p,1,0,new UUID(0,3));page=(CrewFlightPagePacket)last(p);ok(page.entries().stream().anyMatch(v->v.id().equals(new UUID(0,3))&&v.status()==1),"range-rejected entry remains visible but disabled");
  fresh(a);ask(p,1,0,e.uuid);ok(last(p)instanceof CrewFlightEnterPacket,"logical watch still admitted");
  CrewFlightOrigins.retire(1);ok(!CrewFlightOrigins.belongs(a,virtual,1),"pooled ship generation rejects already flying old round");
  var legacy=new Entity(800,64,0);legacy.world=a;legacy.data.putLong("launch_ship",1);ok(!CrewFlightOrigins.belongs(a,legacy,1),"unstamped old round cannot inherit recycled ship ID");
  var store=a.storage.data.get("radaraddon_crew_flight_origins");var saved=store.save(new CompoundTag());a.storage.data.put("radaraddon_crew_flight_origins",CrewFlightOrigins.load(saved));
  ok(!CrewFlightOrigins.belongs(a,virtual,1),"retirement remains after save/reload");
  MissileChaseChunkSupport.tickLevel(a);ok(!MissileChaseChunkSupport.isChasingPlayer(p)&&a.tickets.held.isEmpty(),"recycled vehicle cannot keep old camera lease");
  var freshRound=round(a,1000,1);ok(CrewFlightOrigins.belongs(a,freshRound,1),"new generation round belongs normally");
  fresh(a);ask(p,0,0,null);page=(CrewFlightPagePacket)last(p);ok(page.total()==1&&page.entries().get(0).id().equals(freshRound.uuid),"new hull directory excludes all old generation rounds");
  p.world=b;ask(p,1,0,freshRound.uuid);ok(last(p)instanceof CrewFlightPagePacket&&((CrewFlightPagePacket)last(p)).total()==0,"same ID in another world cannot resolve former round");p.world=a;
  fresh(a);ask(p,1,0,freshRound.uuid);entry=(CrewFlightEnterPacket)last(p);MissileChaseChunkSupport.crewPulse(p,1,entry.request(),freshRound.uuid,true);ok(!MissileChaseChunkSupport.isChasingPlayer(p),"matching stop releases view");
  MissileChaseChunkSupport.crewPulse(p,1,entry.request(),freshRound.uuid,false);ok(!MissileChaseChunkSupport.isChasingPlayer(p),"heartbeat never recreates expired or closed exact session");
  System.out.println("PASS "+checks+" actual roster/origin/seat/native exact-session checks; explicit engine/index boundaries");
 }
}'''
def wiring():
 root=JAVA/P
 event=(root/'crew/CrewFlightEvents.java').read_text(encoding='utf-8')
 assert 'EventPriority.LOWEST'in event and 'e.loadedFromDisk()'in event and 'isLiveLevel(e.getLevel())'in event
 assert 'RwrScan.isMunition(e.getEntity())'in event and 'CrewFlightOrigins.stamp(e.getEntity())'in event
 content=(root/'crew/CrewContent.java').read_text(encoding='utf-8')
 assert 'onShipDeleting(s -> CrewFlightOrigins.retire('in content and 'onShipPooled(CrewFlightOrigins::retire)'in content
 events=(root/'crew/CrewEvents.java').read_text(encoding='utf-8');assert events.count('CrewFlights.forget(')==2 and 'CrewFlights.clearLevel(sl)'in events and 'CrewFlights.clear()'in events
 camera=(root/'client/MissileChaseCamController.java').read_text(encoding='utf-8')
 for mode,count in [('START',1),('STOP',2),('HEARTBEAT',1)]:
  assert camera.count('CrewFlightClient.nativePacket(MissileChaseCamPacket.'+mode+')')==count
 assert 'CrewFlightClient.controls())return com.yourname.radaraddon.crew.client.CrewFlightClient.cycle(dir)'in camera
 assert 'CrewFlightClient.controls())return false;'in camera and 'CrewFlightClient.finished();'in camera and 'CrewFlightClient.reset();'in camera
 hook=(root/'client/ClientPacketHooks.java').read_text(encoding='utf-8');assert 'CrewFlightClient.isolated()'in hook
 print('PASS new-join/lifecycle/correlated camera bridge source contracts')

def main():
 wiring()
 files={**S,**FILES,P+'crew/CrewRosterTest.java':TEST};javac=shutil.which('javac');java=str(Path(javac).with_name('java.exe'))
 with tempfile.TemporaryDirectory(prefix='crew-roster-')as tmp:
  out=Path(tmp);paths=[]
  for path,body in files.items():
   f=out/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
  def compile(paths):
   r=subprocess.run([javac,'-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
  run=[java,'-cp',str(out/'classes'),'com.yourname.radaraddon.crew.CrewRosterTest'];compile(paths)
  r=subprocess.run(run,cwd=out,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
  mutations=[('crew/CrewFlightOrigins','current.equals(n.getUUID(GEN))','true'),('crew/CrewFlightOrigins','current.equals(INITIAL) && source(e)==ship','source(e)==ship'),('crew/CrewFlights','CrewFlightOrigins.belongs(level,e,ship)','true'),('crew/CrewFlights','now<snap.tick() || now-snap.tick()>20','false'),('crew/CrewFlightAccess','block.role()!=seat.seatRole() || ',''),('MissileChaseChunkSupport','ActiveMissileIndex.resolve(level,s.exactId)','level.getEntity(s.entityId)'),('MissileChaseChunkSupport','s.flightRequest!=request','false')]
  for name,old,new in mutations:
   key=P+name+'.java';f=out/key;assert old in files[key];f.write_text(files[key].replace(old,new,1),encoding='utf-8');compile([str(f)])
   r=subprocess.run(run,cwd=out,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError'in r.stderr,(name,old,r.stdout,r.stderr);print('KILLED',old)
   f.write_text(files[key],encoding='utf-8');compile([str(f)])
if __name__=='__main__':main()
