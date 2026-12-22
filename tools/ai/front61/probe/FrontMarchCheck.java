package com.yourname.radaraddon.campaign.soldier;

import java.util.ArrayList;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Fake walking and real FrontMarch/terrain. Does not model collisions or A*. */
public final class FrontMarchCheck {
    public static void walk(ServerLevel level,Set<Long> missing){
        SoldierPathBudget.clear();
        var path=new ArrayList<BlockPos>();
        for(int i=1;i<30;i++)path.add(new BlockPos(0,90,250-i*250/30));
        path.add(new BlockPos(0,71,0));
        var march=new FrontMarch(path,false,0);
        var soldier=new SoldierMob();
        missing.add(ChunkPos.asLong(0,15));
        for(int t=0;t<180;t++)assert march.step(level,soldier,t);
        assert soldier.z==250;
        missing.clear();
        missing.add(ChunkPos.asLong(-2,14));
        for(int t=180;t<360;t++)assert march.step(level,soldier,t);
        assert soldier.z==250 : "path searched over cold neighbour";
        missing.clear();
        int now=360;
        while(now<1800 && march.step(level,soldier,now++)){}
        assert soldier.z==0 && soldier.moves==30 : "route stopped at "+soldier.z;
        System.out.println("Rear approach PASS 250 m / 30 legs with cold start and cold path neighbour");
    }
}

final class SoldierMob {
    int z=250,moves;
    int getBlockX(){return 0;}
    int getBlockZ(){return z;}
    double getX(){return .5;}
    double getY(){return 71;}
    double getZ(){return z+.5;}
    boolean isPassenger(){return false;}
    boolean onGround(){return true;}
    BlockPos blockPosition(){return new BlockPos(0,71,z);}
    int squad(){return 0;}
    int getId(){return 1;}
    SoldierMob getNavigation(){return this;}
    void stop(){}
    void setDeltaMovement(double x,double y,double z){throw new AssertionError("unexpected jump");}
    BlockPos createPath(BlockPos p,int close,int range){
        assert p.getY()==71 && p.getX()==0 && Math.abs(p.getZ()-z)<=9 && range==16;
        return p;
    }
    void moveTo(BlockPos p,double speed){moves++;z=p.getZ();}
}
