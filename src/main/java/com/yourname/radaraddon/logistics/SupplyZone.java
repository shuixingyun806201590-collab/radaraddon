package com.yourname.radaraddon.logistics;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

record SupplyZone(BlockPos min,BlockPos max) {
    static SupplyZone of(BlockPos a,BlockPos b){
        return new SupplyZone(new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ())),
            new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ())));
    }
    boolean fits(int slot){return SupplyRules.area(slot,max.getX()-min.getX()+1,max.getY()-min.getY()+1,max.getZ()-min.getZ()+1);}
    boolean inside(BlockPos c,int radius){
        double dx=Math.max(Math.abs(c.getX()-min.getX()),Math.abs(c.getX()-max.getX()));
        double dz=Math.max(Math.abs(c.getZ()-min.getZ()),Math.abs(c.getZ()-max.getZ()));
        return dx*dx+dz*dz<=radius*radius && min.getY()>=c.getY()-radius && max.getY()<=c.getY()+radius;
    }
    boolean overlaps(SupplyZone z){
        return min.getX()<=z.max.getX()&&max.getX()>=z.min.getX() && min.getY()<=z.max.getY()&&max.getY()>=z.min.getY()
            && min.getZ()<=z.max.getZ()&&max.getZ()>=z.min.getZ();
    }
    boolean has(BlockPos p){
        return p.getX()>=min.getX()&&p.getX()<=max.getX()&&p.getY()>=min.getY()&&p.getY()<=max.getY()
            &&p.getZ()>=min.getZ()&&p.getZ()<=max.getZ();
    }
    Vec3 landing(){return new Vec3(((double)min.getX()+max.getX()+1)*.5,min.getY()+1,((double)min.getZ()+max.getZ()+1)*.5);}
    CompoundTag tag(int i){
        var t=new CompoundTag();t.putInt("type",i);t.putLong("a",min.asLong());t.putLong("b",max.asLong());return t;
    }
}
