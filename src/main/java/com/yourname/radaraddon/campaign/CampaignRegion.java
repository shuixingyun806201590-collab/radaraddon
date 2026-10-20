package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
public final class CampaignRegion {
    public int id,color; public double[] x=new double[12],z=new double[12];
    public final java.util.List<net.minecraft.world.phys.Vec3> exclusions=new java.util.ArrayList<>();
    /** 据点挖出的洞（x, 半径, z），由 CampaignFront 每秒按 CampaignSavedData.sites 重建，不存档。 */
    public final java.util.List<net.minecraft.world.phys.Vec3> holes=new java.util.ArrayList<>();
    public boolean contains(double px,double pz){for(var hole:exclusions)if(Math.hypot(px-hole.x,pz-hole.z)<hole.y)return false;for(var hole:holes)if(Math.hypot(px-hole.x,pz-hole.z)<hole.y)return false;boolean in=false;for(int i=0,j=x.length-1;i<x.length;j=i++)if((z[i]>pz)!=(z[j]>pz)&&px<(x[j]-x[i])*(pz-z[i])/(z[j]-z[i])+x[i])in=!in;return in;}
    public CompoundTag save(){CompoundTag t=new CompoundTag();t.putInt("id",id);t.putInt("color",color);for(int i=0;i<x.length;i++){t.putDouble("x"+i,x[i]);t.putDouble("z"+i,z[i]);}net.minecraft.nbt.ListTag holes=new net.minecraft.nbt.ListTag();for(var h:exclusions){CompoundTag a=new CompoundTag();CampaignUnit.vector(a,"c",h);holes.add(a);}t.put("exclusions",holes);return t;}
    public static CampaignRegion load(CompoundTag t){CampaignRegion r=new CampaignRegion();r.id=t.getInt("id");r.color=t.getInt("color");for(int i=0;i<12;i++){r.x[i]=t.getDouble("x"+i);r.z[i]=t.getDouble("z"+i);}for(var a:t.getList("exclusions",10)){var h=CampaignUnit.vector((CompoundTag)a,"c");if(Double.isFinite(h.lengthSqr())&&h.y>0&&r.exclusions.size()<128)r.exclusions.add(h);}return r;}
}
