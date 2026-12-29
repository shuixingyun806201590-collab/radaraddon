package com.yourname.radaraddon.munition;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.MissileDynamics;
import com.yourname.radaraddon.MissileFlightProfile;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.MunitionFlightBudget;
import com.yourname.radaraddon.guidance.aam.AamKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 导弹动力/滑翔寿命。燃烧时间按 {@link MissileFlightProfiles} 分弹种，不再全弹统一。
 * 关车后无尾烟、无推力；关车瞬间机动最好，随后衰减。
 * 有目标则按包线滑翔（超视距）；无目标/怠速则尽快自爆，避免占世界 tick。
 * 超包线（三维或水平）立刻关车并自毁，不必等动力段烧完或开始下落。
 * <p>
 * 空中点过火后再入水：立刻熄火、停烟，水阻把速度和机动性很快拖死。
 * 水下发射：出水前不点火，跃出水面后再点火；鱼雷不走这套。
 */
public final class MissileBurnout {

    /** 旧存量/未知弹种的兼容默认值。 */
    public static final int BURN_TICKS = 35 * 20;
    public static final int AGILITY_DECAY_TICKS = 12 * 20;
    public static final int ZOMBIE_COAST_TICKS = 8 * 20;
    public static final double ZOMBIE_SPEED = 0.22;
    public static final double CRAWL_SPEED = 0.08;
    /** 入水后每 tick 速度倍率；约 1s 内从巡航掉到几乎停住。 */
    public static final double WATER_DRAG = 0.78;
    public static final double WATER_TURN = 0.05;
    public static final int WATER_SOAK_EXPIRE = 30;
    /** 点过火后贴水面连续这么多 tick 也算入水（只 isUnderWater 会漏掉跳浪）。 */
    public static final int WATER_CONTACT_DROWN = 6;

    public static final String NBT_ENG = "radar_eng_on";
    public static final String NBT_COAST = "radar_coast";
    public static final String NBT_STAMP = "radar_eng_stamp";
    public static final String NBT_CAP = "radar_coast_spd";
    /** World height at burnout; the coast cap gives back the speed of the height lost since (coastSpeedCap). */
    public static final String NBT_COAST_Y = "radar_coast_y";
    /** Entity gravity, blocks/tick² (the larger of entity and flight-kernel gravity, so a real fall is never clipped). */
    static final double FALL_G = 0.05;
    public static final String NBT_SX = "radar_svx";
    public static final String NBT_SY = "radar_svy";
    public static final String NBT_SZ = "radar_svz";
    public static final String NBT_SNAP = "radar_sv_tick";
    public static final String NBT_ASCENT = "radar_wet_asc";
    public static final String NBT_AIR_LIT = "radar_air_lit";
    public static final String NBT_DROWN = "radar_drowned";
    public static final String NBT_SOAK = "radar_soak";
    public static final String NBT_WET = "radar_wet";
    /** 一旦越过包线就记下。位置被弹回边界内侧后仍算超距，避免关车被撤销。 */
    public static final String NBT_ENV_SPENT = "radar_env_spent";

    private MissileBurnout() {}

    public static boolean applies(Entity e) {
        if (e == null) return false;
        String n = typeName(e);
        if (n.contains("ordinance")) return false;
        if (n.contains("bomb") || n.contains("jdam") || n.contains("torpedo") || n.contains("shrapnel")) return false;
        if (n.contains("portableantimissilemissile") || n.contains("countermeasure") || n.contains("littlebomb")) return false;
        if (n.contains("rocket") && !n.contains("missile")) return false;
        return n.contains("missile") || n.contains("agm") || n.contains("cruise")
                || n.contains("armmissile") || n.contains("antitank") || n.contains("antiair")
                || n.contains("tvguided") || n.contains("tv_guided");
    }

    /** 含垂发；不含鱼雷/航弹。 */
    public static boolean waterApplies(Entity e) {
        if (e == null) return false;
        String n = typeName(e);
        if (n.contains("torpedo") || n.contains("bomb") || n.contains("jdam") || n.contains("shrapnel")) return false;
        if (n.contains("ordinance")) return false;
        if (n.contains("portableantimissilemissile") || n.contains("countermeasure") || n.contains("littlebomb")) return false;
        if (n.contains("rocket") && !n.contains("missile")) return false;
        return n.contains("missile") || n.contains("agm") || n.contains("cruise")
                || n.contains("armmissile") || n.contains("antitank") || n.contains("antiair")
                || n.contains("tvguided") || n.contains("tv_guided");
    }

