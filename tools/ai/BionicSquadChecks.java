package com.yourname.radaraddon.campaign.soldier;

import java.util.Arrays;
import java.util.UUID;
import static com.yourname.radaraddon.campaign.soldier.SquadTemplate.*;
import static com.yourname.radaraddon.campaign.soldier.SoldierKind.*;

public final class BionicSquadChecks {
    private static void deployment(){
        var floor=new SoldierGround(){
            public boolean solid(int x,int y,int z){return y<64;}
            public boolean standable(int x,int y,int z){return y==64;}
        };
        for(int[] forward:new int[][]{{1,0},{0,1},{-1,0},{0,-1}}){
            int fx=forward[0],fz=forward[1];
            var posts=new java.util.ArrayList<int[]>();
            for(int sign:new int[]{1,-1}){
                var t=sign>0?SPIDER_HERDER:ASH_FOG_WALKER;
                var cells=BionicFormation.spread(floor,32*fx+sign*7*fz,64,32*fz-sign*7*fx,sign,fx,fz);
                assert cells.length==t.size();
                for(int i=0;i<cells.length;i++){
                    var cell=cells[i];
                    double d=Math.hypot(cell[0],cell[1]);
                    assert !SoldierPathBudget.asleep(d) && SoldierPathBudget.look(d)==5;
                    int kind=t.roster(0)[i];
                    var player=new SoldierContact(SoldierContact.PERSON,123,d,true,false);
                    var exempt=new SoldierContact(SoldierContact.PERSON,456,1,true,true);
                    assert SoldierTargets.pick(kind,java.util.List.of(exempt,player),0)==(kind==RPG?-1:1);
                    if(t.equipment(i)==SMOKE){
                        assert d<38 && d-24<14;
                        var lob=SoldierGrenadeBallistics.lob(24,-1.4,false);
                        assert lob!=null && lob[2]<36;
                    }
                    posts.add(cell);
                }
            }
            assert posts.size()==11;
            // No teammate is between a muzzle and the player inside the one-block friendInLine clearance.
            for(var a:posts)for(var b:posts)if(a!=b){
                double dx=a[0]-b[0],dz=a[1]-b[1],len=Math.hypot(a[0],a[1]);
                double along=(dx*a[0]+dz*a[1])/len;
                assert Math.hypot(dx,dz)>=2;
                if(along>=.5 && along<len)assert Math.abs(dx*a[1]-dz*a[0])/len>=1;
            }
        }
    }
    public static void main(String[] args){
        deployment();
        assert SPIDER_HERDER.order==23 && ASH_FOG_WALKER.order==24;
        assert Arrays.equals(SPIDER_HERDER.roster(0),new int[]{RIFLE,SNIPER,RPG,RIFLE,RIFLE});
        assert Arrays.equals(ASH_FOG_WALKER.roster(0),new int[]{RIFLE,LMG,LMG,RIFLE,RIFLE,RIFLE});
        for(var t:values()){
            assert forOrder(t.order)==t && testOffset(t.testOffset);
            for(int i=0;i<t.size();i++){
                if(t==SPIDER_HERDER)assert t.equipment(i)==(i==0?BEACON:HERDER);
                else if(t==ASH_FOG_WALKER)assert t.equipment(i)==(i==5?SMOKE:ASH);
                else assert t.equipment(i)>=0 && t.equipment(i)<=5;
            }
        }
        for(int i=-80;i<80;i++)assert common(i)==values()[2+Math.floorMod(i,8)];
        UUID a=new UUID(2,3),b=new UUID(4,5),victim=new UUID(6,7);
        var m=new BionicMark(123,4,a,victim,false,12,100,-13);
        assert m.current(123) && m.current(362) && !m.current(122) && !m.current(363);
        assert m.blocks(124,4,b,false) && m.blocks(124,5,victim,false);
        assert !m.blocks(124,5,b,false) && !m.blocks(124,4,b,true) && !m.blocks(363,4,victim,false);
        int[] tries={0};
        for(int tick=100;tick<500;tick++)m.offer(tick,()->++tries[0]==3);
        assert tries[0]==3; // two unavailable checks, exactly one successful handoff
        var pending=new BionicMark(120,4,a,victim,false,1,2,3);
        tries[0]=0;
        for(int tick=100;tick<500;tick++)pending.offer(tick,()->++tries[0]<0);
        assert tries[0]==24;
        assert !SoldierSide.hittable(SoldierSide.ENEMY,false,SoldierSide.ENEMY);
        assert SoldierSide.hittable(SoldierSide.ENEMY,false,SoldierSide.FRIENDLY);
        assert !SoldierSide.hittable(SoldierSide.FRIENDLY,true,SoldierSide.NONE);
        assert BionicMask.active(false,0,1,0) && BionicMask.active(false,0,.7,.9);
        assert BionicMask.active(false,.4,0,0) && BionicMask.active(true,0,0,0);
        assert !BionicMask.active(false,0,.3,0) && !BionicMask.breathing(false,0);
        // A landing is one area incident even when two witnesses are in the 24-block radius.
        var landing=new SquadStress();
        landing.report(50,a,35,false);
        landing.report(50,b,35,false);
        landing.tick(51);
        assert landing.pressure()==35 && landing.mood()==SquadMood.NERVOUS;
        landing.report(65,b,35,false);
        landing.tick(66);
        assert landing.pressure()==70 && landing.mood()==SquadMood.PINNED;
        var stress=new SquadStress();
        stress.report(50,a,33,false); stress.report(50,b,33,false); stress.tick(51);
        assert stress.pressure()==33 && stress.mood()==SquadMood.NERVOUS;
        stress.report(66,a,33,false); stress.tick(67);
        assert stress.pressure()==66 && stress.mood()==SquadMood.PINNED;
        var filtered=new SquadStress();
        for(int t:new int[]{50,66}){
            filtered.report(t,a,BionicMask.weight(35),false);
            filtered.report(t,b,BionicMask.weight(35),false);
        }
        filtered.tick(67);
        assert filtered.pressure()==18 && filtered.mood()==SquadMood.CALM;
        System.out.println("PASS 4 facings, 11 actors at 32m, target selection, smoke arc, 240t contact expiry, one claimant, weather, 2-witness suppression");
    }
}
