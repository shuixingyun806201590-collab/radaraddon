package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/**
 * 据点（用户 10-20）：被摧毁节点的原址。玩家坚守满 need 即占领（控制区在此处挖出 CAPTURED_R 的洞）；
 * 敌方从本区工兵补给点出动工兵直升机夺回。半径变化由客户端按 changedAt 插值成收缩/恢复动画。
 */
public final class CampaignSite {
    public static final int CONTESTED=0,CAPTURED=1,CLOSING=2;
    /** 控制区上挖出的洞：争夺中收缩一圈，占领后更大。 */
    public static final double CONTESTED_R=900,CAPTURED_R=2000;
    /** 客户端收缩/恢复动画时长（tick）；服务器端洞的半径即时生效。 */
    public static final long ANIM_TICKS=200;
    public int id,node,zone,state;
    public String nodeType="PAC";
    public Vec3 pos=Vec3.ZERO;
    public double radius,fromRadius;
    public long changedAt,createdAt;
    /** 坚守进度与所需（tick）；lastHeld = 最近一次有人在据点内。 */
    public long hold,need,lastHeld;
    /** 下一波轰炸机时刻；当前波次编队 group（0 = 没有在空中的波次）。 */
    public long nextWave;public int waveGroup;
    /** 快速测试：所有等待按秒级缩短（/campaign capture fast|start）。 */
    public boolean fast;
    public UUID holder;
    /** 夺回：下一次出动时刻、在途工兵单位、着陆计时（tick）。 */
    public long nextRetake,landing;public UUID engineer;

    public boolean active(){return state==CONTESTED||state==CAPTURED;}
    /** 当前（动画中）的洞半径。 */
    public double radiusAt(long clock){double t=Math.max(0,Math.min(1,(clock-changedAt)/(double)ANIM_TICKS));t=t*t*(3-2*t);return fromRadius+(radius-fromRadius)*t;}
    public void animateTo(double target,long clock){fromRadius=radiusAt(clock);radius=target;changedAt=clock;}

    public CompoundTag save(){CompoundTag t=new CompoundTag();t.putInt("id",id);t.putInt("node",node);t.putInt("zone",zone);t.putInt("state",state);t.putString("type",nodeType);CampaignUnit.vector(t,"p",pos);
        t.putDouble("r",radius);t.putDouble("r0",fromRadius);t.putLong("changed",changedAt);t.putLong("created",createdAt);t.putLong("hold",hold);t.putLong("need",need);t.putLong("held",lastHeld);
        t.putLong("wave",nextWave);t.putInt("group",waveGroup);t.putBoolean("fast",fast);if(holder!=null)t.putUUID("holder",holder);t.putLong("retake",nextRetake);t.putLong("landing",landing);if(engineer!=null)t.putUUID("engineer",engineer);return t;}
    public static CampaignSite load(CompoundTag t){CampaignSite s=new CampaignSite();s.id=t.getInt("id");s.node=t.getInt("node");s.zone=t.getInt("zone");s.state=t.getInt("state");s.nodeType=t.getString("type");s.pos=CampaignUnit.vector(t,"p");
        s.radius=t.getDouble("r");s.fromRadius=t.getDouble("r0");s.changedAt=t.getLong("changed");s.createdAt=t.getLong("created");s.hold=t.getLong("hold");s.need=t.getLong("need");s.lastHeld=t.getLong("held");
        s.nextWave=t.getLong("wave");s.waveGroup=t.getInt("group");s.fast=t.getBoolean("fast");if(t.hasUUID("holder"))s.holder=t.getUUID("holder");s.nextRetake=t.getLong("retake");s.landing=t.getLong("landing");if(t.hasUUID("engineer"))s.engineer=t.getUUID("engineer");
        if(s.zone<0||s.zone>=4||s.state<0||s.state>CLOSING||s.need<=0||s.hold<0||!Double.isFinite(s.pos.lengthSqr())||!Double.isFinite(s.radius)||!Double.isFinite(s.fromRadius)||!CampaignNode.validType(s.nodeType))
            throw new IllegalArgumentException("Invalid campaign site");return s;}
}