    public static void tick(Entity e) {
        if (e == null) return;
        if (!applies(e) && !waterApplies(e)) return;
        CompoundTag tag = e.getPersistentData();
        long now = e.tickCount;
        if (tag.getLong(NBT_STAMP) == now) return;
        tag.putLong(NBT_STAMP, now);

        tickWater(e);

        if (!applies(e)) {
            if (drowned(e)) applyCoastLimit(e);
            return;
        }
        if (AamDropSafe.inFreefall(e) || AamDropSafe.isDud(e) || BombDropSafe.suppressGuidance(e)) {
            return;
        }
        if (overRange(e, 0)) {
            cutMotor(e);
            return;
        }
        if (inWetAscent(e) || drowned(e)) {
            tag.putInt(NBT_COAST, tag.getInt(NBT_COAST) + 1);
            applyCoastLimit(e);
            return;
        }
        if (AamKind.isVlsMunitionName(typeName(e))
                && e.getPersistentData().getDouble("fadongji1") < 10.0) {
            return;
        }
        if (engineOn(e)) {
            int on = tag.getInt(NBT_ENG) + 1;
            tag.putInt(NBT_ENG, on);
            if (on >= burnTicks(e)) {
                captureCoastSpeed(e);
            }
        } else {
            tag.putInt(NBT_COAST, tag.getInt(NBT_COAST) + 1);
            if (drowned(e) || (submerged(e) && !inWetAscent(e))) applyCoastLimit(e);
        }
    }

    public static boolean engineOn(Entity e) {
        if (e == null) return false;
        if (overRange(e, 0)) return false;
        if (!applies(e) && !waterApplies(e)) return true;
        if (drowned(e) || inWetAscent(e)) return false;
        if (submerged(e) && !airLit(e)) return false;
        if (submerged(e) && airLit(e)) return false;
        if (!applies(e)) return true;
        return engineTicks(e) < burnTicks(e);
    }

    /**
     * 超包线立刻关车并给重力。不要等动力段烧完、也不要等开始下落。
     */
    public static void cutMotor(Entity e) {
        if (e == null) return;
        if (applies(e)) {
            CompoundTag tag = e.getPersistentData();
            int burn = burnTicks(e);
            if (tag.getInt(NBT_ENG) < burn) {
                tag.putInt(NBT_ENG, burn);
                captureCoastSpeed(e);
            }
        }
        e.setNoGravity(false);
    }

    /** 三维或水平超过包线；maxFly≤0 时用 {@link #envelope}。越过一次后一直为真。 */
    public static boolean overRange(Entity e, double maxFly) {
        if (e == null) return true;
        CompoundTag tag = e.getPersistentData();
        if (tag.getBoolean(NBT_ENV_SPENT)) return true;
        double fly = maxFly > 0 ? maxFly : envelope(e);
        if (fly <= 0) return false;
        MunitionFlightBudget.rememberLaunch(e);
        if (!MunitionFlightBudget.overEnvelope(e, fly)) return false;
        tag.putBoolean(NBT_ENV_SPENT, true);
        return true;
    }

    public static boolean showExhaust(Entity e) {
        if (e == null) return false;
        tick(e);
        snapshotSteer(e);
        if (!applies(e) && !waterApplies(e)) return true;
        if (drowned(e) || inWetAscent(e) || submerged(e)) return false;
        if (AamDropSafe.inFreefall(e) || AamDropSafe.isDud(e) || BombDropSafe.suppressGuidance(e)) return false;
        return engineOn(e);
    }

    /**
     * Read-only exhaust visibility for publishers outside the missile's own tick (trail packets): no state
     * advance, no world reads — only the burnout NBT and the entity's cached water flags. The full
     * {@link #showExhaust} ticks the burnout state and can touch the world, which from a publisher loop
     * forced synchronous chunk loads for missiles in not-yet-loaded chunks (spark 2026-10-17).
     */
    public static boolean exhaustVisible(Entity e) {
        if (e == null) return false;
        if (!applies(e) && !waterApplies(e)) return true;
        if (drowned(e) || inWetAscent(e) || submerged(e)) return false;
        if (AamDropSafe.inFreefall(e) || AamDropSafe.isDud(e) || BombDropSafe.suppressGuidance(e)) return false;
        return engineOn(e);
    }

