package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.ai.ground.tac.*;
import com.yourname.radaraddon.bread.block.*;
import com.yourname.radaraddon.bread.world.inventory.HeavymachinegunguiMenu;
import com.yourname.radaraddon.contraption.weapon.*;
import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.rcws.*;
import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.campaign.soldier.SiegeSoldier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
import java.util.*;

public final class SecondaryBehaviorChecks {
    static int checks,scenarios;
    static final String LOW="radaraddon:heavymachinegunstandlow",GREEN="radaraddon:weapon_station_type_1_green";
    static final Vec3 TARGET=new Vec3(0,0,40);
    static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    static ServerLevel level(){ContraptionWeapons.mounts.clear();ContraptionWeapons.current=null;WorldShipRayClip.blocked=false;BreadHmgFire.accepted=true;CrewGun.owns=false;VsPhysics.velocity=Vec3.ZERO;return new ServerLevel();}
    static TestHmg gun(ServerLevel l,int x){var g=new TestHmg(l,new BlockPos(x,0,0),LOW);l.blocks.put(g.pos,g);return g;}
    static GroundSecondaryRef ref(TestHmg gun){return new GroundSecondaryRef(gun,null);}
    static boolean fire(ServerLevel l,GroundSecondaryRef r){return GroundSecondaryGuns.service(l,42,r,TARGET,Vec3.ZERO,350,l.time);}
    static GroundTactician tactician(long now){var t=new GroundTactician();var track=new GroundTrack();track.used=true;track.kind=GroundTrack.FOOT;track.id=7;track.z=40;track.losState=GroundTrack.LOS_CLEAR;track.losTick=track.seenTick=track.lastSeen=now;t.memory.track=track;t.order.aimId=7;t.order.coax=true;return t;}
    public static void main(String[] args){
        {
            scenarios++;var l=level();var g=gun(l,0);var r=ref(g);
            check(fire(l,r)&&g.rounds==4,"native HMG accepted round consumes actual belt");
            check(!fire(l,r)&&g.rounds==4,"same tick cannot fire twice");
            l.time+=2;check(!fire(l,r),"native three tick interval retained");
            l.time++;BreadHmgFire.accepted=false;check(!fire(l,r)&&g.rounds==4,"rejected native launch is not a shot");
            BreadHmgFire.accepted=true;check(fire(l,r)&&g.rounds==3,"valid retry after rejected launch");
            check(BreadHmgFire.lastPos.equals(g.pos)&&g.changes>0,"same physical world block and dirty state");
        }
        {
            scenarios++;var l=level();var g=gun(l,0);g.rounds=0;var r=ref(g);
            check(!fire(l,r)&&g.reload==Long.MIN_VALUE&&g.rounds==0,"AI starts private cooldown without changing native inventory reload");
            g.boxes.add("actual ammo box");l.time=159;check(!fire(l,r)&&g.rounds==0,"no refill before three-second HMG cooldown");
            l.time=160;check(fire(l,r)&&g.rounds==149&&g.boxes.size()==1,"AI refills150 then fires using native belt without consuming an ammo box");
            g.rounds=0;l.time=161;check(!fire(l,r),"empty again starts next cooldown");
            var rescanned=ref(g);l.time=200;check(!fire(l,rescanned),"rescan cannot reset or bypass persisted cooldown");
            l.time=221;check(fire(l,rescanned)&&g.rounds==149,"persisted cooldown refills after rescan");
            g.rounds=0;g.reload=300;l.time=250;check(!fire(l,r)&&g.reload==300,"native player reload is respected");

        }
        {
            scenarios++;var l=level();var g=gun(l,0);var r=ref(g);g.owner=new Object();
            check(!fire(l,r)&&g.rounds==5,"seated player owns HMG");
            g.rounds=0;check(!fire(l,r)&&g.data.values.isEmpty(),"manual control cannot start AI virtual reload");g.rounds=5;g.owner=null;
            CrewGun.owns=true;check(!fire(l,r),"native crew role owns HMG");CrewGun.owns=false;
            var p=new ServerPlayer();p.containerMenu=new HeavymachinegunguiMenu(g);l.server.players.list.add(p);
            check(!fire(l,r),"inventory interaction owns exact HMG instance");
            p.containerMenu=new HeavymachinegunguiMenu(new TestHmg(l,g.pos,LOW));
            check(fire(l,r),"different instance with same block position is not this menu");
        }
        {
            scenarios++;var l=level();var g=gun(l,0);var r=ref(g);
            check(GroundSecondaryMounts.supported(g),"specified low HMG supported");
            check(!GroundSecondaryMounts.supported(new TestHmg(l,g.pos,"radaraddon:heavymachinegunstandhigh")),"only requested tank HMG ID auto selected");
            check(!GroundSecondaryMounts.supported(new TestHmg(l,g.pos,"other:heavymachinegunstandlow")),"namespace cannot collide");
            l.blocks.put(g.pos,new TestHmg(l,g.pos,LOW));check(GroundSecondaryMounts.resolve(l,42,r)==null,"replaced world instance invalidates cache");
            l.blocks.put(g.pos,g);g.ship=99;CrewShipScan.staleCell=true;check(GroundSecondaryMounts.resolve(l,42,r)==null,"explicit other ship wins over stale live-cell membership");CrewShipScan.staleCell=false;g.ship=42;
            g.removed=true;check(GroundSecondaryMounts.resolve(l,42,r)==null,"removed block cannot fire");
        }
        {
            scenarios++;var l=level();var g=new TestHmg(l,new BlockPos(2,3,4),LOW);var address=new WeaponAddress(51,UUID.randomUUID(),g.pos);
            var original=new BlockPos(800002,93,900004);var m=new WeaponMount(g,address,original,Vec3.ZERO);ContraptionWeapons.mounts.add(m);
            var r=new GroundSecondaryRef(g,address);
            check(fire(l,r),"captured HMG reaches native fire in structure context");
            check(BreadHmgAim.lastPos.equals(original)&&BreadHmgFire.lastPos.equals(original),"native APIs must receive absolute built address, not BE local position");
            check(ContraptionWeapons.current==null&&ContraptionWeapons.dirty>0,"frame scope restored and captured inventory marked dirty");
            l.time+=3;ContraptionWeapons.mounts.clear();ContraptionWeapons.mounts.add(new WeaponMount(g,new WeaponAddress(51,UUID.randomUUID(),g.pos),original,Vec3.ZERO));
            check(!fire(l,r),"entity ID reuse with a different UUID cannot control replacement");
            ContraptionWeapons.mounts.clear();ContraptionWeapons.mounts.add(new WeaponMount(new TestHmg(l,g.pos,LOW),address,original,Vec3.ZERO));
            check(!fire(l,r),"same entity and local cell with a replacement BE needs a fresh device scan");
            ContraptionWeapons.mounts.clear();ContraptionWeapons.mounts.add(m);m.ship=99;check(!fire(l,r),"captured device must remain on same mother ship");
        }
        {
            scenarios++;var l=level();var g=gun(l,0);var r=ref(g);WorldShipRayClip.blocked=true;
            check(!fire(l,r)&&g.rounds==5,"current native barrel corridor blocked by terrain or hull");WorldShipRayClip.blocked=false;
            l.terrain=false;int before=l.clipCount;check(!fire(l,r)&&l.clipCount==before,"unloaded segment refused before native ray can load terrain");l.terrain=true;
            var friend=new SiegeSoldier();friend.body=new AABB(new Vec3(-.4,-1,20),new Vec3(.4,2,21));l.friends.add(friend);
            check(!fire(l,r)&&g.rounds==5,"friendly infantry in spread corridor");
            Vec3[] corridor={Vec3.ZERO,new Vec3(0,0,20)};
            check(GroundSecondaryLine.clear(l,42,corridor,friend.getUUID()),"support contact does not block itself");
            check(!GroundSecondaryLine.clear(l,42,corridor,java.util.UUID.randomUUID()),"different body still blocks");
            l.friends.clear();
            check(!GroundSecondaryGuns.service(l,42,r,new Vec3(40,0,0),Vec3.ZERO,350,l.time),"HMG yaw limit prevents impossible sideways shot");
            check(!GroundSecondaryGuns.service(l,42,r,new Vec3(0,0,351),Vec3.ZERO,350,l.time),"tank secondary range retained");
            for(int i=0;i<129;i++)l.friends.add(new SiegeSoldier());
            check(!GroundSecondaryLine.clear(l,42,new Vec3[]{Vec3.ZERO,TARGET}),"crowded corridor fails closed at bounded 129 query");
        }
        {
            scenarios++;var l=level();var s=new RcwsStationBlockEntity(l,new BlockPos(3,0,0),GREEN);l.blocks.put(s.pos,s);var r=new GroundSecondaryRef(s,null);
            check(fire(l,r)&&s.ammo==4&&s.shots==1&&s.begin==1,"green station uses native RCWS fire/ammo");
            check(!fire(l,r)&&s.shots==1,"native RCWS cooldown respected");s.left=0;s.accepted=false;
            check(!fire(l,r)&&s.ammo==4,"native RCWS admission failure is not counted");s.accepted=true;s.manual=true;
            check(!fire(l,r)&&s.end==0,"player menu takes over without AI resetting player aim");s.manual=false;
            check(fire(l,r)&&s.begin==2,"AI reacquires after manual release");
            check(!GroundSecondaryGuns.service(l,42,r,null,Vec3.ZERO,350,l.time)&&s.end==1,"lost target ends controlled aiming");
            s.left=0;check(!GroundSecondaryGuns.service(l,42,r,new Vec3(0,0,81),Vec3.ZERO,350,l.time),"green station retains native 80m range");
            s.ammo=0;check(!fire(l,r)&&s.ammo==0,"empty station starts AI cooldown");
            l.time+=99;check(!fire(l,r)&&s.ammo==0,"green station cannot refill early");
            l.time++;check(fire(l,r)&&s.ammo==249,"green station cooldown supplies native250-round magazine then actual shot");
        }
        {
            scenarios++;var l=level();var p=new ServerPlayer();p.id=7;l.entities.put(7,p);var obs=new GroundObs[]{new GroundObs(7,GroundTrack.FOOT)};
            check(GroundSecondaryWeapons.currentEnemy(l,7,GroundTrack.FOOT,obs,1),"existing current target feed authorizes player");
            check(!GroundSecondaryWeapons.currentEnemy(l,7,GroundTrack.FOOT,obs,0),"absent from feed");p.dead=true;check(!GroundSecondaryWeapons.currentEnemy(l,7,0,obs,1),"dead target");p.dead=false;
            p.exempt=true;check(!GroundSecondaryWeapons.currentEnemy(l,7,0,obs,1),"creative/spectator campaign exemption");p.exempt=false;
            l.entities.put(7,new net.minecraftforge.common.util.FakePlayer());check(!GroundSecondaryWeapons.currentEnemy(l,7,0,obs,1),"fake driver cannot be target");
            l.entities.put(7,new SiegeSoldier());check(!GroundSecondaryWeapons.currentEnemy(l,7,0,obs,1),"same-side campaign infantry cannot be target");
        }
        {
            scenarios++;var l=level();var guns=new ArrayList<TestHmg>();for(int i=0;i<6;i++)guns.add(gun(l,i));
            var target=new ServerPlayer();target.id=7;l.entities.put(7,target);var obs=new GroundObs[]{new GroundObs(7,0)};var tac=tactician(l.time);var picture=new GroundPicture();var controller=new GroundSecondaryWeapons(42);
            int scans=CrewShipScan.scans,calls=BreadHmgFire.calls;controller.tick(l,l.time,tac,picture,obs,1);
            check(BreadHmgFire.calls-calls==4,"bounded four devices serviced per tank tick");
            controller.tick(l,l.time,tac,picture,obs,1);check(BreadHmgFire.calls-calls==4,"duplicate same game tick suppressed");
            l.time++;controller.tick(l,l.time,tac,picture,obs,1);check(guns.stream().allMatch(g->g.rounds==4),"round robin services all six mounts without starving last devices");
            check(CrewShipScan.scans-scans==1,"scan not repeated each service tick");
            calls=BreadHmgFire.calls;tac.memory.track.shared=true;l.time+=3;controller.tick(l,l.time,tac,picture,obs,1);check(BreadHmgFire.calls==calls,"shared target stops native fire");
            tac.memory.track.shared=false;picture.hp=0;l.time++;controller.tick(l,l.time,tac,picture,obs,1);check(BreadHmgFire.calls==calls,"dead tank stops native fire");
            picture.hp=1;l.loaded=false;l.time++;controller.tick(l,l.time,tac,picture,obs,1);check(controller.status().contains("副武器 0"),"unloaded own hull drops references");
            l.loaded=true;l.server.sameThread=false;l.time++;controller.tick(l,l.time,tac,picture,obs,1);check(BreadHmgFire.calls==calls,"off thread ignored");
        }
        {
            scenarios++;var l=level();var g=gun(l,0);g.rounds=0;
            check(!GroundSecondaryReload.ready(g,100,60),"new persistent cooldown");
            check(!GroundSecondaryReload.ready(g,90,60),"time rollback restarts full cooldown");
            check(!GroundSecondaryReload.ready(g,149,60)&&GroundSecondaryReload.ready(g,150,60),"rollback cannot bypass interval");
            var loaded=new TestHmg(l,g.pos,LOW);loaded.data.values.putAll(g.data.values);
            check(GroundSecondaryReload.ready(loaded,150,60),"timer survives BE persistent data save/load boundary");
            GroundSecondaryReload.reset(loaded);check(loaded.data.values.isEmpty(),"completion clears own timer keys");
        }
        {
            scenarios++;var l=level();var target=new ServerPlayer();target.id=7;l.entities.put(7,target);var obs=new GroundObs[]{new GroundObs(7,0)};
            for(int i=0;i<8;i++){var aps=new net.minecraft.world.level.block.entity.BlockEntity(l,new BlockPos(i,1,0),"radaraddon:aps_type_1_green");l.blocks.put(aps.pos,aps);}
            var ur=new net.minecraft.world.level.block.entity.BlockEntity(l,new BlockPos(0,0,0),"radaraddon:ur77_launcher");l.blocks.put(ur.pos,ur);
            var tac=tactician(l.time);var picture=new GroundPicture();var c=new GroundSecondaryWeapons(42);int defenses=GroundTankAps.calls,attack=GroundUr77Guns.calls,releases=GroundTankAps.releases;
            c.tick(l,l.time,tac,picture,obs,1);
            check(GroundTankAps.calls-defenses==8&&GroundUr77Guns.calls-attack==1,"all APS refreshed without starving UR77 attack budget");
            c.tick(l,l.time,tac,picture,obs,1);check(GroundTankAps.calls-defenses==8,"duplicate tank tick cannot double service defenses");
            l.time++;c.tick(l,l.time,tac,picture,obs,1);check(GroundTankAps.calls-defenses==16,"APS lease refreshed every tick, no redstone requirement");
            picture.hp=0;l.time++;c.tick(l,l.time,tac,picture,obs,1);check(GroundTankAps.releases-releases==8&&c.status().contains("APS 0"),"dead tank immediately releases all APS control");
        }
        System.out.println("PASS full tank secondary production classes: "+scenarios+" scenarios / "+checks+" assertions; explicit engine and native-shot boundaries");
    }
}
