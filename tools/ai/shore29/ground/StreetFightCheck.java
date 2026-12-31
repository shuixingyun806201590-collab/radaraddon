package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignConfig;
import com.yourname.radaraddon.campaign.siege.*;
import java.util.Random;

public final class StreetFightCheck implements SoldierGround {
    static int assertions;
    static void check(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
        assertions++;
    }
    public boolean solid(int x,int y,int z){return x==11&&y==1&&z==0;}
    public boolean standable(int x,int y,int z){return y==0&&!(x==5&&z==2);}
    static void director(){
        var cfg=new CampaignConfig();
        String key="siege_infantry_cap";
        check(cfg.get(key)==40,"default");
        check(cfg.set(key,24)&&cfg.set(key,64),"bounds");
        for(double n:new double[]{23,65,24.5,-4,Double.NaN})check(!cfg.set(key,n),"reject "+n);
        check(SiegeDirector.budgetFor(1,1)==12&&SiegeDirector.budgetFor(2,1)==16,"points");
        check(SiegeStrength.INTERVAL==1500&&SiegeDirector.TANK_CAP==3,"muster");
        for(int t=1;t<=540;t++)check(SiegeStrength.crossed(t,360)==(t%18==0),"crossed "+t);
        for(int n=1;n<10;n++){
            int cap=SiegeDirector.scaled(40,n);
            check(cap==Math.min(64,40+6*(n-1)),"scaling");
            var d=new SiegeDirector(2306);
            var in=new SiegeDirectorInput();
            in.players=n;in.infantry=true;in.liveTanks=3;in.sectors=7;in.frontTarget=0;in.helicopterOnCooldown=true;
            for(int t=1;t<=17;t++)check(d.step(in,1)==null,"too early");
            var wave=d.step(in,1);
            check(wave!=null&&wave.kind==SiegeDirector.INFANTRY,"wave 18");
            in.liveInfantry=cap-3;
            for(int t=0;t<600;t++)check(d.step(in,1)==null,"no spill");
            var city=new SiegeCity(0,false,new int[20],new double[20],new boolean[20][20],42);
            city.infantryCap=cap;
            int total=0;
            for(var q:city.garrisonSquads())total+=q[1];
            check(total==cap-cap%4,"garrison");
        }
    }
    static void budget(){
        SoldierPathBudget.clear();
        int[] granted=new int[40];
        for(int t=1;t<=600;t++){
            int count=0;
            for(int i=0;i<40;i++){
                if(SoldierPathBudget.request(t,i/5,i,false,64)){
                    count++;granted[i]++;
                }
                SoldierPathBudget.cover(t,64);
                SoldierPathBudget.ray(t,4,64);
            }
            check(count==16&&SoldierPathBudget.paths(t)==16,"paths");
            check(SoldierPathBudget.covers(t)==6&&SoldierPathBudget.rays(t)==160 && SoldierPathBudget.ray(t,16) && !SoldierPathBudget.ray(t,1),"budget");
        }
        for(int n:granted)check(n>0,"starvation");
        SoldierPathBudget.clear();
        for(int i=0;i<25;i++){
            check(SoldierPathBudget.request(1,i/5,i,false,97)==(i<8),"far path");
            check(SoldierPathBudget.cover(1,97)==(i<3),"far cover");
            check(SoldierPathBudget.ray(1,4,97)==(i<20),"far rays");
        }
        check(SoldierPathBudget.repath(97)==55&&SoldierPathBudget.look(97)>=20,"far cadence");
        check(SoldierPathBudget.ray(1,96,64)&&!SoldierPathBudget.ray(1,1,64),"near reserve");
        check(!SoldierPathBudget.retry(1,97)&&SoldierPathBudget.retry(1,64),"second search charge");
        for(int i=0;i<10;i++)SoldierPathBudget.request(1,50+i/5,100+i,true,64);
        check(SoldierPathBudget.paths(1)==16&&!SoldierPathBudget.takeFollow(1),"follow within ceiling");
    }
    static void movement(){
        StreetFightCheck w=new StreetFightCheck();
        var q=new SoldierSquad(7,1,1,20,0);
        q.lead(30,20,0);
        for(int i=0;i<50;i++)check(q.waypoint(i,0,0)==(i<24),"bounded");
        int[] out=new int[24];
        check(q.trace(30,20,2,0,0,2,w,out)==4&&out[6]==4,"wall");
        check(q.trace(31,20,3,0,0,3,w,out)==12&&out[1]==3,"other member");
        out[2]=-30;
        check(q.trace(50,20,3,0,0,3,w,out)==12&&out[2]==2,"copy");
        check(q.trace(51,20,3,0,0,3,w,out)==0,"stale");
        check(q.trace(31,35,0,0,0,0,w,out)==0,"new objective");
        check(q.trace(31,20,0,0,1,0,w,out)==0,"different floor");
        q.lead(31,10,10);q.waypoint(4,0,2);q.waypoint(5,0,3);
        check(q.trace(32,10,10,4,0,2,w,out)==0,"wall corner");
        var pos=SoldierCover.find(w,0,0,0,25,.5,false,0,0);
        check(pos!=null&&pos[0]==10,"radius ten");
    }
    static void weapons(){
        var gun=new SoldierGun(SoldierKind.RIFLE);
        for(int t=1;t<=12;t++){gun.tick(true);check(gun.shouldered()==(t==12),"raise");}
        check(SoldierPose.frame(SoldierPose.AIM,SoldierPose.HOLD,12,0,0)[1]==SoldierPose.SHOULDERED,"pose");
        check(SoldierSmoke.SQUAD_GAP==400&&SoldierBrain.ADVANCE_REST==25,"smoke");
        for(int kind:new int[]{SoldierKind.RIFLE,SoldierKind.LMG}){
            check(SoldierKind.PAUSE[kind][0]==8&&SoldierKind.PAUSE[kind][1]<=18,"short pause");
        }
        check(SoldierKind.BURST[SoldierKind.LMG][1]==8,"short burst");
        var rifle=new SoldierBrain(SoldierKind.RIFLE);
        var sense=new SoldierSense();
        sense.target=sense.seen=sense.seenFresh=sense.assault=sense.relayMove=true;
        sense.targetDist=36;
        Random rng=new Random(29);
        for(int t=0;t<18;t++)rifle.step(sense,rng);
        sense.proactive=sense.coverNear=sense.tacticPoint=true;
        check(rifle.step(sense,rng).state==SoldierBrain.ADVANCE,"approved bound");
        sense.throwing=true;
        check(rifle.step(sense,rng).go==SoldierBrain.GO_NONE,"throw before bound");
        sense.throwing=false;
        check(rifle.step(sense,rng).go==SoldierBrain.GO_TACTIC,"resume");
        var mg=new SoldierBrain(SoldierKind.LMG);
        var watch=new SoldierSense();
        watch.target=true;watch.targetDist=35;
        for(int i=0;i<42;i++)mg.step(watch,rng);
        check(mg.gun.fired>0,"mg");
        watch.target=false;watch.friendlyInLine=true;
        for(int i=0;i<20;i++)check(!mg.step(watch,rng).fire,"friendly suppression lane");
    }
    public static void main(String[] args){
        director();budget();movement();weapons();
        System.out.println("StreetFightCheck passed "+assertions);
    }
}
