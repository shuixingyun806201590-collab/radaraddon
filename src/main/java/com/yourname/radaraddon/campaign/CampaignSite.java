package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/**
 * 据点（用户 10-20，10-23 改为波次防守）：PAC/岸舰节点本体与雷达被毁后的原址。全世界同时只打一个（其余 QUEUED 排队，不挖洞）；
 * 争夺中控制区挖 CONTESTED_R 的洞，玩家守 5 波（CampaignFront）：守住 = CAPTURED（洞扩到 CAPTURED_R，节点永久没了），
 * 运输直升机放下物资托盘或节点无人 = 失守（5 分钟后节点原址修复，洞收回）。半径变化由客户端按 changedAt 插值成动画。
 */
public final class CampaignSite {
    public static final int CONTESTED=0,CAPTURED=1,CLOSING=2,QUEUED=3;
    /** 争夺中的阶段：波次进行中、波间支线、托盘落地后等节点修复。 */
    public static final int WAVE=0,SIDE=1,REPAIR=2;
    /** 控制区上挖出的洞：争夺中收缩一圈，占领后更大。 */
    public static final double CONTESTED_R=900,CAPTURED_R=2000;
    /** 客户端收缩/恢复动画时长（tick）；服务器端洞的半径即时生效。 */
    public static final long ANIM_TICKS=200;
    public int id,node,zone,state;
    public String nodeType="PAC";
    public Vec3 pos=Vec3.ZERO;
    public double radius,fromRadius;
    public long changedAt,createdAt;
    /** 快速测试：所有等待按秒级缩短（原 /campaign capture fast|start 已删，旧存档里的标记仍生效）。 */
    public boolean fast;

    // ---- 波次防守（存档） ----
    public int wave,phase;
    /** 本波开始、本波结尾运输机的出动时刻（被成功投弹的轰炸机编队推后）。 */
    public long waveStart,waveEnd;
    /** 本波已出动的运输机：开场（仅第 1 波）、中段、结尾。 */
    public boolean openSent,midSent,endSent;
    /** 在途运输直升机、它是不是本波结尾那架、悬停累计（tick）。 */
    public UUID transport;public boolean transportEnd;public long hover;
    /** 支线：结束时刻、战区节点号（StrikeZone campaignNode）与位置、是否带道尔。 */
    public long sideEnd;public final List<int[]> side=new ArrayList<>();public final List<Vec3> sidePos=new ArrayList<>();
    /** 支线种类（用户 10-26）：RALLY 轰炸敌方集结点（上面的战区），MLRS 摧毁敌方火箭炮（CampaignMlrs，龙卷风炮兵连的单位与位置）；下一次支线换另一种（可选存档键）。 */
    public static final int RALLY=0,MLRS=1;
    /** Most launchers read back for one battery (a bad save cannot grow the list; CampaignMlrs.BATTERY is below it). */
    static final int MLRS_CAP=8;
    public int sideKind;public final List<UUID> mlrs=new ArrayList<>();
    /** 支线失败次数与加出来的栏位。 */
    public int failures,airExtra,bomberExtra;
    /** 空中/轰炸机栏位（SiegeSlot）与每个机种的冷却结束时刻。 */
    public final List<SiegeSlot> slots=new ArrayList<>();public final long[] ready=new long[CampaignSiege.TYPES];
    /** 轰炸机编队：group、下一编队时刻、本编队已投弹。 */
    public int formation;public long nextFormation;public boolean formationDropped;
    /** Wave the ace was sent in (CampaignAce: once, at the final wave). */
    public int aceWave;
    /** 节点内无人开始的时刻（-1 = 有人）；修复完成时刻；本波每名玩家在节点内的时长（tick）。 */
    public long emptySince=-1,repairAt;public final Map<UUID,Long> presence=new LinkedHashMap<>();
    /** 最近一次波次结算每人分得的券（客户端 H10 显示，不存档）。 */
    public transient Map<UUID,Integer> lastPay=new HashMap<>();public transient int lastPayWave;
    /** 最近一次支线失败加的栏位（HUD H9，不存档）。 */
    public transient String lastPenalty="";
    /** 第 4 波后的拦截核弹机支线（CZ-1，NukeMission）：核弹机单位、状态、开始时刻、预计落地时刻、是否虚拟投弹、是否拦截成功（可选存档键）。 */
    public UUID nukeUnit;public int nukeState;public long nukeStart,nukeImpact;public boolean nukeVirtual,nukeWon;
    /** 落地的物资托盘方块（节点修复后拆掉）。 */
    public final List<BlockPos> pallet=new ArrayList<>();

