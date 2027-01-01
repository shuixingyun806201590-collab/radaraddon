package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.munitions.ShellExplosion;

import javax.annotation.Nullable;

/** Compatibility facade: one world-space block event, separate AI health and ship impulse. */
public final class TaovHeBlast {
	/** TAOV Hellfire JSON 下限约 10；AGM 略强于机载反坦克弹。 */
	public static final float LMUR_POWER = 16.0F;
	public static final float LMUR_IMPULSE = 1.5e5F;
	public static final float AGM1_POWER = 12.0F;
	public static final float AGM2_POWER = 14.0F;
	/** 垂发战斗部大于 AGM。 */
	public static final float VLS_POWER = 22.0F;
	/** 巨炮 HE：大于垂发，低于钻地弹。 */
	public static final float NAVAL_HE_POWER = 30.0F;
	/** 垂发防空弹头：弱于高爆垂发，略低于集束航弹。 */
	public static final float VLS_SAM_POWER = 8.0F;
	/** 钻地弹：大于垂发。 */
	public static final float PENETRATOR_POWER = 32.0F;
	/** 鱼雷水下接触炸，略强于 AGM-2。 */
	public static final float TORPEDO_POWER = 18.0F;
	/**
	 * 航弹 HE 阶梯（钻地弹 {@link #PENETRATOR_POWER}=32 不动）：
	 * JDAM-2 &gt; JDAM-1 &gt; 重航弹 &gt; 高阻 &gt; 集束 &gt; 中航弹 &gt; 小航弹。
	 */
	public static final float JDAM2_POWER = 26.0F;
	public static final float JDAM1_POWER = 22.0F;
	/** 兼容旧名：JDAM-1 / 混装挂架 */
	public static final float JDAM_POWER = JDAM1_POWER;
	public static final float HEAVY_BOMB_POWER = 18.0F;
	public static final float HIGHRES_POWER = 14.0F;
	public static final float CLUSTER_POWER = 10.0F;
	public static final float MEDIUM_BOMB_POWER = 7.0F;
	public static final float LITTLE_BOMB_POWER = 4.0F;
	public static final float MAX_SHELL_POWER = 40.0F;
	/** AI 导弹 GUI 写入实体的 HE 覆盖；玩家挂架弹药没有这个键。 */
	public static final String NBT_AI_HE = "radar_ai_he_power";
	public static final float AGM1_IMPULSE = 9.0e4F;
	public static final float AGM2_IMPULSE = 1.2e5F;
	public static final float VLS_IMPULSE = 2.2e5F;
	public static final float PENETRATOR_IMPULSE = 3.6e5F;

	private TaovHeBlast() {}

	/** 按实体类走航弹阶梯；钻地弹不走这里。 */
	public static float bombHe(@Nullable Entity e) {
		if (e == null) return MEDIUM_BOMB_POWER;
		// ART-INT-1: 110KG is the general bomb (18); heavier marks cube-root scaled from it.
		if (e instanceof com.yourname.radaraddon.munitions.kg.KgBombtansheEntity kg) return kg.kind().power();
		String n = e.getClass().getName().toLowerCase();
		if (n.contains("jdam2")) return JDAM2_POWER;
		if (n.contains("jdam")) return JDAM1_POWER;
		if (n.contains("highresistance")) return HIGHRES_POWER;
		if (n.contains("cluster")) return CLUSTER_POWER;
		if (n.contains("mediumbomb")) return MEDIUM_BOMB_POWER;
		if (n.contains("littlebomb")) return LITTLE_BOMB_POWER;
		if (n.contains("bombtanshe")) return HEAVY_BOMB_POWER;
		return MEDIUM_BOMB_POWER;
	}

	public static boolean isJdam(@Nullable Entity e) {
		if (e == null) return false;
		String n = e.getClass().getName().toLowerCase();
		return n.contains("jdam");
	}

	public static boolean isCluster(@Nullable Entity e) {
		return e != null && e.getClass().getName().toLowerCase().contains("cluster");
	}

	public static int craterH(float he) {
		return Mth.clamp(Math.round(he * 0.55F), 3, 16);
	}

	public static int craterV(float he) {
		return Mth.clamp(Math.round(craterH(he) * 0.78F), 3, 13);
	}

	public static float bombHurt(float he) {
		return 10.0F + he * 1.6F;
	}

	public static double bombHurtRadius(float he) {
		return 6.0 + he * 0.42;
	}

	public static void craterForHe(net.minecraft.world.level.LevelAccessor world, double x, double y, double z, float he) {
		// Primary HE service already owns all block damage; legacy supplemental crater retired.
	}

	public static float aiHePower(@Nullable Entity source, float fallback) {
		if (source == null) return fallback;
		CompoundTag nbt = source.getPersistentData();
		if (!nbt.contains(NBT_AI_HE)) return fallback;
		return Mth.clamp(nbt.getFloat(NBT_AI_HE), 4.0F, MAX_SHELL_POWER);
	}

