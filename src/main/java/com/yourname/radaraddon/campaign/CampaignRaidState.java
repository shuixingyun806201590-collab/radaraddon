package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** 基地空袭的存档状态（墙钟毫秒 + 战役时钟）。 */
public final class CampaignRaidState {
    public boolean enabled;
    public long lastRaidMs,nextProposalMs;
    /** 当前提案/计划；target==null 表示没有。 */
    public UUID target;public String targetName="";public Vec3 base=Vec3.ZERO;
    public long proposedMs,attackMs,offlineSinceMs;public boolean approved,waitingLogin;public int notified;
    /** 正在进行的空袭：起飞时的战役时钟，-1 表示没有；编队 group。 */
    public long launchedClock=-1;public int group;
    public void clearPlan(){target=null;targetName="";base=Vec3.ZERO;proposedMs=attackMs=offlineSinceMs=0;approved=waitingLogin=false;notified=0;}
    public CompoundTag save(){CompoundTag t=new CompoundTag();t.putBoolean("enabled",enabled);t.putLong("last",lastRaidMs);t.putLong("nextProposal",nextProposalMs);
        if(target!=null){t.putUUID("target",target);t.putString("name",targetName);CampaignUnit.vector(t,"base",base);t.putLong("proposed",proposedMs);t.putLong("attack",attackMs);t.putLong("offline",offlineSinceMs);t.putBoolean("approved",approved);t.putBoolean("waiting",waitingLogin);t.putInt("notified",notified);}
        t.putLong("launched",launchedClock);t.putInt("group",group);return t;}
    public static CampaignRaidState load(CompoundTag t){CampaignRaidState s=new CampaignRaidState();s.enabled=t.getBoolean("enabled");s.lastRaidMs=t.getLong("last");s.nextProposalMs=t.getLong("nextProposal");
        if(t.hasUUID("target")){s.target=t.getUUID("target");s.targetName=t.getString("name");s.base=CampaignUnit.vector(t,"base");s.proposedMs=t.getLong("proposed");s.attackMs=t.getLong("attack");s.offlineSinceMs=t.getLong("offline");s.approved=t.getBoolean("approved");s.waitingLogin=t.getBoolean("waiting");s.notified=t.getInt("notified");if(!Double.isFinite(s.base.lengthSqr()))s.clearPlan();}
        s.launchedClock=t.contains("launched")?t.getLong("launched"):-1;s.group=t.getInt("group");return s;}
}
