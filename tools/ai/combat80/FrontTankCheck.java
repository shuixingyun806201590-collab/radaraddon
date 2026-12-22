package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontArmor;
import com.yourname.radaraddon.campaign.front.FrontApproach;
import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.campaign.front.FrontPass;
import com.yourname.radaraddon.campaign.front.FrontSector;

/** Geometry only. No synthetic world is treated as proof that a TAOV hull was assembled. */
public final class FrontTankCheck {
    public static void main(String[] args) {
        assert FrontTankMarch.fraction(30)==1;
        assert FrontTankMarch.fraction(250)*250==28;
        assert !FrontTankMarch.canDeploy(false,500,539);
        assert FrontTankMarch.canDeploy(false,500,540);
        assert FrontTankMarch.canDeploy(true,500,500);
        assert FrontPass.clear(0,127,0,5,(k,m)->64);
        assert !FrontPass.clear(0,129,0,5,(k,m)->64);
        assert !FrontPass.clear(0,-94,0,5,(k,m)->m==-70?FrontPass.UNKNOWN:64);
        assert !FrontPass.clear(0,101,0,5,(k,m)->m==80?60:64);
        var timing=new FrontArmor();timing.destroyed(0,300);
        assert !timing.ready(0,6299)&&timing.ready(0,6300)&&timing.ready(1,300);
        int total=0;
        for(int strips=1;strips<=12;strips++){
            var edge=new FrontEdge(-1,-2,-384,0,0,0,1,123,true);
            int span=strips*32;
            var sector=new FrontSector(edge,-span,0);
            for(int slot=0;slot<3;slot++){
                var seen=new boolean[span][49];
                for(int a=0;a<span*50;a++){
                    int column=FrontTankPad.column(sector,slot,a)-sector.from();
                    int depth=FrontTankPad.depth(sector,a)-226;
                    if(a<5)assert depth==new int[]{24,36,48,12,0}[a];
                    if(a<span*5)assert !seen[column][depth] : "repeated a pad before completing coarse sweep";
                    seen[column][depth]=true;
                }
                for(var row:seen)for(boolean probed:row)assert probed : "unsampled rear pad";
            }
        }
        for(int slope:new int[]{-384,-289,-86,0,73,235,384})
            for(boolean along:new boolean[]{false,true})for(boolean close:new boolean[]{false,true}){
                var e=along?new FrontEdge(-1,-2,-384,-100,0,-100+slope,1,slope,close)
                        :new FrontEdge(-1,-2,-100,-384,-100+slope,0,-1,slope,close);
                // Diagonal equality selects X as major, so use only sorted edges.
                if(e.lo()>=e.hi())continue;
                var sector=FrontSector.at(e,e.lo()+192);
                for(int side:new int[]{1,-1})for(int slot=0;slot<3;slot++){
                    var bend=FrontTankMarch.flank(sector,slot,side,204);
                    var end=FrontTankMarch.flank(sector,slot,side,56);
                    int station=e.major(end.getX(),end.getZ());
                    assert station==e.major(bend.getX(),bend.getZ());
                    assert Math.abs(sector.clamp(station)-station)>=26;
                    assert (e.minor(bend.getX(),bend.getZ())-e.minor(end.getX(),end.getZ()))*side>=148;
                    assert FrontTankMarch.left(sector,0)==FrontTankMarch.left(sector,1);
                    assert FrontTankMarch.left(sector,0)!=FrontTankMarch.left(sector,2);
                    for(int attempt:new int[]{0,1,2,190,380,9999,1000000}){
                        int k=FrontTankPad.column(sector,slot,attempt);
                        int distance=FrontTankPad.depth(sector,attempt);
                        int dk=FrontApproach.rearMajor(e,k,side,distance)-k;
                        int dm=FrontApproach.rearMinor(sector,k,side,distance)-sector.line(k,side);
                        assert k==sector.clamp(k);
                        int post=FrontApproach.observedPost(e,k+dk,sector.line(k,side)+dm);
                        assert Math.abs(post-k)<=10 : "lost observer at rear: "+k+" => "+post;
                        assert Math.abs(Math.hypot(dk,dm)-distance)<1;
                        double a=e.hi()-e.lo(),b=e.minor(e.bx(),e.bz())-e.minor(e.ax(),e.az());
                        double depth=(a*dm-b*dk)*side/Math.hypot(a,b);
                        assert depth>225 && depth<275;
                        assert Math.abs(a*dk+b*dm)/Math.hypot(a,b)<1;
                        total++;
                    }
                }
            }
        System.out.println("PASS rear normal, repeated attempts and both sides="+total);
    }
}