	/** 核弹 GUI 伤害相对垂发默认 22 的倍率，0.25–2。 */
	public static float aiNukeScale(@Nullable Entity source) {
		if (source == null) return 1.0F;
		CompoundTag nbt = source.getPersistentData();
		if (!nbt.contains(NBT_AI_HE)) return 1.0F;
		return Mth.clamp(nbt.getFloat(NBT_AI_HE) / VLS_POWER, 0.25F, 2.0F);
	}

	public static void detonate(ServerLevel level, Entity source, Vec3 pos, float power) {
		explodeAt(level, source, pos, power);
	}

    /** One world-space event; ship blocks are part of the same solver. */
    public static void strike(net.minecraft.world.level.LevelAccessor world, @Nullable Entity source,
            double x,double y,double z,float power,boolean worldBlastIfNoShip) {
        if(!(world instanceof ServerLevel level)||WeaponFxGate.skipForeign(source))return;
        if (com.yourname.radaraddon.destruction.WeaponDestruction.highExplosive(level,source,x,y,z,power))
            AiCombatMass.onBurst(level,x,y,z,power,source);
    }

    /** AI health and impulse only. Never relocate the blast or create additional block explosions. */
    public static void splashNearbyShips(ServerLevel level,@Nullable Entity source,Vec3 pos,float power,@Nullable Vec3 impulseDir) {
        splashNearbyShips(level,source,pos,power,impulseDir,true);
    }
    public static void splashNearbyShips(ServerLevel level,@Nullable Entity source,Vec3 pos,float power,@Nullable Vec3 impulseDir,boolean debitAi) {
        splashNearbyShips(level, source, pos, power, impulseDir, debitAi, 0);
    }

    /** Merge a primary impact with the same hull's splash before crossing into the physics thread. */
    public static void splashNearbyShips(ServerLevel level, @Nullable Entity source, Vec3 pos, float power,
                                         @Nullable Vec3 impulseDir, boolean debitAi, long primary) {
        if(level==null||pos==null||WeaponFxGate.skipForeign(source)||!(power>0))return;
        pos=com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(level,pos);
        if(pos==null)return;
        double radius=Math.max(12,Math.min(power*2,72));
        long launch=source==null?0:BreadMissileVsSafety.launchShipId(source);
        long primaryAi=source==null?AiCombatMass.primaryAiShip(level,pos):0;
        for(Object ship:com.yourname.radaraddon.destruction.WeaponDestructionService.shipCandidates(level,new AABB(pos,pos).inflate(radius))){
            long id=VsPhysics.shipId(ship);AABB box=VsPhysics.worldBounds(ship);
            if(id<=0||id==launch||box==null)continue;
            Vec3 hull=closestOnAabb(box,pos);double distance=hull.distanceTo(pos);if(distance>radius)continue;
            float p=(float)(power*Mth.clamp(1-distance/radius,.35,1));
            if(debitAi&&id!=primaryAi)AiCombatMass.onBurst(level,pos.x,pos.y,pos.z,p,source,id);
            Vec3 force=hull.subtract(pos).normalize().scale(forceFor(source,p,power));
            if(id==primary && impulseDir!=null)
                force=force.add(impulseDir.normalize().scale(forceFor(source,power,power)));
            if(force.lengthSqr()>0) VsPhysics.applyBlastForce(VsPhysics.loadedShipById(level,id),force);
        }
    }

	public static long nearestShipId(ServerLevel level, Vec3 pos, double radius) {
		if (level == null || pos == null || !VS2ReflectionHelper.isVS2Present()) return 0L;
		double best = radius;
		long bestId = 0L;
		for (Object ship : VsPhysics.allShips(level)) {
			long id = VsPhysics.shipId(ship);
			if (id <= 0L) continue;
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			if (box == null) continue;
			double dist = closestOnAabb(box, pos).distanceTo(pos);
			if (dist < best) {
				best = dist;
				bestId = id;
			}
		}
		return bestId;
	}

	public static void punchShip(ServerLevel level, long shipId, Vec3 dir, float impulse) {
		if (level == null || shipId == 0L || dir == null || dir.lengthSqr() < 1.0e-8) return;
		VsPhysics.applyBlastForce(VsPhysics.loadedShipById(level,shipId), dir.normalize().scale(impulse));
	}

    private static double forceFor(@Nullable Entity source, float p, float power) {
        if (source instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity)
            return LMUR_IMPULSE * (p / power);
        return p>=28?PENETRATOR_IMPULSE:p>=15?VLS_IMPULSE:p>=13?AGM2_IMPULSE:AGM1_IMPULSE;
    }

    private static void explodeAt(ServerLevel level,Entity source,Vec3 pos,float power) {
        if(pos!=null)com.yourname.radaraddon.destruction.WeaponDestruction.highExplosive(level,source,pos.x,pos.y,pos.z,power);
    }
    private static Vec3 closestOnAabb(AABB box,Vec3 pos) {
        return new Vec3(Mth.clamp(pos.x,box.minX,box.maxX),Mth.clamp(pos.y,box.minY,box.maxY),Mth.clamp(pos.z,box.minZ,box.maxZ));
    }
}
