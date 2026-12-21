package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.RemoteBattle;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** One previously verified N-54. A parked hull has no ship id, leases or player credit. */
final class FrontHull {
    private static final int[] EMPTY=new int[0];
    static final double MAX=150;
    final boolean home;
    final BlockPos pos;
    double loss;
    FrontHull(boolean home,BlockPos pos,double loss){
        this.home=home;this.pos=pos;this.loss=loss;
    }
    static FrontHull park(FrontTank v,Object ship){
        Vec3 at=VsPhysics.worldPos(ship);
        if(!CampaignIntel.inWorld(at) || !Double.isFinite(at.y))return null;
        double mass=VsPhysics.mass(ship);
        double ratio=mass>1?1-AiCombatMass.effectiveMass(v.id,mass)/mass:0;
        return new FrontHull(v.home,BlockPos.containing(at),Math.max(v.carriedLoss,MAX*ratio));
    }
    void restore(ServerLevel level,FrontTank v){
        if(loss<=0)return;
        v.carriedLoss=loss;
        AiCombatMass.remoteLoss(level,v.id,loss/MAX);
    }
    RemoteBattle frame(long key,int i,long now){
        var f=new RemoteBattle("N"+key+"/"+i,null,RemoteBattle.TANK,false,
                pos.getX()+.5,pos.getY()+1,pos.getZ()+.5,now/20%5==0,0,EMPTY,EMPTY);
        if(home)f.friendlyPost();
        return f;
    }
    CompoundTag save(int i){
        var row=new CompoundTag();
        row.putInt("slot",i);row.putBoolean("home",home);row.putLong("at",pos.asLong());
        row.putDouble("loss",loss);return row;
    }
    static FrontHull load(CompoundTag row){
        double loss=row.getDouble("loss");
        if(!row.contains("at") || !(loss>=0 && loss<MAX))return null;
        return new FrontHull(row.getBoolean("home"),BlockPos.of(row.getLong("at")),loss);
    }
}
