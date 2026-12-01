"""Execute the unchanged CrewGun.weaponTarget method with explicit session/seat/world boundary doubles."""
from pathlib import Path
import os,subprocess,tempfile
from test_crew_radar_service import S,method,ROOT,SRC,P

KEEP=[
 'net/minecraft/world/level/block/state/BlockState','net/minecraft/world/entity/Entity',
 'net/minecraft/server/level/ServerLevel','net/minecraft/server/level/ServerPlayer',
 P+'crew/CrewSeatEntity',P+'crew/CrewSeatBlock',P+'crew/CrewSeatAssign',
 P+'crew/backend/CrewCampaignUnits',P+'vs2/VsPhysics','net/minecraftforge/network/PacketDistributor',
]
STUBS={key+'.java':S[key+'.java'] for key in KEEP}
STUBS[P+'crew/CrewNetwork.java']='''package com.yourname.radaraddon.crew;
public class CrewNetwork {public static final Channel CHANNEL=new Channel();public static class Channel {public int count;public Object last;public void send(Object player,Object packet){count++;last=packet;}}}'''
STUBS[P+'crew/CrewGunSession.java']='''package com.yourname.radaraddon.crew;
import java.util.*;public class CrewGunSession {
 public net.minecraft.server.level.ServerLevel level;public long weaponEpoch=55;public CrewGunBackend backend;
 public Map<UUID,Long> weaponRequestAt=new HashMap<>();public boolean taking=true,active=true,weaponDirty;
 public int lastState=CrewGunRules.GUN;public UUID controller;
}'''

HEADER='''package com.yourname.radaraddon.crew;
import java.util.*;import net.minecraft.server.level.ServerPlayer;import net.minecraft.network.chat.Component;
import com.yourname.radaraddon.vs2.VsPhysics;import com.yourname.radaraddon.crew.backend.CrewCampaignUnits;
import net.minecraftforge.network.PacketDistributor;
public class CrewGun {public static final Map<Long,CrewGunSession> SESSIONS=new HashMap<>();
'''