    /** 占用节点（排队、争夺、占领）：原节点不在别处重建。 */
    public boolean active(){return state==CONTESTED||state==CAPTURED||state==QUEUED;}
    /** 当前（动画中）的洞半径。 */
    public double radiusAt(long clock){double t=Math.max(0,Math.min(1,(clock-changedAt)/(double)ANIM_TICKS));t=t*t*(3-2*t);return fromRadius+(radius-fromRadius)*t;}
    public void animateTo(double target,long clock){fromRadius=radiusAt(clock);radius=target;changedAt=clock;}

    public CompoundTag save(){CompoundTag t=new CompoundTag();t.putInt("id",id);t.putInt("node",node);t.putInt("zone",zone);t.putInt("state",state);t.putString("type",nodeType);CampaignUnit.vector(t,"p",pos);
        t.putDouble("r",radius);t.putDouble("r0",fromRadius);t.putLong("changed",changedAt);t.putLong("created",createdAt);t.putBoolean("fast",fast);
        t.putInt("wave",wave);t.putInt("phase",phase);t.putLong("waveStart",waveStart);t.putLong("waveEnd",waveEnd);t.putBoolean("openSent",openSent);t.putBoolean("midSent",midSent);t.putBoolean("endSent",endSent);
        if(transport!=null)t.putUUID("transport",transport);t.putBoolean("transportEnd",transportEnd);t.putLong("hover",hover);t.putLong("sideEnd",sideEnd);
        ListTag sides=new ListTag();for(int i=0;i<side.size();i++){CompoundTag a=new CompoundTag();a.putInt("n",side.get(i)[0]);a.putInt("tor",side.get(i)[1]);CampaignUnit.vector(a,"p",sidePos.get(i));sides.add(a);}t.put("side",sides);
        t.putInt("sideKind",sideKind);ListTag ml=new ListTag();for(int i=0;i<mlrs.size();i++){CompoundTag a=new CompoundTag();a.putUUID("u",mlrs.get(i));if(side.isEmpty()&&i<sidePos.size())CampaignUnit.vector(a,"p",sidePos.get(i));ml.add(a);}t.put("mlrs",ml);
        t.putInt("failures",failures);t.putInt("airExtra",airExtra);t.putInt("bomberExtra",bomberExtra);
        ListTag ss=new ListTag();for(SiegeSlot s:slots)ss.add(s.save());t.put("slots",ss);t.putLongArray("ready",ready);
        t.putInt("aceWave",aceWave);t.putInt("formation",formation);t.putLong("nextFormation",nextFormation);t.putBoolean("formationDropped",formationDropped);t.putLong("emptySince",emptySince);t.putLong("repairAt",repairAt);
        ListTag who=new ListTag();presence.forEach((u,v)->{CompoundTag a=new CompoundTag();a.putUUID("u",u);a.putLong("t",v);who.add(a);});t.put("presence",who);
        if(nukeState!=NukeMission.NONE){t.putInt("nukeState",nukeState);if(nukeUnit!=null)t.putUUID("nukeUnit",nukeUnit);t.putLong("nukeStart",nukeStart);t.putLong("nukeImpact",nukeImpact);t.putBoolean("nukeVirtual",nukeVirtual);t.putBoolean("nukeWon",nukeWon);}
        t.putLongArray("pallet",pallet.stream().mapToLong(BlockPos::asLong).toArray());return t;}
    public static CampaignSite load(CompoundTag t){CampaignSite s=new CampaignSite();s.id=t.getInt("id");s.node=t.getInt("node");s.zone=t.getInt("zone");s.state=t.getInt("state");s.nodeType=t.getString("type");s.pos=CampaignUnit.vector(t,"p");
        s.radius=t.getDouble("r");s.fromRadius=t.getDouble("r0");s.changedAt=t.getLong("changed");s.createdAt=t.getLong("created");s.fast=t.getBoolean("fast");
        // A save from the old hold-for-two-hours sites has no wave number: CampaignFront starts it at wave 1 (wave==0). Its "wave" key is a
        // long (the next bomber wave's clock, e.g. 54000): read as the wave number it failed validation and the whole site was set aside.
        s.wave=t.contains("wave",Tag.TAG_INT)?t.getInt("wave"):0;s.phase=t.getInt("phase");s.waveStart=t.getLong("waveStart");s.waveEnd=t.getLong("waveEnd");s.openSent=t.getBoolean("openSent");s.midSent=t.getBoolean("midSent");s.endSent=t.getBoolean("endSent");
        if(t.hasUUID("transport"))s.transport=t.getUUID("transport");s.transportEnd=t.getBoolean("transportEnd");s.hover=t.getLong("hover");s.sideEnd=t.getLong("sideEnd");
        for(Tag a:t.getList("side",Tag.TAG_COMPOUND)){CompoundTag c=(CompoundTag)a;if(s.side.size()<4){s.side.add(new int[]{c.getInt("n"),c.getInt("tor")});s.sidePos.add(CampaignUnit.vector(c,"p"));}}
        s.sideKind=t.getInt("sideKind")==MLRS?MLRS:RALLY;
        // MLRS: the launchers and their positions (sidePos, shown like the zones'); no zones then.
        if(s.side.isEmpty())for(Tag a:t.getList("mlrs",Tag.TAG_COMPOUND)){CompoundTag c=(CompoundTag)a;if(c.hasUUID("u")&&s.mlrs.size()<MLRS_CAP){s.mlrs.add(c.getUUID("u"));s.sidePos.add(CampaignUnit.vector(c,"p"));}}
        s.failures=t.getInt("failures");s.airExtra=t.getInt("airExtra");s.bomberExtra=t.getInt("bomberExtra");
        for(Tag a:t.getList("slots",Tag.TAG_COMPOUND))if(s.slots.size()<16)s.slots.add(SiegeSlot.load((CompoundTag)a));
        long[] r=t.getLongArray("ready");for(int i=0;i<Math.min(r.length,s.ready.length);i++)s.ready[i]=r[i];
        s.aceWave=t.getInt("aceWave");s.formation=t.getInt("formation");s.nextFormation=t.getLong("nextFormation");s.formationDropped=t.getBoolean("formationDropped");s.emptySince=t.contains("emptySince")?t.getLong("emptySince"):-1;s.repairAt=t.getLong("repairAt");
        for(Tag a:t.getList("presence",Tag.TAG_COMPOUND)){CompoundTag c=(CompoundTag)a;if(c.hasUUID("u")&&s.presence.size()<64)s.presence.put(c.getUUID("u"),Math.max(0,c.getLong("t")));}
        for(long p:t.getLongArray("pallet"))if(s.pallet.size()<16)s.pallet.add(BlockPos.of(p));
        s.nukeState=t.getInt("nukeState");if(t.hasUUID("nukeUnit"))s.nukeUnit=t.getUUID("nukeUnit");s.nukeStart=t.getLong("nukeStart");s.nukeImpact=t.getLong("nukeImpact");s.nukeVirtual=t.getBoolean("nukeVirtual");s.nukeWon=t.getBoolean("nukeWon");
        if(s.nukeState<NukeMission.NONE||s.nukeState>NukeMission.FAILED)s.nukeState=NukeMission.NONE; // an unknown state from a newer build: the mission is dropped, not the site
        if(s.zone<0||s.zone>=4||s.state<0||s.state>QUEUED||s.phase<0||s.phase>REPAIR||s.wave<0||s.wave>CampaignSiege.WAVES||s.failures<0||s.airExtra<0||s.bomberExtra<0||s.airExtra>8||s.bomberExtra>8
                ||!Double.isFinite(s.pos.lengthSqr())||!Double.isFinite(s.radius)||!Double.isFinite(s.fromRadius)||!CampaignNode.validType(s.nodeType))
            throw new IllegalArgumentException("Invalid campaign site");return s;}
}
