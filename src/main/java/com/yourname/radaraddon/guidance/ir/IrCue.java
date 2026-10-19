package com.yourname.radaraddon.guidance.ir;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/**
 * 发射前导引头捕获到的热源，交给导弹当初始指向（不是身份锁：导弹升空后仍只认热点）。
 * kind 沿用 IrHeatSource（SHIP/LIVING/CAMPAIGN），干扰弹/太阳记成 POS（只记世界位置）。
 */
public final class IrCue {
    public static final int POS=5;
    public final int kind;public final long shipId,contact;public final UUID entity;public final Vec3 pos;
    public IrCue(int kind,long shipId,long contact,UUID entity,Vec3 pos){this.kind=kind;this.shipId=shipId;this.contact=contact;this.entity=entity;this.pos=pos==null?Vec3.ZERO:pos;}
    public static IrCue of(IrHeatSource h){
        if(h==null)return null;
        int k=h.kind==IrHeatSource.FLARE||h.kind==IrHeatSource.SUN?POS:h.kind;
        return new IrCue(k,h.shipId,h.contact,h.entity,h.pos);
    }
    public static IrCue ship(long id,Vec3 pos){return new IrCue(IrHeatSource.SHIP,id,0,null,pos);}
    /** 捕获到的是 VS 船时返回船号，否则 0（AI/火控按船号比对用）。 */
    public long shipOrZero(){return kind==IrHeatSource.SHIP?shipId:0L;}
    /** 交接比对用的短键。 */
    public String key(){
        return switch(kind){
            case IrHeatSource.SHIP->"ship:"+shipId;
            case IrHeatSource.LIVING->"ent:"+entity;
            case IrHeatSource.CAMPAIGN->"cmp:"+contact;
            default->"pos:"+Math.round(pos.x)+","+Math.round(pos.y)+","+Math.round(pos.z);
        };
    }
    public void save(CompoundTag t,String p){
        t.putInt(p+"k",kind);t.putLong(p+"s",shipId);t.putLong(p+"c",contact);if(entity!=null)t.putUUID(p+"e",entity);
        t.putDouble(p+"x",pos.x);t.putDouble(p+"y",pos.y);t.putDouble(p+"z",pos.z);
    }
    public static IrCue load(CompoundTag t,String p){
        if(!t.contains(p+"k"))return null;
        Vec3 v=new Vec3(t.getDouble(p+"x"),t.getDouble(p+"y"),t.getDouble(p+"z"));if(!Double.isFinite(v.lengthSqr()))return null;
        return new IrCue(t.getInt(p+"k"),t.getLong(p+"s"),t.getLong(p+"c"),t.hasUUID(p+"e")?t.getUUID(p+"e"):null,v);
    }
}