    public static double turnScale(Entity e) {
        tick(e);
        if (drowned(e) || (submerged(e) && !inWetAscent(e))) return WATER_TURN;
        if (!applies(e) || engineOn(e)) return 1.0;
        double u = Math.min(1.0, coastTicks(e) / (double) AGILITY_DECAY_TICKS);
        double ease = u * u * (3.0 - 2.0 * u);
        return 1.0 * (1.0 - ease) + 0.15 * ease;
    }

    public static double thrustScale(Entity e) {
        tick(e);
        if (drowned(e) || inWetAscent(e)) return 0.0;
        if (!applies(e) || engineOn(e)) return 1.0;
        return 0.0;
    }

    public static boolean keepMinSpeed(Entity e) {
        tick(e);
        return engineOn(e);
    }

    public static boolean wantsGravity(Entity e) {
        tick(e);
        if (drowned(e)) return true;
        if (submerged(e) && !inWetAscent(e)) return true;
        if (!applies(e) || engineOn(e)) return false;
        if (e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity lmur) return lmur.stalled();
        if (AamKind.fromEntity(e).isAam()) return true;
        if (!hasAim(e)) return true;
        return e.getDeltaMovement().length() < ZOMBIE_SPEED;
    }

    public static boolean drowned(Entity e) {
        return e != null && e.getPersistentData().getBoolean(NBT_DROWN);
    }

    /** 空中点火后再入水：火控应立刻 MISS，制导停舵。贴水面要连续几 tick，避免浪花误判。 */
    public static boolean spentInWater(Entity e) {
        if (e == null) return false;
        if (drowned(e)) return true;
        if (!airLit(e) || inWetAscent(e)) return false;
        if (e.isUnderWater()) return true;
        return e.getPersistentData().getInt(NBT_WET) >= WATER_CONTACT_DROWN;
    }

    public static boolean inWetAscent(Entity e) {
        return e != null && e.getPersistentData().getBoolean(NBT_ASCENT);
    }

    /** 水下发射出水前：垂发可继续给上浮，不要关水阻。 */
    public static boolean allowSubmergedAscentBoost(Entity e) {
        tick(e);
        return inWetAscent(e) && !drowned(e);
    }

    public static boolean airLit(Entity e) {
        return e != null && e.getPersistentData().getBoolean(NBT_AIR_LIT);
    }

    public static double coastDrag(Entity e) {
        if (e == null) return 0.97;
        if (drowned(e) || (submerged(e) && !inWetAscent(e))) return WATER_DRAG;
        MissileFlightProfile profile = MissileFlightProfiles.forEntity(e);
        if (e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity)
            return MissileDynamics.effectiveDrag(e, profile.coastDrag());
        double base = hasAim(e) ? profile.coastDrag() : Math.min(profile.coastDrag(), 0.985);
        return MissileDynamics.effectiveDrag(e, base);
    }

    public static void captureCoastSpeed(Entity e) {
        if (e == null) return;
        CompoundTag tag = e.getPersistentData();
        if (tag.contains(NBT_CAP)) return;
        double sp = e.getDeltaMovement().length();
        tag.putDouble(NBT_CAP, Math.max(0.4, sp));
        tag.putDouble(NBT_COAST_Y, worldY(e));
    }

    /**
     * Coast speed cap: the burnout speed bled by coast drag, plus what the height lost since burnout gives back
     * (v² + 2·g·drop). The bled cap alone also clipped the fall speed gravity adds, so a spent missile slowed to a
     * crawl and hung in the air instead of falling (user 10-22: "速度趋近于0 … 自由下落…接近于卡在空中不动").
     */
    public static double coastSpeedCap(Entity e) {
        CompoundTag tag = e.getPersistentData();
        double base = tag.contains(NBT_CAP) ? tag.getDouble(NBT_CAP) : Math.max(0.4, e.getDeltaMovement().length());
        int c = Math.max(0, coastTicks(e));
        double bled = base * Math.pow(coastDrag(e), c);
        double drop = tag.contains(NBT_COAST_Y) ? tag.getDouble(NBT_COAST_Y) - worldY(e) : 0.0;
        return drop > 0.0 && Double.isFinite(drop) ? Math.sqrt(bled * bled + 2.0 * FALL_G * drop) : bled;
    }

    private static double worldY(Entity e) {
        Vec3 p = com.yourname.radaraddon.flight.MunitionKinematics.worldPos(e);
        return p != null ? p.y : e.getY();
    }

