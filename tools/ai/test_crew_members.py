"""Actual member authority, held inventory, page builder and codecs. Explicit seats/world/heads boundaries."""
from pathlib import Path
import os,subprocess,tempfile
from test_crew_quad_authority import STUBS as BASE,HEADER,SRC,P,method

S=dict(BASE)
def stub(n,b):S[n+'.java']='package '+n.rsplit('/',1)[0].replace('/','.')+';\n'+b
S[P+'crew/CrewGunSession.java']=S[P+'crew/CrewGunSession.java'].replace('public CrewGunBackend backend;', 'public Object ship=101L;public CrewGunBackend backend;public final CrewWeaponInventory weapons=new CrewWeaponInventory();')
stub(P+'crew/backend/CrewRackTarget','''public record CrewRackTarget(net.minecraft.core.BlockPos position,boolean ir,boolean arm){}''')
stub(P+'crew/CrewIrService','''public class CrewIrService {
 public static int calls;public static net.minecraft.core.BlockPos last;
 public static void toggle(net.minecraft.server.level.ServerPlayer p,long v,long e,com.yourname.radaraddon.crew.backend.CrewRackTarget m){if(CrewGun.seekerAccess(p,v,e,m.position())){calls++;last=m.position();}}
 public static CrewWeaponSensorState indication(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return new CrewWeaponSensorState(1,true,0,.8f,0);}}''')
stub(P+'crew/CrewArmService','''public class CrewArmService {
 public static int calls,action;public static net.minecraft.core.BlockPos last;
 public static void action(net.minecraft.server.level.ServerPlayer p,long v,long e,com.yourname.radaraddon.crew.backend.CrewRackTarget m,int a,boolean open){if(CrewGun.seekerAccess(p,v,e,m.position())){calls++;last=m.position();action=a;}}
 public static CrewWeaponSensorState indication(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return new CrewWeaponSensorState(2,true,2,0,7);}}''')
