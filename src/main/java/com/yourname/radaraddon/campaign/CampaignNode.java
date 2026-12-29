package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public final class CampaignNode {
    public int id,faction,reserve=4;
    public boolean temporary;
    public int occupied=-1;
    public long relief=-1;
    public Vec3 pos=Vec3.ZERO;
    public boolean placed,disabled,placing;
    boolean lossSent, radarOffline, legacyRepair;
    NodeObjectives targets;
    UUID radarKiller;
    public long nextPatrol,recoverAt,battleStart=-1,lastCombat,nextReinforcement,cooldownUntil;
    public int reinforcementBudget=-1,dispatched;
    public UUID inTransit;
    public String diagnostic="";
    /** 火控锁定（不存档，重启后重新锁）：锁定的玩家载具、开始时刻、为什么没发射（/campaign debug）。 */
    public long lockShip,lockSince=-1,lockSeen=-100000;public String fireWhy="";
    /** 落位整轮失败后下次再试的时刻（不存档）。 */
    public long seatRetryAt;
    /** 上一次对载具发射的时刻（不存档）：同一节点的两个发射架错开发射，不再同时出弹在目标处连环殉爆。 */
    public long lastSalvo=-100000;
    /** 连续落位失败轮数（不存档）：到 CampaignBases.SEAT_GIVE_UP 换址。 */
    public int seatFails;
    /** N-1（不存档）：落位失败而换走的旧址 {x,z}，最近 16 个；换址不再回到它们 90 格内（日志 10-31：节点在两个都放不下的点之间每 14 秒来回搬）。 */
    public final java.util.ArrayDeque<double[]> failedSites=new java.util.ArrayDeque<>();
    /** 节点类型（用户 10-19）：PAC 防空 / RADAR 雷达站 / STRIKE 打击节点（战役绑定的空袭战区）。旧档默认 PAC。 */
    public String type="PAC";
    /** 所在控制区下标 0..3；旧档按原编号推算，扩展编号缺分区时使用 0。 */
    public int zone=-1;
    public long nextRestock;
    public long pacEmptyAt=-1, pacRepairAt=-1;
    /** Shared PAC-2/PAC-3 launch deadline on the persisted campaign clock. */
    public long pacNextLaunch;
    /** 打击节点最近一次受击：凶手、其当时位置、时刻；供增援选目标。 */
    public UUID strikeHostile;public Vec3 strikePos=Vec3.ZERO;public long strikeSeen=-1;
    public static boolean validType(String t){return t.equals("PAC")||t.equals("RADAR")||t.equals("STRIKE")||t.equals("COASTAL")||t.equals("DEPOT");}
    /** 工兵补给点（用户 10-20）：节点号 12..15，每区至多一个；不开火、不出巡逻，只支援夺回据点。 */
    public boolean depot(){return type.equals("DEPOT");}
    /** 被核弹摧毁（CampaignNuke）：不成为据点、不就地修复或夺回；常规换址重建时清除。 */
    public boolean nuked;
    /** 核打击锁定到这个时刻（用户 10-26）：节点原地留守，重型武器不修，见 CampaignNuke.holds/heavy。存档可选键 heavyLock。 */
    public long heavyLockUntil;
    /** 据点失守后节点原址修复：到这个时刻前固定部件不受任何伤害（用户 10-23，CampaignCombat.damage）。 */
    public long invulnUntil;
    public boolean coastal(){return type.equals("COASTAL");}
    public boolean strike(){return type.equals("STRIKE");}
    /** Only blocks installed by the campaign. Never sweep a rectangular area on removal. */
    public final Map<BlockPos,UUID> blocks=new LinkedHashMap<>();
    public CompoundTag save(){CompoundTag t=new CompoundTag();t.putInt("id",id);t.putInt("faction",faction);t.putInt("reserve",reserve);CampaignUnit.vector(t,"p",pos);
        t.putLong("pacNextLaunch",pacNextLaunch);
        t.putInt("heldTown",occupied);t.putLong("relief",relief);t.putBoolean("temporary",temporary);
        t.putBoolean("placing",placing);t.putBoolean("placed",placed);t.putBoolean("disabled",disabled);t.putLong("patrol",nextPatrol);t.putLong("recovery",recoverAt);t.putLong("battle",battleStart);t.putLong("combat",lastCombat);
        t.putLong("nextReinforcement",nextReinforcement);t.putLong("cooldown",cooldownUntil);t.putInt("budget",reinforcementBudget);t.putInt("dispatched",dispatched);if(inTransit!=null)t.putUUID("transit",inTransit);t.putString("diagnostic",diagnostic);
        if(radarKiller!=null)t.putUUID("radarKiller",radarKiller);
        t.putBoolean("lossSent",lossSent);
        if(radarOffline)t.putBoolean("radarOffline",true);
        if(pacRepairAt>=0&&!legacyRepair)t.putBoolean("depthLoss",true);
        if(targets!=null)t.put("hardTargets",targets.save());
        t.putLong("pacEmptyAt",pacEmptyAt);t.putLong("pacRepairAt",pacRepairAt);t.putString("type",type);t.putBoolean("nuked",nuked);if(heavyLockUntil>0)t.putLong("heavyLock",heavyLockUntil);t.putLong("invuln",invulnUntil);t.putInt("zone",zone);t.putLong("restock",nextRestock);if(strikeHostile!=null)t.putUUID("strikeHostile",strikeHostile);CampaignUnit.vector(t,"sp",strikePos);t.putLong("strikeSeen",strikeSeen);
        ListTag bs=new ListTag();blocks.forEach((p,u)->{CompoundTag b=new CompoundTag();b.putLong("p",p.asLong());b.putUUID("u",u);bs.add(b);});t.put("blocks",bs);return t;}
    public static CampaignNode load(CompoundTag t){CampaignNode n=new CampaignNode();n.id=t.getInt("id");n.faction=t.getInt("faction");n.reserve=t.getInt("reserve");n.pos=CampaignUnit.vector(t,"p");
        n.pacNextLaunch=Math.max(0L,t.getLong("pacNextLaunch"));
        n.occupied=t.contains("heldTown")?t.getInt("heldTown"):-1;
        n.relief=t.contains("relief")?t.getLong("relief"):-1;n.temporary=t.getBoolean("temporary");
        n.placing=t.getBoolean("placing");n.placed=t.getBoolean("placed");n.disabled=t.getBoolean("disabled");n.nextPatrol=t.getLong("patrol");n.recoverAt=t.getLong("recovery");n.battleStart=t.getLong("battle");n.lastCombat=t.getLong("combat");n.nextReinforcement=t.getLong("nextReinforcement");n.cooldownUntil=t.getLong("cooldown");n.reinforcementBudget=t.getInt("budget");n.dispatched=t.getInt("dispatched");if(t.hasUUID("transit"))n.inTransit=t.getUUID("transit");n.diagnostic=t.getString("diagnostic");
        n.pacEmptyAt=t.contains("pacEmptyAt")?t.getLong("pacEmptyAt"):-1;n.pacRepairAt=t.contains("pacRepairAt")?t.getLong("pacRepairAt"):-1;
        if(t.hasUUID("radarKiller"))n.radarKiller=t.getUUID("radarKiller");
        // Respect a pre-upgrade three-hour repair, even if its heavy-unit records were pruned.
        n.legacyRepair=n.pacRepairAt>=0&&!t.getBoolean("depthLoss")&&!t.contains("hardTargets");
        n.radarOffline=t.getBoolean("radarOffline");
        if(t.contains("hardTargets"))n.targets=NodeObjectives.read(t.getCompound("hardTargets"));
        n.lossSent=t.contains("lossSent")?t.getBoolean("lossSent"):n.disabled||n.pacRepairAt>=0;
        n.type=t.contains("type")?t.getString("type"):"PAC";n.nuked=t.getBoolean("nuked");n.heavyLockUntil=t.getLong("heavyLock");n.invulnUntil=t.getLong("invuln");n.zone=t.contains("zone")&&t.getInt("zone")!=-1?t.getInt("zone"):(n.id<12?n.id/3:0);n.nextRestock=t.getLong("restock");if(t.hasUUID("strikeHostile"))n.strikeHostile=t.getUUID("strikeHostile");if(t.contains("spx"))n.strikePos=CampaignUnit.vector(t,"sp");n.strikeSeen=t.contains("strikeSeen")?t.getLong("strikeSeen"):-1;
        for(Tag a:t.getList("blocks",Tag.TAG_COMPOUND)){CompoundTag b=(CompoundTag)a;n.blocks.put(BlockPos.of(b.getLong("p")),b.getUUID("u"));}if(n.id<0||n.faction<0||n.faction>=4||n.reserve<0||n.dispatched<0||n.dispatched>CampaignConfig.MAX_REINFORCEMENTS||n.reinforcementBudget < -1||n.reinforcementBudget>CampaignConfig.MAX_REINFORCEMENTS||!Double.isFinite(n.pos.lengthSqr())||!validType(n.type)||n.zone<0||n.zone>=4||!Double.isFinite(n.strikePos.lengthSqr()))throw new IllegalArgumentException("Invalid campaign node");return n;}
}