    public static void applyCoastLimit(Entity e) {
        if (e == null) return;
        if (inWetAscent(e)) return;
        if (!drowned(e) && (!applies(e) || engineOn(e))) return;
        captureCoastSpeed(e);
        blendBreadSteer(e);
        Vec3 v = e.getDeltaMovement();
        double sp = v.length();
        if (sp < 1.0e-6) return;
        double cap = coastSpeedCap(e);
        double drag = coastDrag(e);
        double next = Math.min(sp * drag, cap);
        if (next < sp) {
            e.setDeltaMovement(v.scale(next / sp));
        }
        if (wantsGravity(e)) {
            e.setNoGravity(false);
        }
    }

    public static boolean shouldExpire(Entity e, double maxFly) {
        if (e == null) return true;
        tick(e);
        if (drowned(e)) {
            applyCoastLimit(e);
            int soak = e.getPersistentData().getInt(NBT_SOAK);
            double sp = e.getDeltaMovement().length();
            return sp < ZOMBIE_SPEED || soak >= WATER_SOAK_EXPIRE;
        }
        if (overRange(e, maxFly)) {
            cutMotor(e);
            return true;
        }
        if (!applies(e)) return false;
        applyCoastLimit(e);
        double sp = e.getDeltaMovement().length();
        if (hasAim(e)) {
            return !engineOn(e) && sp < CRAWL_SPEED && coastTicks(e) > 40;
        }
        if (!engineOn(e) && coastTicks(e) >= ZOMBIE_COAST_TICKS) return true;
        return !engineOn(e) && sp < ZOMBIE_SPEED;
    }

    public static double envelope(Entity e) {
        if (e == null) return 4000;
        if (e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity) return CombatRangeConfig.LMUR_FLY;
        var fleet = com.yourname.radaraddon.fleet.FleetRound.of(e);
        if (fleet != null) return fleet.range;
        AamKind kind = AamKind.fromEntity(e);
        if (kind.isAam()) {
            return switch (kind) {
                case ARH_FOX3_FAR -> CombatRangeConfig.FAR_AAM_FLY;
                case SARH_FOX1 -> CombatRangeConfig.MEDIUM_AAM_FLY;
                case ARH_FOX3_MED -> CombatRangeConfig.MEDIUM_RADAR_A_FLY;
                case ARH_FOX3_MED_2 -> CombatRangeConfig.MEDIUM_RADAR_D_FLY;
                case AA_IR_RADAR -> CombatRangeConfig.AA_DUAL_FLY;
                case VLS_SAM -> CombatRangeConfig.VLS_SAM_FLY;
                default -> CombatRangeConfig.closeAamFly(
                        com.yourname.radaraddon.guidance.ir.IrSeekerSpec.aircraftKind(e.getClass().getName()));
            };
        }
        String n = typeName(e);
        if (AamKind.isVlsMunitionName(n)) return VlsFlight.maxFly(e);
        if (n.contains("arm")) return CombatRangeConfig.ARM_FLY_WITH_LOCK;
        if (n.contains("agm") || n.contains("tvguided") || n.contains("tv_guided")) return CombatRangeConfig.AGM_FLY;
        if (n.contains("cruise") || n.contains("nuclear")) return CombatRangeConfig.CRUISE_FLY;
        if (n.contains("antitank")) return 1200;
        if (n.contains("farrocket")) return 5208;
        if (n.contains("rocket") && !n.contains("missile")) return 1400;
        return 4000;
    }

    public static boolean hasAim(Entity e) {
        if (e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity)
            return com.yourname.radaraddon.eo.OpticalWeaponService.hasLmurAim(e);
        if (e == null) return false;
        CompoundTag t = e.getPersistentData();
        if (t.getLong("target_ship") != 0L || t.getLong("ai_target_ship") != 0L) return true;
        if (t.getBoolean("radaraddon_guided")) return true;
        // IR-1: IrSeekerFlight.cue() drops target_ship by design; a locked IR seeker still has a target (no 8 s aimless coast).
        if (com.yourname.radaraddon.guidance.ir.IrSeekerStore.locked(t)) return true;
        if (t.getBoolean("坐标模式") || t.getBoolean("radaraddon_gps_only")) return true;
        if (t.contains("target_x") && t.contains("target_z")) {
            double tx = t.getDouble("target_x");
            double tz = t.getDouble("target_z");
            if (tx * tx + tz * tz > 1.0) return true;
        }
        return t.getBoolean("锁定模式") || t.getBoolean("频道模式");
    }