stub(P+'crew/CrewAmmoStore','public class CrewAmmoStore {public static int[] counts(Object l,Object s,long t,boolean refresh){return new int[]{30,12,42};}}')
stub(P+'network/SafeClientDispatch','public class SafeClientDispatch {public static void run(Object...args){}}')
TEST='''package com.yourname.radaraddon.crew;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.*;import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;import net.minecraft.network.FriendlyByteBuf;import io.netty.buffer.Unpooled;
import com.yourname.radaraddon.crew.backend.CrewRackTarget;
import static com.yourname.radaraddon.crew.CrewWeaponMember.*;
public class MembersTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static class Weapon implements CrewGunBackend {
  final int number;final BlockPos pos;boolean alive=true,pending,ready=true;int owner,ownerReads,shots,takes,ammo;boolean shared;
  Weapon(int n){number=n;pos=new BlockPos(n,0,0);ammo=n+5;}
  public boolean present(ServerLevel l,Object s){return alive;}public int owner(ServerLevel l,Object s){ownerReads++;return owner;}
  public BlockPos heldMount(ServerLevel l,Object s){return pos;}public CrewRackTarget optical(ServerLevel l,Object s){return new CrewRackTarget(pos,number%2==0,number%2!=0);}
  public Vec3 sightLocal(ServerLevel l,Object s){return Vec3.ZERO;}public void aim(ServerLevel l,Object s,Vec3 p,long t){}
  public void take(ServerLevel l,Object s,long t){takes++;}public boolean fire(ServerLevel l,Object s,long t){shots++;return true;}
  public void he(ServerLevel l,Object s,boolean v){}public void release(ServerLevel l,Object s,long t,boolean v){}
  public CrewGunReadout readout(ServerLevel l,Object s){return new CrewGunReadout(ready,true,false,ready?0:CrewGunRules.R_NO_LOCK);}
  public boolean firePending(ServerLevel l,Object s){return pending;}public int[] rounds(ServerLevel l,Object s,long t){return shared?null:new int[]{ammo,0,0};}
  public boolean simpleAmmo(ServerLevel l,Object s){return !shared;}
  public boolean supportsAmmoSelection(ServerLevel l,Object s){return shared;}
  public List<CrewWeaponMount> weapons(ServerLevel l,Object s){return List.of(new CrewWeaponMount("mount-"+number,Component.literal("Mount "+number),pos,this));}
 }
 static ServerLevel l;static ServerPlayer p;static CrewSeatEntity seat;static CrewSeatBlock block;static CrewGunSession s;static List<Weapon> weapons;
 static void fresh(int count){l=new ServerLevel();p=new ServerPlayer();p.level=l;seat=new CrewSeatEntity();p.vehicle=seat;block=new CrewSeatBlock();l.state.block=block;
  s=new CrewGunSession();s.level=l;s.controller=p.uuid;weapons=new ArrayList<>();for(int i=0;i<count;i++)weapons.add(new Weapon(i));
  s.weapons.refresh(new ArrayList<CrewGunBackend>(weapons),l,s.ship,l.tick);s.weapons.selection.restore("mount-0",s.weapons.ids(),true);s.backend=s.weapons.selected(l,s.ship);
  CrewGun.SESSIONS.clear();CrewGun.SESSIONS.put(l.ship,s);CrewNetwork.CHANNEL.count=0;CrewIrService.calls=CrewArmService.calls=0;}
 static void request(int action,String id,int page){l.tick++;CrewGun.weaponMember(p,new CrewWeaponMemberPacket(l.ship,s.weaponEpoch,action,id,page));}
 static CrewWeaponMemberPagePacket page(){return (CrewWeaponMemberPagePacket)CrewNetwork.CHANNEL.last;}
 public static void main(String[]args){
  fresh(3);request(0,"",0);ok(page().total()==3&&page().entries().size()==3,"page is actual held group");
  ok(CrewIrService.calls==0&&CrewArmService.calls==0&&weapons.stream().allMatch(w->w.shots==0&&w.takes==0),"query never starts head/takes/fires");
  ok(page().entries().get(2).ap()==7&&page().entries().get(1).sensor().family()==2,"per-member native ammo and head indication");
  ok(page().entries().stream().noneMatch(m->m.has(AMMO_LOCKED)),"loaded missiles are not mislabeled as rammed cannon rounds");
  ok(!CrewGun.opticalAccess(p,l.ship,55,weapons.get(2).pos)&&CrewGun.seekerAccess(p,l.ship,55,weapons.get(2).pos),"EO stays primary, seeker may use actual secondary");
  for(var w:weapons)w.ownerReads=0;CrewGun.seekerAccess(p,l.ship,55,weapons.get(2).pos);
  ok(weapons.get(0).ownerReads==0&&weapons.get(1).ownerReads==0&&weapons.get(2).ownerReads==1,"per-head authority never scans unrelated group owners");
  request(1,"mount-2",0);ok(CrewIrService.calls==1&&CrewIrService.last.equals(weapons.get(2).pos),"IR operates exact secondary");
  request(2,"mount-1",0);ok(CrewArmService.calls==1&&CrewArmService.action==1,"ARM source cycle maps to native intent");
  request(3,"mount-1",0);ok(CrewArmService.calls==2&&CrewArmService.action==2,"ARM clear maps to exact member");
  request(1,"mount-1",0);request(2,"mount-2",0);request(1,"bogus",0);ok(CrewIrService.calls==1&&CrewArmService.calls==2,"wrong capability or forged id cannot act");
  weapons.get(0).pending=true;request(1,"mount-2",0);ok(CrewIrService.calls==2&&page().entries().get(0).has(PENDING)&&!page().entries().get(0).has(READY),"one pending member does not freeze other head");
  request(1,"mount-0",0);ok(CrewIrService.calls==2&&!page().entries().get(0).has(CONTROL),"pending member is frozen");
  weapons.get(2).alive=false;request(1,"mount-2",0);ok(CrewIrService.calls==2&&!page().entries().get(2).has(PRESENT),"removed physical member cannot operate");
  fresh(3);s.controller=UUID.randomUUID();request(1,"mount-2",0);ok(CrewIrService.calls==0&&page().entries().stream().noneMatch(m->m.has(CONTROL)),"other controller gets read-only status");
  s.active=false;request(1,"mount-2",0);ok(CrewIrService.calls==1,"idle handover retains existing control policy");
  fresh(3);weapons.get(1).shared=true;request(0,"",0);ok(page().entries().get(1).has(SHARED)&&page().entries().get(1).he()==12,"shared inventory explicitly labeled, no invented private count");
  ok(page().entries().get(1).has(AMMO_LOCKED),"actual selectable cannon keeps native ram lock indication");
  fresh(3);s.weapons.selection.select("mount-2",s.weapons.ids());request(0,"",0);ok(page().total()==3,"pending selection does not replace actual held membership");
  var old=s.backend;var changed=s.weapons.selected(l,s.ship);ok(s.weapons.boundMounts(old).isEmpty(),"unbound old group cannot see new members");
  s.backend=changed;s.weaponEpoch++;request(0,"",0);ok(page().total()==1&&page().entries().get(0).id().equals("mount-2"),"new takeover exposes exact new member");
  request(1,"mount-0",0);ok(CrewIrService.calls==0,"old group member not accepted after takeover");
  for(int boundary=0;boundary<14;boundary++){fresh(3);long vehicle=l.ship,epoch=s.weaponEpoch;
   switch(boundary){case 0->p.alive=false;case 1->p.spectator=true;case 2->p.vehicle=null;case 3->seat.role=0;case 4->seat.pos=null;case 5->l.live=false;case 6->l.loaded=false;case 7->block.role=0;case 8->l.ship=999;case 9->s.level=new ServerLevel();case 10->s.weaponEpoch++;case 11->l.campaign=true;case 12->l.state.block=new Object();case 13->CrewGun.SESSIONS.clear();}
   CrewGun.weaponMember(p,new CrewWeaponMemberPacket(vehicle,epoch,1,"mount-2",0));ok(CrewIrService.calls==0&&CrewNetwork.CHANNEL.count==0,"physical seat/session query boundary "+boundary);
  }
  for(int boundary=0;boundary<3;boundary++){fresh(3);switch(boundary){case 0->s.taking=false;case 1->s.lastState=CrewGunRules.NO_GUN;case 2->weapons.get(2).owner=CrewGunRules.OWNER_HAND;}
   request(1,"mount-2",0);ok(CrewIrService.calls==0&&page().entries().stream().noneMatch(m->m.has(CONTROL)),"control-only boundary "+boundary);}
  fresh(3);request(1,"mount-2",0);CrewGun.weaponMember(p,new CrewWeaponMemberPacket(l.ship,55,1,"mount-2",0));ok(CrewIrService.calls==1,"same tick request cannot repeat action");
  fresh(4101);request(0,"",Integer.MAX_VALUE);ok(page().total()==4101&&page().page()==1025&&page().entries().size()==1&&page().entries().get(0).id().equals("mount-4100"),"pagination does not cap 4096 weapons");
  request(0,"",Integer.MIN_VALUE);ok(page().page()==0&&page().entries().size()==4,"negative page clamps without overflow");
  int queries=0;for(int a=0;a<=3;a++)for(int requested:new int[]{0,1,Integer.MAX_VALUE,Integer.MIN_VALUE}){
   var action=new CrewWeaponMemberPacket(Long.MAX_VALUE,Long.MIN_VALUE,a,"mount-2",requested);var b=new FriendlyByteBuf(Unpooled.buffer());CrewWeaponMemberPacket.encode(action,b);ok(action.equals(CrewWeaponMemberPacket.decode(b))&&b.readableBytes()==0,"actual member action codec");b.release();queries++;
  }
  for(int total:new int[]{0,1,4,5,4097,Integer.MAX_VALUE})for(int requested:new int[]{0,1,Integer.MAX_VALUE,Integer.MIN_VALUE}){
   int at=CrewWeaponMemberPagePacket.page(requested,total),count=Math.min(4,total-at*4);var rows=new ArrayList<CrewWeaponMember>();for(int i=0;i<count;i++)rows.add(new CrewWeaponMember("m"+i,Component.literal("多武器 "+i),511,13,Integer.MAX_VALUE,2,3,new CrewWeaponSensorState(i%3,true,2,.75f,4101)));
   var original=new CrewWeaponMemberPagePacket(101,55,total,at,rows);var b=new FriendlyByteBuf(Unpooled.buffer());CrewWeaponMemberPagePacket.encode(original,b);ok(original.equals(CrewWeaponMemberPagePacket.decode(b))&&b.readableBytes()==0,"actual bounded member page codec "+total);b.release();
  }
  for(int count:new int[]{-1,5,Integer.MAX_VALUE}){var b=new FriendlyByteBuf(Unpooled.buffer());b.writeLong(1);b.writeLong(2);b.writeVarInt(4);b.writeVarInt(0);b.writeVarInt(count);boolean rejected=false;try{CrewWeaponMemberPagePacket.decode(b);}catch(IllegalArgumentException expected){rejected=true;}finally{b.release();}ok(rejected,"invalid page count rejected before allocation "+count);}
  System.out.println("PASS "+checks+" actual member authority/inventory/page/Netty codec checks; world/heads are explicit boundaries");
 }
}'''

