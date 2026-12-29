package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.RemoteBattle;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** A campaign armour slot with stable identity and service progress. A parked hull has no ship id, leases or player credit. */
final class FrontHull {
    private static final int[] EMPTY=new int[0];
    static final double MAX=150;
    final boolean home;
    final java.util.UUID token;
    final FrontService service;
    String model="n54";
    BlockPos pos;
    double loss;
    FrontHull(boolean home,BlockPos pos,double loss){
        this(home,pos,java.util.UUID.randomUUID(),new FrontService());
        this.loss=loss;
        if(loss>0)service.hit(loss/MAX);
    }
    private FrontHull(boolean home,BlockPos pos,java.util.UUID token,FrontService service){
        this.home=home;this.pos=pos;this.token=token;this.service=service;this.loss=service.loss()*MAX;
    }
    static FrontHull park(FrontTank v,Object ship){
        Vec3 at=VsPhysics.worldPos(ship);
        if(!CampaignIntel.inWorld(at) || !Double.isFinite(at.y))return null;
        var parked=new FrontHull(v.home,BlockPos.containing(at),v.token,v.service);
        parked.model=v.model;
        return parked;
    }
    RemoteBattle frame(long key,int i,long now){
        var f=new RemoteBattle("N"+key+"/"+i,null,RemoteBattle.TANK,false,
                pos.getX()+.5,pos.getY()+1,pos.getZ()+.5,service.canFire() && now/20%5==0,0,EMPTY,EMPTY);
        if(home)f.friendlyPost();
        return f;
    }
    CompoundTag save(int i){
        var row=new CompoundTag();
        row.putInt("slot",i);row.putBoolean("home",home);row.putLong("at",pos.asLong());
        if("ifv8".equals(model))row.putString("armorModel",model);
        row.putDouble("loss",loss);row.putUUID("spawn",token);service.save(row);return row;
    }
    static FrontHull load(CompoundTag row){
        double loss=row.getDouble("loss");
        if(!row.contains("at") || !(loss>=0 && loss<MAX))return null;
        var service=new FrontService();
        service.load(row);
        if(service.loss()>=1)return null;
        var token=row.hasUUID("spawn")?row.getUUID("spawn"):java.util.UUID.randomUUID();
        var hull=new FrontHull(row.getBoolean("home"),BlockPos.of(row.getLong("at")),token,service);
        if("ifv8".equals(row.getString("armorModel")))hull.model="ifv8";
        return hull;
    }
}