    private static void tickWater(Entity e) {
        if (!waterApplies(e)) return;
        CompoundTag tag = e.getPersistentData();
        boolean under = e.isUnderWater();
        // cached flags only: isInWaterOrBubble() reads the block (bubble column) and can block on chunk loads
        boolean touching = e.isInWater() || under;
        boolean alreadyLit = tag.getBoolean(NBT_AIR_LIT);

        if (!tag.contains(NBT_ASCENT) && !alreadyLit) {
            tag.putBoolean(NBT_ASCENT, under);
        }
        if (tag.getBoolean(NBT_ASCENT) && !touching) {
            tag.putBoolean(NBT_ASCENT, false);
        }

        if (tag.getBoolean(NBT_DROWN)) {
            tag.putInt(NBT_SOAK, tag.getInt(NBT_SOAK) + 1);
            e.setNoGravity(false);
            return;
        }

        boolean canLight = !AamDropSafe.inFreefall(e) && !AamDropSafe.isDud(e)
                && !BombDropSafe.suppressGuidance(e);
        if (!under && canLight) {
            tag.putBoolean(NBT_AIR_LIT, true);
        }

        if (tag.getBoolean(NBT_AIR_LIT) && touching) {
            int wet = tag.getInt(NBT_WET) + 1;
            tag.putInt(NBT_WET, wet);
            if (under || wet >= WATER_CONTACT_DROWN) {
                drown(e);
            }
        } else {
            tag.putInt(NBT_WET, 0);
        }
    }

    private static void drown(Entity e) {
        CompoundTag tag = e.getPersistentData();
        if (tag.getBoolean(NBT_DROWN)) return;
        tag.putBoolean(NBT_DROWN, true);
        tag.putBoolean(NBT_ASCENT, false);
        if (applies(e)) {
            tag.putInt(NBT_ENG, burnTicks(e));
        }
        captureCoastSpeed(e);
        e.setNoGravity(false);
        applyCoastLimit(e);
    }

    private static boolean submerged(Entity e) {
        return e != null && e.isUnderWater();
    }

    private static void snapshotSteer(Entity e) {
        if (e == null || !applies(e) || engineOn(e)) return;
        Vec3 v = e.getDeltaMovement();
        CompoundTag tag = e.getPersistentData();
        tag.putDouble(NBT_SX, v.x);
        tag.putDouble(NBT_SY, v.y);
        tag.putDouble(NBT_SZ, v.z);
        tag.putLong(NBT_SNAP, e.tickCount);
    }

    /** 面包 trail 关车后仍会按动力段公式灌速度；把本 tick 转向按机动衰减折回去。 */
    private static void blendBreadSteer(Entity e) {
        CompoundTag tag = e.getPersistentData();
        if (tag.getLong(NBT_SNAP) != e.tickCount) return;
        tag.putLong(NBT_SNAP, -1L);
        Vec3 before = new Vec3(tag.getDouble(NBT_SX), tag.getDouble(NBT_SY), tag.getDouble(NBT_SZ));
        Vec3 after = e.getDeltaMovement();
        double bsp = before.length();
        double asp = after.length();
        if (bsp < 1.0e-6 || asp < 1.0e-6) return;
        Vec3 bd = before.scale(1.0 / bsp);
        Vec3 ad = after.scale(1.0 / asp);
        double keep = Math.min(1.0, turnScale(e));
        Vec3 nd = new Vec3(
                bd.x + (ad.x - bd.x) * keep,
                bd.y + (ad.y - bd.y) * keep,
                bd.z + (ad.z - bd.z) * keep);
        double nl = nd.length();
        if (nl < 1.0e-6) return;
        e.setDeltaMovement(nd.scale(asp / nl));
    }

    private static int coastTicks(Entity e) {
        return e.getPersistentData().getInt(NBT_COAST);
    }

    public static int engineTicks(Entity e) {
        return e == null ? 0 : Math.max(0, e.getPersistentData().getInt(NBT_ENG));
    }

    public static int burnTicks(Entity e) {
        if (e == null) return BURN_TICKS;
        return Math.max(1, MissileFlightProfiles.forEntity(e).burnTicks());
    }

    private static String typeName(Entity e) {
        return (e.getType().toShortString() + " " + e.getClass().getSimpleName()).toLowerCase();
    }
}
