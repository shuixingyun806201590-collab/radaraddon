package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontArmor;
import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.campaign.front.FrontPass;
import com.yourname.radaraddon.campaign.front.FrontSector;

/** Geometry only. No synthetic world is treated as proof that a TAOV hull was assembled. */
public final class FrontTankCheck {
    private static boolean room(int coord, int player) {
        return Math.abs(((coord-10)>>4)-(player>>4))<=5
                && Math.abs(((coord+10)>>4)-(player>>4))<=5;
    }
    private static boolean fits(FrontSector section,int side,int col,int offset,int x,int z) {
        var e=section.edge();
        int sign=side==0?e.home():-e.home();
        int m=section.line(col,sign)+sign*offset;
        int u=e.x(col,m),v=e.z(col,m);
        return (m-e.at(col))*sign>10 && col>=section.from()+10 && col<section.to()-10
                && room(u,x) && room(v,z) && Math.hypot(u-x,v-z)>=32;
    }
    public static void main(String[] args) {
        var march=new FrontTankMarch();
        march.update(0);
        assert march.offset(0)==250;
        march.update(400);
        assert march.offset(0)==150;
        var copy=new FrontTankMarch();
        copy.restore(march.elapsed());copy.update(10000);
        assert copy.offset(0)==150;
        copy.update(10100);
        assert copy.offset(0)==125;
        copy.restore(-9);assert copy.remaining()==250;
        copy.restore(Integer.MAX_VALUE);assert copy.remaining()==0;
        assert !FrontTankMarch.canDeploy(false,500,539);
        assert FrontTankMarch.canDeploy(false,500,540);
        assert FrontTankMarch.canDeploy(true,500,500);
        assert FrontPass.clear(0,127,0,5,(k,m)->64);
        assert !FrontPass.clear(0,129,0,5,(k,m)->64);
        assert !FrontPass.clear(0,-94,0,5,(k,m)->m==-70?FrontPass.UNKNOWN:64);
        assert !FrontPass.clear(0,101,0,5,(k,m)->m==80?60:64);
        var timing=new FrontArmor();timing.destroyed(0,300);
        assert !timing.ready(0,6299)&&timing.ready(0,6300)&&timing.ready(1,300);
        int total=0,previous=0,current=0;
        for(int seed=0;seed<1024;seed++)for(boolean close:new boolean[]{false,true}){
            int x=5226,z=6912;
            var e=(seed&1)==0?new FrontEdge(-1,-2,5120,z,5312,z,1,seed,close)
                    :new FrontEdge(-1,-2,x,6816,x,7008,-1,seed,close);
            var sector=FrontSector.at(e,e.lo()+96);
            for(int side=0;side<2;side++){
                boolean old=false,newer=false;
                for(int n=0;n<192;n++){
                    int k=sector.from()+(17*n+96)%192;
                    old|=fits(sector,side,k,32,x,z);
                    int sign=side==0?e.home():-e.home();
                    int candidate=FrontTankPad.depth(sector,sign,k,10,n,copy.offset(n));
                    newer|=fits(sector,side,k,candidate,x,z);
                }
                total++;if(old)previous++;if(newer)current++;
                assert newer : seed+" side="+side+" close="+close;
            }
        }
        System.out.println("PASS 5-chunk geometry candidates="+total+" old="+previous+" new="+current);
    }
}