def main():
 cp=Path('C:/Users/3k9s/.codex/build-cache/radar-import-1201/racks-classpath.txt').read_text(encoding='utf-8').strip()
 text=(SRC/(P+'crew/CrewGun.java')).read_text(encoding='utf-8')
 methods='\n'.join(method(text,k) for k in ['private static CrewGunSession weaponSession(','public static boolean opticalAccess(','public static boolean seekerAccess(','static boolean primarySensor(','public static void weaponMember('])
 header=HEADER.replace('import java.util.*;','import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;')
 files={P+'crew/'+n+'.java':(SRC/(P+'crew/'+n+'.java')).read_text(encoding='utf-8') for n in ['CrewWeaponInventory','CrewWeaponMembers','CrewWeaponMember','CrewWeaponSensorState','CrewWeaponMemberPacket','CrewWeaponMemberPagePacket']}
 files[P+'crew/CrewGun.java']=header+methods+'}';files[P+'crew/MembersTest.java']=TEST
 with tempfile.TemporaryDirectory(prefix='crew-members-') as tmp:
  out=Path(tmp);paths=[]
  for name,body in {**S,**files}.items():
   f=out/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
  def compile(paths):
   r=subprocess.run(['javac','-encoding','UTF-8','-cp',tmp+os.pathsep+cp,'-d',tmp,*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
  compile(paths);cmd=['java','-cp',tmp+os.pathsep+cp,'com.yourname.radaraddon.crew.MembersTest']
  r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
  for name,old,new in [
   ('CrewGun',' || s.weaponEpoch!=epoch',''),('CrewGun',' || s.level!=level',''),
   ('CrewGun','!s.controller.equals(p.getUUID())','false'),
   ('CrewWeaponMembers',' && !b.firePending(s.level,s.ship)',''),
   ('CrewWeaponInventory','bound==active?activeMounts:List.of()','activeMounts'),
  ]:
   key=P+'crew/'+name+'.java';original=files[key];assert old in original;f=out/key;f.write_text(original.replace(old,new,1),encoding='utf-8');compile([str(f)])
   r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(name,old,r.stdout,r.stderr)
   print('KILLED',name,old);f.write_text(original,encoding='utf-8');compile([str(f)])

if __name__=='__main__':main()
