package com.yourname.radaraddon.campaign.soldier;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
class SoldierMoveControl{void stopSlide(){}}
interface SoldierBody{
 int squad();
 SoldierMob mob();
}
class SoldierMob implements SoldierBody {
 static final ServerLevel l=new ServerLevel();
 static final List<SoldierBody> team=new ArrayList<>();
 final UUID id=UUID.randomUUID();
 final SoldierMotion motion=new SoldierMotion();
 final int member=team.size();
 SoldierSquad squadData;
 boolean boarding,passenger,indoor,alive=true;
 float yBodyRot;
 double x;
 SoldierMob(SoldierSquad q,double x){
  this.x=x;squadData=q;team.add(this);l.all.put(id,this);
 }
 public int squad(){return squadData.id;}
 public SoldierMob mob(){return this;}
 List<SoldierBody> mates(SoldierMob m){return team;}
 SoldierMob group(){return this;}
 SoldierSquad squad(SoldierMob m){return m.squadData;}
 int member(){return member;}
 int getId(){return member+1;}
 double getX(){return x;}
 double getZ(){return 0;}
 double getEyeY(){return 1.6;}
 boolean hasGoal(){return true;}
 double goalX(){return 60;}
 double goalZ(){return 0;}
 long threatAt(){return -5000;}
 Object getMoveControl(){return null;}
 SoldierMob getNavigation(){return this;}
 SoldierMob getLookControl(){return this;}
 void setLookAt(Object... args){}
 double distanceToSqr(SoldierMob o){return (x-o.x)*(x-o.x);}
 boolean hasLineOfSight(SoldierMob o){return true;}
 boolean moveTo(SoldierMob o,double d){return true;}
 void stop(){}
 boolean isPassenger(){return passenger;}
 boolean grenadeThrowActive(){return false;}
 boolean canStand(){return true;}
 boolean isAlive(){return alive;}
 boolean isInWater(){return false;}
 boolean onGround(){return true;}
 Object level(){return l;}
 UUID getUUID(){return id;}
 int tick(long now){l.tick=now;return motion.update(this,squadData,now);}
}
class FriendlySoldier extends SoldierMob{
 CompoundTag savedMind;
 UUID owner=new UUID(1,20),postGroup;
 FriendlySoldier(SoldierSquad q,double x){super(q,x);}
 boolean paratrooper(){return false;}
 boolean autonomous(){return true;}
 boolean boarding(){return boarding;}
 boolean indoors(){return indoor;}
 boolean inLine(){return false;}
 boolean meetingTransport(){return false;}
 void clearMarch(){boarding=false;}
 ServerLevel level(){return l;}
}
public class MotionTest{
 public static void main(String[] args){
  var q=new SoldierSquad(1,-1,-1,0,0);
  var a=new FriendlySoldier(q,0);var b=new FriendlySoldier(q,1);
  var c=new FriendlySoldier(q,1.6);var d=new FriendlySoldier(q,49);
  q.mind.profile=SquadProfile.COOPERATIVE;
  UUID order=UUID.randomUUID();
  for(var s:List.of(a,b,c,d))s.motion.order(s,order,0,60,0,false,0);
  assert a.tick(1)==SoldierPose.HOLD;
  assert a.motion.stagger(a,6);a.motion.incident(a,6,35);
  int uppers=0,freeAt=0;
  for(int t=6;t<65;t++){
   if(t%5==0)for(var s:List.of(a,b,c,d))s.motion.order(s,order,0,60,0,false,t);
   int pose=a.tick(t);b.tick(t);c.tick(t);d.tick(t);
   if(pose==-1 && freeAt==0)freeAt=t;
   int helping=0;
   for(var s:List.of(b,c,d))if(s.motion.reason(t).equals("扶起同伴"))helping++;
   assert helping<=1;
   if(helping==1)uppers++;
  }
  assert freeAt>15 && freeAt<40 && uppers>=10 : freeAt+"/"+uppers;
  assert !a.motion.stagger(a,66);
  var save=new CompoundTag();
  SquadSave.store(a,save);
  var fresh=new SoldierSquad(2,-1,-1,0,0);
  var reload=new FriendlySoldier(fresh,12);
  assert SquadSave.id(reload)==null;
  reload.savedMind=save.getCompound("SquadLife");
  reload.owner=new UUID(0,0);assert SquadSave.id(reload)==null;
  reload.owner=a.owner;
  SquadSave.apply(reload,fresh.mind);
  assert fresh.mind.identity.equals(q.mind.identity) && fresh.mind.profile==q.mind.profile;
  assert fresh.mind.stress.pressure()==q.mind.stress.pressure();
  var recent=new CompoundTag();
  a.motion.incident(a,70,25);a.tick(72);SquadSave.store(a,recent);
  reload.savedMind=recent.getCompound("SquadLife");SquadSave.apply(reload,fresh.mind);
  reload.savedMind=save.getCompound("SquadLife");SquadSave.apply(reload,fresh.mind);
  assert fresh.mind.stress.pressure()==q.mind.stress.pressure();
  var newOrder=UUID.randomUUID();
  for(var s:List.of(a,b,c,d))s.motion.order(s,newOrder,0,100,100,true,75);
  assert a.tick(75)==-1;
  b.boarding=true;assert b.tick(76)==-1;
  b.motion.cancel(b);assert !b.boarding && !b.motion.active(76);
  int revision=a.motion.version();a.motion.order(a,newOrder,1,122,0,true,78);
  assert a.motion.version()!=revision;
  assert a.tick(78)==-1;
  assert a.motion.active(90);
  a.tick(95);assert !a.motion.active(95);
  a.indoor=true;assert !a.motion.stagger(a,210);
  a.indoor=false;a.passenger=true;assert !a.motion.stagger(a,210);
  a.passenger=false;
  b.motion.cancel(b);c.motion.cancel(c);d.motion.cancel(d);
  assert a.motion.stagger(a,211);
  for(int i=211;i<=217;i++){a.tick(i);b.tick(i);c.tick(i);}
  assert a.motion.trace(a).contains("route=null/0");
  assert b.motion.reason(217).equals("扶起同伴");
  b.motion.order(b,UUID.randomUUID(),0,0,0,true,218);
  assert !b.motion.trace(b).contains("patient="+a.id);
  a.motion.cancel(a);assert a.tick(267)!=SoldierPose.DOWNED;
  System.out.println("PASS actual member actions with entity stubs: one helper, recovered tick "+freeAt+", interrupted, transport, expiry, manual route change, NBT, owner rejection, stale save");
 }
}
