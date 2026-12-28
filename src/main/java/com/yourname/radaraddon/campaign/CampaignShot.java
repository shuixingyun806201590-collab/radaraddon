package com.yourname.radaraddon.campaign;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;
/** Logical projectile. The detached entity is an adapter, never a second ticking authority. */
public final class CampaignShot {
    public static final String NBT_TARGET_PLAYER="CampaignTargetPlayer";
    public UUID id,owner,intercept,targetPlayer;
    public long target,source,age;
    public int waitTicks;
    /** Snapshot-safe node ownership and continuous loss of guidance for the PAC's shared firing slot. */
    public int pacNode=-1,pacUnguidedTicks;
    public boolean pacReleased;
    /** Tor uses its own per-vehicle slot. Persist both identity and the 10s continuous loss timer. */
    public int torUnguidedTicks;
    public boolean torShot,torReleased;
    public long trackAt=-1000,decoyUntil;public Vec3 track=Vec3.ZERO,trackVelocity=Vec3.ZERO;public boolean impactPending;
    public Vec3 pos,vel,body;
    public boolean ended;
    /** 岸舰导弹前方地表最高点与采样时刻（不存档，重载后重新采样）。 */
    public double cruiseFloor=Double.NaN;public long cruiseAt=-1000;
    /** 连续无瞄准点的 tick 数（不存档）。 */
    public int blind;
    public boolean samActive;
    long nextSamCheck;
    CampaignSamRadar.Channel seeker;
    /** 前方区块未加载时的额外巡航高度（不存档）。 */
    public double cruiseLift;
    /** 反舰弹积分俯仰配平（弧度，不存档）：内核有动力时加重力、升力只跟角误差走，纯指向会稳定吊在瞄准高度下方约 20 格（贴海就入水）。 */
    public double pitchTrim;
    /** 反舰弹判定过头的时刻（age，-1 = 没有；不存档）：过头后 ASM_MISS_FUSE tick 空中自毁。 */
    public long missed=-1;
    /** 拦截目标连续找不到的 tick 数（不存档）。 */
    public int lostIncoming;
    public CompoundTag entityData;
    public Entity shell;
    public CampaignShot(Entity e){id=e.getUUID();shell=e;pos=com.yourname.radaraddon.flight.MunitionKinematics.worldPos(e);vel=com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(e);body=vel.normalize();entityData=new CompoundTag();e.save(entityData);target=e.getPersistentData().getLong("target_ship");source=e.getPersistentData().getLong("CampaignSource");owner=CampaignCombat.owner(e);if(e.getPersistentData().hasUUID("CampaignIntercept"))intercept=e.getPersistentData().getUUID("CampaignIntercept");if(e.getPersistentData().hasUUID(NBT_TARGET_PLAYER))targetPlayer=e.getPersistentData().getUUID(NBT_TARGET_PLAYER);age=Math.max(e.tickCount,e.getPersistentData().getInt("radar_eng_on"));}
    public CompoundTag save(){CompoundTag t=new CompoundTag();t.putUUID("id",id);if(owner!=null)t.putUUID("owner",owner);if(intercept!=null)t.putUUID("intercept",intercept);if(targetPlayer!=null)t.putUUID("targetPlayer",targetPlayer);t.putLong("target",target);t.putLong("source",source);t.putLong("age",age);t.putInt("pacNode",pacNode);t.putInt("pacUnguidedTicks",pacUnguidedTicks);t.putBoolean("pacReleased",pacReleased);t.putBoolean("torShot",torShot);t.putInt("torUnguidedTicks",torUnguidedTicks);t.putBoolean("torReleased",torReleased);t.putBoolean("samActive",samActive);t.putLong("trackAt",trackAt);t.putLong("decoyUntil",decoyUntil);CampaignUnit.vector(t,"track",track);CampaignUnit.vector(t,"trackVelocity",trackVelocity);t.putBoolean("impactPending",impactPending);t.putInt("wait",waitTicks);CampaignUnit.vector(t,"p",pos);CampaignUnit.vector(t,"v",vel);CampaignUnit.vector(t,"b",body);var snapshot=entityData.copy();
        // The adapter is not a ticking level entity. Keep its measured fix, memory age and loft stage across saves.
        if(shell!=null && com.yourname.radaraddon.AntiRadiationHelper.isArm(shell))
            snapshot.put("ForgeData",shell.getPersistentData().copy());
        t.put("entity",snapshot);return t;}
    public static CampaignShot load(ServerLevel l,CompoundTag t){Entity e=EntityType.loadEntityRecursive(t.getCompound("entity"),l,x->x);if(e==null)throw new IllegalArgumentException("unknown shot type");CampaignShot s=new CampaignShot(e);s.id=t.getUUID("id");e.setUUID(s.id);s.owner=t.hasUUID("owner")?t.getUUID("owner"):null;s.intercept=t.hasUUID("intercept")?t.getUUID("intercept"):null;s.targetPlayer=t.hasUUID("targetPlayer")?t.getUUID("targetPlayer"):null;s.target=t.getLong("target");s.source=t.getLong("source");s.age=t.getLong("age");s.pacNode=t.contains("pacNode")?t.getInt("pacNode"):-1;s.pacUnguidedTicks=Math.max(0,t.getInt("pacUnguidedTicks"));s.pacReleased=t.getBoolean("pacReleased");s.torShot=t.getBoolean("torShot");s.torUnguidedTicks=Math.max(0,t.getInt("torUnguidedTicks"));s.torReleased=t.getBoolean("torReleased");s.samActive=t.getBoolean("samActive");s.trackAt=t.contains("trackAt")?t.getLong("trackAt"):-1000;s.decoyUntil=t.getLong("decoyUntil");s.track=CampaignUnit.vector(t,"track");s.trackVelocity=CampaignUnit.vector(t,"trackVelocity");s.impactPending=t.getBoolean("impactPending");s.waitTicks=t.getInt("wait");s.pos=CampaignUnit.vector(t,"p");s.vel=CampaignUnit.vector(t,"v");s.body=CampaignUnit.vector(t,"b");return s;}
}