HARNESS='''package com.yourname.radaraddon.crew;
import java.util.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.Vec3;
public class QuadAuthorityTest {
 static int checks;static void ok(boolean c,String why){checks++;if(!c)throw new AssertionError(why);}
 static class Weapon implements CrewGunBackend {
  boolean alive=true,support=true,pending;int owner=0,writes;Vec3 point;
  public boolean firePending(ServerLevel l,Object s){return pending;}
  public boolean present(ServerLevel l,Object s){return alive;}public int owner(ServerLevel l,Object s){return owner;}
  public Vec3 sightLocal(ServerLevel l,Object s){return Vec3.ZERO;}public void aim(ServerLevel l,Object s,Vec3 p,long t){}
  public boolean fire(ServerLevel l,Object s,long t){return false;}public void he(ServerLevel l,Object s,boolean h){}
  public CrewGunReadout readout(ServerLevel l,Object s){return CrewGunReadout.NONE;}public void release(ServerLevel l,Object s,long t,boolean b){}
  public CrewWeaponTarget target(ServerLevel l,Object s){return new CrewWeaponTarget(support,point);}
  public void target(ServerLevel l,Object s,Vec3 p){point=p;writes++;}
 }
 static ServerLevel l;static ServerPlayer p;static CrewSeatEntity seat;static CrewSeatBlock block;static CrewGunSession s;static Weapon w;
 static void fresh(){l=new ServerLevel();p=new ServerPlayer();p.level=l;seat=new CrewSeatEntity();p.vehicle=seat;block=new CrewSeatBlock();l.state.block=block;
  s=new CrewGunSession();s.level=l;s.controller=p.uuid;w=new Weapon();s.backend=w;CrewGun.SESSIONS.clear();CrewGun.SESSIONS.put(l.ship,s);CrewNetwork.CHANNEL.count=0;}
 static void request(int action,Vec3 point){CrewGun.weaponTarget(p,new CrewWeaponTargetPacket(101,55,action,point));}
 static void refused(Runnable change,String why){fresh();change.run();request(1,new Vec3(1,2,3));ok(w.writes==0,why);}
 public static void main(String[] args){
  fresh();request(0,null);ok(CrewNetwork.CHANNEL.count==1&&w.writes==0,"query only reads");
  l.tick++;request(1,Vec3.ZERO);ok(w.writes==1&&w.point.equals(Vec3.ZERO)&&s.weaponDirty,"origin target requires current authority and returns actual state");
  request(2,null);ok(w.writes==1,"same-tick mutation refused");l.tick++;request(2,null);ok(w.writes==2&&w.point==null,"clear requires a new authorized request");
  refused(()->s.weaponEpoch++,"old weapon epoch cannot program new weapon");
  refused(()->s.level=new ServerLevel(),"cross-level stale session");
  refused(()->p.alive=false,"dead player");refused(()->p.spectator=true,"spectator");refused(()->l.live=false,"fake level");
  refused(()->l.ship=102,"other vehicle");refused(()->l.ship=0,"no vehicle");refused(()->p.vehicle=null,"not seated");
  refused(()->seat.pos=null,"no seat address");refused(()->seat.role=3,"wrong entity seat role");
  refused(()->block.role=3,"wrong physical seat role");refused(()->l.state.block=null,"missing physical seat");refused(()->l.loaded=false,"unloaded seat");
  refused(()->l.campaign=true,"campaign vehicle");refused(()->s.taking=false,"no gun hold");refused(()->s.lastState=CrewGunRules.HAND_OWNED,"manual owner state");
  refused(()->s.controller=UUID.randomUUID(),"another active controller");refused(()->w.alive=false,"lost physical weapon");
  refused(()->w.owner=CrewGunRules.OWNER_HAND,"manual physical weapon owner");refused(()->w.support=false,"weapon lacks GPS capability");
  for(Vec3 bad:new Vec3[]{null,new Vec3(Double.NaN,0,0),new Vec3(0,Double.POSITIVE_INFINITY,0),new Vec3(30000001,0,0)}){fresh();request(1,bad);ok(w.writes==0,"invalid point");}
  fresh();request(17,Vec3.ZERO);ok(w.writes==0,"unknown action");
  fresh();seat.role=block.role=2;request(1,Vec3.ZERO);ok(w.writes==1,"commander can program own controlled weapon");
  fresh();var second=new Weapon();s.backend=new CrewWeaponGroup(List.of(w,second));request(1,new Vec3(11,22,33));
  ok(w.writes==1&&second.writes==0,"server group programming only touches primary");
  fresh();w.pending=true;request(1,Vec3.ZERO);ok(w.writes==0,"pending launch rejects coordinate edit");
  l.tick++;request(2,null);ok(w.writes==0,"pending launch rejects clear");
  l.tick++;request(0,null);ok(((CrewWeaponTargetStatePacket)CrewNetwork.CHANNEL.last).target().locked(),"query exposes pending lock");
  fresh();var pendingSecond=new Weapon();pendingSecond.pending=true;s.backend=new CrewWeaponGroup(List.of(w,pendingSecond));
  request(1,Vec3.ZERO);ok(w.writes==0&&pendingSecond.writes==0,"secondary group pending prevents primary retarget");
  l.tick++;request(0,null);ok(((CrewWeaponTargetStatePacket)CrewNetwork.CHANNEL.last).target().locked(),"group query exposes secondary pending lock");
  pendingSecond.pending=false;l.tick++;request(1,Vec3.ZERO);ok(w.writes==1,"completed group preparation permits edit");
  System.out.println("PASS "+checks+" unchanged GPS server authority checks (session/seat/world doubles)");
 }
}'''

def main():
    cp=Path(os.environ.get('CREW_PROJECT_CLASSPATH','C:/Users/3k9s/.codex/build-cache/radar-import-1201/racks-classpath.txt')).read_text(encoding='utf-8').strip()
    original=method((SRC/(P+'crew/CrewGun.java')).read_text(encoding='utf-8'),'public static void weaponTarget(')
    with tempfile.TemporaryDirectory(prefix='crew-quad-authority-') as tmp:
        sources=[]
        for path,body in {**STUBS,P+'crew/CrewGun.java':HEADER+original+'}',P+'crew/QuadAuthorityTest.java':HARNESS}.items():
            f=Path(tmp)/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');sources.append(str(f))
        built=subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*sources],capture_output=True,text=True,encoding='utf-8');assert not built.returncode,built.stderr
        cmd=['java','-cp',tmp+os.pathsep+cp,'com.yourname.radaraddon.crew.QuadAuthorityTest']
        result=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');print(result.stdout,end='');assert not result.returncode,result.stderr
        mutants={
            'stale weapon epoch':(' || s.weaponEpoch!=request.epoch()',''),
            'cross-level session':(' || s.level!=level',''),
            'another controller':('!s.controller.equals(p.getUUID())','false'),
            'pending coordinate freeze':(' || s.backend.firePending(level,ship)',''),
        }
        f=Path(tmp)/(P+'crew/CrewGun.java')
        for name,(old,new) in mutants.items():
            assert old in original;f.write_text(HEADER+original.replace(old,new,1)+'}',encoding='utf-8')
            built=subprocess.run(['javac','-encoding','UTF-8','-cp',tmp+os.pathsep+cp,'-d',tmp,str(f)],capture_output=True,text=True,encoding='utf-8');assert not built.returncode,built.stderr
            result=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');assert result.returncode and 'AssertionError' in result.stderr,(name,result.stdout,result.stderr)
            print('KILLED',name)

if __name__=='__main__':main()
