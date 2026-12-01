"""Unchanged production profile service method; explicit seat/session/world boundaries."""
from pathlib import Path
import os,subprocess,tempfile
from test_crew_quad_authority import STUBS,HEADER,SRC,P,method

HARNESS='''package com.yourname.radaraddon.crew;
import java.util.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.Vec3;
public class ProfileAuthorityTest {
 static int checks;static void ok(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
 static class Weapon implements CrewGunBackend {
  boolean alive=true,pending;int owner,writes,mode,mask=31;
  public boolean present(ServerLevel l,Object s){return alive;}public int owner(ServerLevel l,Object s){return owner;}
  public Vec3 sightLocal(ServerLevel l,Object s){return Vec3.ZERO;}public void aim(ServerLevel l,Object s,Vec3 p,long t){}
  public boolean fire(ServerLevel l,Object s,long t){throw new AssertionError("profile intent must never fire");}
  public boolean firePending(ServerLevel l,Object s){return pending;}public void he(ServerLevel l,Object s,boolean h){}
  public CrewGunReadout readout(ServerLevel l,Object s){return CrewGunReadout.NONE;}public void release(ServerLevel l,Object s,long t,boolean b){}
  public CrewWeaponProfile profile(ServerLevel l,Object s){return new CrewWeaponProfile(mask,mode);}
  public void profile(ServerLevel l,Object s,int choice){mode=choice;writes++;}
 }
 static ServerLevel l;static ServerPlayer p;static CrewSeatEntity seat;static CrewSeatBlock block;static CrewGunSession s;static Weapon w;
 static void fresh(){l=new ServerLevel();p=new ServerPlayer();p.level=l;seat=new CrewSeatEntity();p.vehicle=seat;block=new CrewSeatBlock();l.state.block=block;
  s=new CrewGunSession();s.level=l;s.controller=p.uuid;w=new Weapon();s.backend=w;CrewGun.SESSIONS.clear();CrewGun.SESSIONS.put(l.ship,s);CrewNetwork.CHANNEL.count=0;}
 static void request(int action,int choice){CrewGun.weaponProfile(p,new CrewWeaponProfilePacket(101,55,action,choice));}
 static void refused(Runnable change,String why){fresh();change.run();request(1,2);ok(w.writes==0,why);}
 public static void main(String[] args){
  fresh();s.taking=false;request(0,0);ok(w.writes==0&&CrewNetwork.CHANNEL.count==1,"query never takes weapon or writes");
  s.taking=true;l.tick++;request(1,2);ok(w.writes==1&&w.mode==2&&s.weaponDirty,"authorized actual mode write");
  var reply=(CrewWeaponProfileStatePacket)CrewNetwork.CHANNEL.last;ok(reply.profile().selected()==2&&reply.epoch()==55,"reply returns actual selected state");
  request(1,4);ok(w.writes==1,"same-tick request refused");l.tick++;request(1,4);ok(w.mode==4&&w.writes==2,"subsequent authorized mode");
  refused(()->s.weaponEpoch++,"old weapon epoch");refused(()->s.level=new ServerLevel(),"cross-level session");
  refused(()->p.alive=false,"dead");refused(()->p.spectator=true,"spectator");refused(()->l.live=false,"FakeLevel");
  refused(()->l.ship=102,"other ship");refused(()->l.ship=0,"no ship");refused(()->p.vehicle=null,"unseated");
  refused(()->seat.pos=null,"missing seat position");refused(()->seat.role=3,"wrong entity role");
  refused(()->block.role=3,"wrong physical role");refused(()->l.state.block=null,"seat replaced");refused(()->l.loaded=false,"unloaded seat");
  refused(()->l.campaign=true,"campaign");refused(()->s.taking=false,"not holding");refused(()->s.lastState=CrewGunRules.HAND_OWNED,"hand state");
  refused(()->s.controller=UUID.randomUUID(),"other controller");refused(()->w.alive=false,"removed weapon");
  refused(()->w.owner=CrewGunRules.OWNER_HAND,"native manual owner");refused(()->w.mask=1,"unsupported choice");refused(()->w.pending=true,"accepted native shot immutable");
  for(int choice:new int[]{-1,5,32,255,Integer.MIN_VALUE,Integer.MAX_VALUE}){fresh();request(1,choice);ok(w.writes==0,"invalid mode");}
  fresh();request(2,0);ok(w.writes==0&&CrewNetwork.CHANNEL.count==0,"unknown action");
  fresh();seat.role=block.role=2;request(1,3);ok(w.mode==3&&w.writes==1,"commander may change own weapon");
  fresh();var second=new Weapon();s.backend=new CrewWeaponGroup(List.of(w,second));request(1,1);
  ok(w.mode==1&&w.writes==1&&second.writes==0,"group only changes primary");
  System.out.println("PASS "+checks+" production flight-mode authority checks (explicit seat/session/world doubles)");
 }
}'''

def main():
    cp=Path('C:/Users/3k9s/.codex/build-cache/radar-import-1201/racks-classpath.txt').read_text(encoding='utf-8').strip()
    original=method((SRC/(P+'crew/CrewGun.java')).read_text(encoding='utf-8'),'public static void weaponProfile(')
    with tempfile.TemporaryDirectory(prefix='crew-profile-authority-') as tmp:
        sources=[]
        for path,body in {**STUBS,P+'crew/CrewGun.java':HEADER+original+'}',P+'crew/ProfileAuthorityTest.java':HARNESS}.items():
            f=Path(tmp)/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');sources.append(str(f))
        built=subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*sources],capture_output=True,text=True,encoding='utf-8');assert not built.returncode,built.stderr
        cmd=['java','-cp',tmp+os.pathsep+cp,'com.yourname.radaraddon.crew.ProfileAuthorityTest']
        result=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');print(result.stdout,end='');assert not result.returncode,result.stderr
        mutants={
            'stale epoch':(' || s.weaponEpoch!=request.epoch()',''),
            'foreign session':(' || s.level!=level',''),
            'other controller':('!s.controller.equals(p.getUUID())','false'),
            'pending shot':(' || s.backend.firePending(level,ship)',''),
        }
        f=Path(tmp)/(P+'crew/CrewGun.java')
        for name,(old,new) in mutants.items():
            assert old in original;f.write_text(HEADER+original.replace(old,new,1)+'}',encoding='utf-8')
            built=subprocess.run(['javac','-encoding','UTF-8','-cp',tmp+os.pathsep+cp,'-d',tmp,str(f)],capture_output=True,text=True,encoding='utf-8');assert not built.returncode,built.stderr
            result=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');assert result.returncode and 'AssertionError' in result.stderr,(name,result.stdout,result.stderr)
            print('KILLED',name)

if __name__=='__main__':main()
