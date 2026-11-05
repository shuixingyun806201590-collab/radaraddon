package com.yourname.radaraddon.aps;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.procedures.PortableantimissilemissiletansheexplodeProcedure;
import com.yourname.radaraddon.guidance.aam.CountermeasureCloud;
import com.yourname.radaraddon.guidance.aam.CountermeasureDecoy;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;
import com.yourname.radaraddon.guidance.aam.DecoySim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.UUID;

/**
 * 反导拦截弹制导：限速 + 极限机动角（非万能）。
 * <ul>
 *   <li>巡航/高空俯冲：机动窗口大，命中率高</li>
 *   <li>低飞 AGM 末端（约 &lt;100m）：转向跟不上，常脱靶；若擦进近炸半径仍可杀伤</li>
 * </ul>
 */
public final class ApsInterceptorGuidance {

    public static final String NBT_TARGET = "aps_lock_uuid";
    public static final String NBT_JAMMED = "aps_jammed";
    public static final String NBT_AGE = "fadongji1";
    public static final String NBT_LAST_X = "aps_last_x";
    public static final String NBT_LAST_Y = "aps_last_y";
    public static final String NBT_LAST_Z = "aps_last_z";
    public static final String NBT_MIN_DIST = "aps_min_dist";
    public static final String NBT_OVERSHOOT = "aps_overshoot";
    public static final String NBT_CHASE = "aps_chase";
    public static final String NBT_TVX = "aps_tvx";
    public static final String NBT_TVY = "aps_tvy";
    public static final String NBT_TVZ = "aps_tvz";
    /**
     * ART-INT-1 (user 11-05, Sea Sparrow = "便携反导弹放大"): per-interceptor multiplier on the non-ballistic seek range and
     * guided life. Absent = 1, so every existing interceptor (VLS, AI ESM, far rocket) keeps its numbers.
     */
    public static final String NBT_RANGE_SCALE = "aps_range_scale";

    private static final TagKey<EntityType<?>> MISSILE_TAG =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("radaraddon", "missile"));
    private static final TagKey<EntityType<?>> NO_APS_TAG =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("radaraddon", "no_effect_by_aps"));

    /** 助推结束 / 最大存活（tick）= 12 秒未命中则自爆 */
    public static final int BOOST_END = 12;
    public static final int GUIDE_END = 20 * 12;
    /** 近炸半径（块）— 擦进仍算拦截成功。弹道弹略小，避免把旁边诱饵云一起炸死真弹。 */
    public static final double FUSE_M = 7.5;
    public static final double BALLISTIC_FUSE_M = 5.0;
    public static final double DECOY_FUSE_M = 4.5;
    public static final double MAX_SEEK_M = 400.0;
    public static final double BALLISTIC_SEEK_M = 16000.0;
    public static final float JAM_CHANCE = 0.08f;

    /** 巡航/硬顶（块/tick）— 提速；转向角（度/tick）不变 */
    public static final double CRUISE_SPEED = 3.15;
    public static final double MAX_SPEED = 3.75;
    public static final double BALLISTIC_CRUISE = 18.0;
    public static final double BALLISTIC_MAX = 24.0;

    /** 基础最大转向（度/tick） */
    private static final double TURN_BASE_DEG = 4.2;
    private static final double TURN_HIGH_DEG = 6.5;
    private static final double TURN_SEA_SKIM_DEG = 2.8;
    private static final double TURN_TERMINAL_LOW_DEG = 2.2;

    private ApsInterceptorGuidance() {}

    public static double rangeScale(Entity interceptor) {
        if (interceptor == null) return 1.0;
        double k = interceptor.getPersistentData().getDouble(NBT_RANGE_SCALE);
        return k > 1.0 && k <= 4.0 ? k : 1.0;
    }

    public static void tagLock(Entity interceptor, Entity threat) {
        if (interceptor == null || threat == null) return;
        interceptor.getPersistentData().putUUID(NBT_TARGET, threat.getUUID());
    }

    public static boolean isInterceptor(Entity e) {
        if (e == null || !e.isAlive()) {
            return false;
        }
        String cn = e.getClass().getSimpleName().toLowerCase();
        if (cn.contains("portableantimissile") || cn.contains("antimissile")) {
            return true;
        }
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        String path = key != null ? key.getPath().toLowerCase() : "";
        return path.contains("portableantimissile") || (path.contains("aps") && path.contains("missile"));
    }

    public static boolean isValidThreat(Entity e) {
        if (e == null || !e.isAlive()) return false;
        var type = e.getType();
        if (type.is(NO_APS_TAG)) return false;

        String cn = e.getClass().getSimpleName().toLowerCase();
        if (cn.contains("portableantimissile")) return false;

        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(type);
        String path = key != null ? key.getPath().toLowerCase() : "";
        if (path.contains("portableantimissile")) return false;

        if (type.is(MISSILE_TAG)) return true;
        var tags = ForgeRegistries.ENTITY_TYPES.tags();
        if (tags != null && tags.isKnownTagName(MISSILE_TAG) && tags.getTag(MISSILE_TAG).contains(type)) {
            return true;
        }
        if (path.contains("missile") || path.contains("agm_") || path.contains("cruise")
                || path.contains("jdam") || path.contains("torpedo")
                || path.contains("antitank") || path.contains("antiair")) {
            return true;
        }
        return cn.contains("missile") || cn.contains("agm");
    }

    /**
     * @return true 若拦截弹应被销毁（命中或自毁已处理）
     */
    public static boolean tick(Entity interceptor, Level level) {
        if (interceptor == null || level == null || level.isClientSide) return false;
        var data = interceptor.getPersistentData();
        double age = data.getDouble(NBT_AGE) + 1;
        data.putDouble(NBT_AGE, age);
        interceptor.setNoGravity(true);

        emitFlightFx(level, interceptor, age);

        Entity tagged = null;
        if (data.hasUUID(NBT_TARGET) && level instanceof ServerLevel sl0) {
            tagged = com.yourname.radaraddon.ActiveMissileIndex.resolve(sl0, data.getUUID(NBT_TARGET));
            if (!isValidThreat(tagged) || tagged.distanceTo(interceptor) > seekRangeOf(interceptor, tagged)) {
                tagged = null;
            }
        }
        DecoySim bait = resolveBait(interceptor, level, tagged);
        boolean chasingDecoy = bait != null && bait.alive();
        if (chasingDecoy) {
            data.remove(NBT_OVERSHOOT);
        }
        Entity threat = chasingDecoy ? tagged : resolveLocked(interceptor, level);
        boolean ballistic = isBallisticThreat(threat) || isBallisticThreat(tagged) || chasingDecoy;

        Vec3 v0 = interceptor.getDeltaMovement();
        double spd0 = v0.length();
        var tuning = com.yourname.radaraddon.flight.MissileTuning.get(interceptor);
        double cruise = (ballistic ? BALLISTIC_CRUISE : CRUISE_SPEED) * tuning.speed();
        double maxSpd = (ballistic ? BALLISTIC_MAX : MAX_SPEED) * tuning.speed();
        int boostEnd = ballistic ? 6 : BOOST_END;
        int guideEnd = ballistic ? 20 * 35 : (int) Math.round(GUIDE_END * rangeScale(interceptor));
        if (age >= 2 && age <= boostEnd) {
            double next = ballistic
                    ? Math.min(cruise, tuning.isDefault() ? spd0 * 1.55 + 2.4 : spd0 + (spd0 * .55 + 2.4) * tuning.acceleration())
                    : Math.min(cruise, tuning.isDefault() ? spd0 * 1.18 + 0.22 : spd0 + (spd0 * .18 + .22) * tuning.acceleration());
            interceptor.setDeltaMovement((spd0 < 1e-4 ? new Vec3(0, 1, 0) : v0.scale(1.0 / spd0)).scale(next));
        } else if (spd0 > maxSpd) {
            interceptor.setDeltaMovement(v0.scale(maxSpd / spd0));
        } else if (ballistic && spd0 < cruise && spd0 > 1e-4) {
            interceptor.setDeltaMovement(v0.scale(Math.min(cruise, tuning.isDefault() ? spd0 * 1.12 + 0.45
                    : spd0 + (spd0 * .12 + .45) * tuning.acceleration()) / spd0));
        }

        Vec3 tPosNow = chasingDecoy ? bait.pos() : (threat != null ? threat.position() : null);
        if (age < boostEnd) {
            if (tPosNow != null) {
                Vec3 want = tPosNow.subtract(interceptor.position());
                if (want.lengthSqr() > 1e-6) {
                    Vec3 steered = limitTurn(interceptor.getDeltaMovement(), want.normalize(),
                            ballistic ? 8.0 : 5.0, cruise, tuning);
                    interceptor.setDeltaMovement(steered);
                    face(interceptor, steered);
                }
            }
            return false;
        }

        if (age >= guideEnd) {
            ApsDiagLog.event(level instanceof ServerLevel sl ? sl : null, null, "GUIDE",
                    "SELF_DESTRUCT timeout age=" + (int) age + "s~" + String.format("%.1f", age / 20.0)
                            + " icpt=" + interceptor.getId());
            selfDestruct(level, interceptor);
            return true;
        }

        if (data.getBoolean(NBT_JAMMED) || data.getBoolean(NBT_OVERSHOOT)) return false;

        if (tPosNow == null) return false;
        if (chasingDecoy) {
            rememberChaseId(data, bait.id());
        } else {
            rememberChase(data, threat);
        }

        if (!chasingDecoy && !data.contains("aps_jam_rolled")) {
            data.putBoolean("aps_jam_rolled", true);
            if (!isBallisticThreat(threat) && level.random.nextFloat() < JAM_CHANCE) {
                data.putBoolean(NBT_JAMMED, true);
                ApsDiagLog.event(level instanceof ServerLevel sl ? sl : null, null, "GUIDE",
                        "JAMMED icpt=" + interceptor.getId());
                return false;
            }
        }

        Vec3 pos = interceptor.position();
        Vec3 tPos = tPosNow;
        double dist = pos.distanceTo(tPos);
        double fuse = chasingDecoy ? DECOY_FUSE_M : fuseOf(threat);

        if (!data.contains(NBT_MIN_DIST)) {
            data.putDouble(NBT_MIN_DIST, dist);
        } else {
            double minD = data.getDouble(NBT_MIN_DIST);
            if (dist < minD) {
                data.putDouble(NBT_MIN_DIST, dist);
            } else if (minD > fuse && dist > minD + 10.0
                    && (chasingDecoy || !isBallisticThreat(threat) || minD < 120.0)) {
                data.putBoolean(NBT_OVERSHOOT, true);
                ApsDiagLog.event(level instanceof ServerLevel sl ? sl : null, null, "GUIDE",
                        "MISS overshoot min=" + String.format("%.1f", minD)
                                + " now=" + String.format("%.1f", dist)
                                + " threat=" + (chasingDecoy ? "decoy" : shortThreat(threat)));
                return false;
            }
        }

        Vec3 prevT = data.contains(NBT_LAST_X)
                ? new Vec3(data.getDouble(NBT_LAST_X), data.getDouble(NBT_LAST_Y), data.getDouble(NBT_LAST_Z))
                : tPos;
        Vec3 tVel;
        if (chasingDecoy) {
            tVel = bait.vel();
        } else if (data.contains(NBT_LAST_X)) {
            tVel = tPos.subtract(prevT);
        } else {
            tVel = threat.getDeltaMovement();
        }
        Vec3 tAcc = Vec3.ZERO;
        if (data.contains(NBT_TVX)) {
            tAcc = tVel.subtract(new Vec3(data.getDouble(NBT_TVX), data.getDouble(NBT_TVY), data.getDouble(NBT_TVZ)));
        }
        data.putDouble(NBT_LAST_X, tPos.x);
        data.putDouble(NBT_LAST_Y, tPos.y);
        data.putDouble(NBT_LAST_Z, tPos.z);
        data.putDouble(NBT_TVX, tVel.x);
        data.putDouble(NBT_TVY, tVel.y);
        data.putDouble(NBT_TVZ, tVel.z);

        boolean sea = !chasingDecoy && isLowSeaSkimmer(threat, tPos.y - pos.y);
        Vec3 aim = interceptPoint(pos, interceptor.getDeltaMovement(), tPos, tVel, tAcc, ballistic, sea, dist);
        Vec3 los = aim.subtract(pos);
        double losLen = los.length();
        if (losLen < 1e-4) return false;
        Vec3 wantDir = los.scale(1.0 / losLen);

        double maxTurn = chasingDecoy ? 11.0 : maxTurnDeg(threat, dist, tPos.y - pos.y);
        Vec3 steered = limitTurn(interceptor.getDeltaMovement(), wantDir, maxTurn, cruise, tuning);
        interceptor.setDeltaMovement(steered);
        face(interceptor, steered);

        Vec3 prev = new Vec3(interceptor.xo, interceptor.yo, interceptor.zo);
        if (dist <= fuse || sweptSegments(prev, interceptor.position(), prevT, tPos, fuse)) {
            ApsDiagLog.event(level instanceof ServerLevel sl ? sl : null, null, "GUIDE",
                    "FUSE hit dist=" + String.format("%.1f", dist)
                            + " turn=" + String.format("%.1f", maxTurn)
                            + " threat=" + (chasingDecoy ? "decoy" : shortThreat(threat))
                            + " icpt=" + interceptor.getId());
            detonateKill(level, interceptor, chasingDecoy ? null : threat, bait);
            return true;
        }
        return false;
    }

    private static void face(Entity interceptor, Vec3 steered) {
        if (interceptor == null || steered == null || steered.lengthSqr() <= 1e-6) {
            return;
        }
        interceptor.setYRot((float) (Mth.atan2(steered.x, steered.z) * (180F / Math.PI)));
        interceptor.setXRot((float) (Mth.atan2(steered.y, Math.sqrt(steered.x * steered.x + steered.z * steered.z)) * (180F / Math.PI)));
    }

    /**
     * 闭合速度拦截点：不用 dist/拦截弹速。弹道末段速度很大时那种提前量会瞄到船背面。
     * 不闭合则纯追踪；预测点若翻到身后则退回当前视线。
     */
    private static Vec3 interceptPoint(Vec3 pos, Vec3 icptVel, Vec3 tPos, Vec3 tVel, Vec3 tAcc,
                                       boolean ballistic, boolean seaSkim, double dist) {
        Vec3 los = tPos.subtract(pos);
        double losLen = los.length();
        if (losLen < 1e-4) {
            return tPos;
        }
        Vec3 losN = los.scale(1.0 / losLen);
        Vec3 rel = (tVel == null ? Vec3.ZERO : tVel).subtract(icptVel == null ? Vec3.ZERO : icptVel);
        double closing = -rel.dot(losN);
        double tHit = closing > 0.15 ? dist / closing : 0.0;
        double tmax = ballistic ? (dist < 80.0 ? 6.0 : 12.0) : (dist < 40.0 ? 6.0 : 22.0);
        tHit = Mth.clamp(tHit, 0.0, tmax);
        if (seaSkim && dist < 100.0) {
            tHit *= 0.55;
        }
        Vec3 pred = tPos.add((tVel == null ? Vec3.ZERO : tVel).scale(tHit));
        if (ballistic && tAcc != null && tHit > 0.0) {
            Vec3 accTerm = tAcc.scale(0.5 * tHit * tHit);
            if (accTerm.lengthSqr() > 64.0) {
                accTerm = accTerm.normalize().scale(8.0);
            }
            pred = pred.add(accTerm);
        }
        if (pred.subtract(pos).dot(losN) < dist * 0.12) {
            return tPos;
        }
        return pred;
    }

    /** 按威胁高度/类型给极限机动角：高空巡航好打，低飞末端难打 */
    private static double maxTurnDeg(Entity threat, double dist, double relY) {
        if (isBallisticThreat(threat)) {
            return 11.0;
        }
        boolean cruise = isCruiseLike(threat);
        boolean low = isLowSeaSkimmer(threat, relY);
        if (cruise && !low) {
            return TURN_HIGH_DEG;
        }
        if (low && dist < 55) return TURN_TERMINAL_LOW_DEG;
        if (low && dist < 100) return TURN_SEA_SKIM_DEG;
        if (low) return TURN_BASE_DEG * 0.85;
        if (relY > 35 || (threat.getDeltaMovement().y < -0.25 && threat.getY() > 100)) {
            return TURN_HIGH_DEG;
        }
        return TURN_BASE_DEG;
    }

    public static boolean isBallisticThreat(Entity e) {
        return e instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
    }

    private static double seekRangeOf(Entity interceptor, Entity threat) {
        return isBallisticThreat(threat) ? BALLISTIC_SEEK_M : MAX_SEEK_M * rangeScale(interceptor);
    }

    /** Seek range a launcher may lock at (ECS envelope, nearest-threat pick). */
    public static double seekRange(Entity interceptor, Entity threat) {
        return seekRangeOf(interceptor, threat);
    }

    private static boolean sweptNear(Vec3 from, Vec3 to, Vec3 tgt, double radius) {
        if (from == null || to == null || tgt == null || radius <= 0) {
            return false;
        }
        double r2 = radius * radius;
        if (to.distanceToSqr(tgt) <= r2 || from.distanceToSqr(tgt) <= r2) {
            return true;
        }
        Vec3 d = to.subtract(from);
        double len2 = d.lengthSqr();
        if (len2 < 1.0e-8) {
            return false;
        }
        double t = Mth.clamp(tgt.subtract(from).dot(d) / len2, 0.0, 1.0);
        return from.add(d.scale(t)).distanceToSqr(tgt) <= r2;
    }

    private static boolean sweptSegments(Vec3 a0, Vec3 a1, Vec3 b0, Vec3 b1, double radius) {
        if (sweptNear(a0, a1, b1, radius) || sweptNear(b0, b1, a1, radius)) {
            return true;
        }
        if (a0 == null || a1 == null || b0 == null || b1 == null) {
            return false;
        }
        double r2 = radius * radius;
        for (int i = 0; i <= 4; i++) {
            double t = i / 4.0;
            Vec3 a = a0.lerp(a1, t);
            Vec3 b = b0.lerp(b1, t);
            if (a.distanceToSqr(b) <= r2) {
                return true;
            }
        }
        return false;
    }

    private static double fuseOf(Entity threat) {
        return isBallisticThreat(threat) ? BALLISTIC_FUSE_M : FUSE_M;
    }

    private static boolean isCruiseLike(Entity e) {
        if (e == null) {
            return false;
        }
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        String p = key != null ? key.getPath().toLowerCase() : "";
        String cn = e.getClass().getSimpleName().toLowerCase();
        return p.contains("cruise") || p.contains("nuclearcruise") || cn.contains("cruise");
    }

    private static boolean isLowSeaSkimmer(Entity e, double relYToIcpt) {
        if (e == null) {
            return false;
        }
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        String p = key != null ? key.getPath().toLowerCase() : "";
        boolean agm = p.contains("agm") || p.contains("antitank") || p.contains("groundmissile");
        // 相对拦截弹不高，或绝对高度偏低且几乎不爬升
        boolean geoLow = relYToIcpt < 18 || (e.getY() < 95 && Math.abs(e.getDeltaMovement().y) < 0.2);
        return agm || geoLow;
    }

    /** 每 tick 最大转角限制（极限机动） */
    private static Vec3 limitTurn(Vec3 curVel, Vec3 wantDir, double maxDeg, double targetSpeed,
            com.yourname.radaraddon.flight.MissileFlightScale tuning) {
        double curSpd = curVel.length();
        Vec3 curDir = curSpd < 1e-4 ? wantDir : curVel.scale(1.0 / curSpd);
        wantDir = wantDir.normalize();
        double dot = Mth.clamp(curDir.dot(wantDir), -1.0, 1.0);
        double ang = Math.acos(dot);
        double maxAng = Math.toRadians(Math.max(0.5, maxDeg));
        Vec3 newDir;
        if (ang <= maxAng || ang < 1e-5) {
            newDir = wantDir;
        } else {
            Vec3 axis = curDir.cross(wantDir);
            if (axis.lengthSqr() < 1e-10) {
                // 近乎反向：绕世界 up 偏一点再转
                axis = curDir.cross(new Vec3(0, 1, 0));
                if (axis.lengthSqr() < 1e-10) axis = new Vec3(1, 0, 0);
            }
            axis = axis.normalize();
            newDir = rotate(curDir, axis, maxAng);
        }
        double cap = Math.max(MAX_SPEED * tuning.speed(), targetSpeed + 0.35 * tuning.speed());
        double response = tuning.isDefault() ? .18 : Math.min(1, .18 * tuning.acceleration() / tuning.speed());
        double spd = Mth.clamp(curSpd + (targetSpeed - curSpd) * response, 0.45 * Math.min(1, tuning.speed()), cap);
        return newDir.scale(spd);
    }

    private static Vec3 rotate(Vec3 v, Vec3 axis, double rad) {
        double c = Math.cos(rad);
        double s = Math.sin(rad);
        // Rodrigues
        return v.scale(c)
                .add(axis.cross(v).scale(s))
                .add(axis.scale(axis.dot(v) * (1 - c)))
                .normalize();
    }

    private static void emitFlightFx(Level level, Entity interceptor, double age) {
        double x = interceptor.getX();
        double y = interceptor.getY();
        double z = interceptor.getZ();
        if (age == 2 && level instanceof ServerLevel sl) {
            var snd = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "missile_launcher"));
            if (snd != null) {
                sl.playSound(null, BlockPos.containing(x, y, z), snd, SoundSource.NEUTRAL, 3.0f, 1.0f);
            }
        }
        if (age < 2 || age > 160) return;

        SimpleParticleType trail = MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get();
        SimpleParticleType smoke = MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get();

        // overrideLimiter：突破粒子可视距离；每 2 tick 发一次，避免每 tick 刷包拖死服务器
        if (level instanceof ServerLevel sl) {
            if (((int) age & 1) == 0) {
                for (var player : sl.players()) {
                    if (player.distanceToSqr(x, y, z) > 384 * 384) continue;
                    sl.sendParticles(player, trail, true, x, y, z, 1, 0.04, 0.04, 0.04, 0.0);
                    sl.sendParticles(player, smoke, true, x, y, z, 2, 0.22, 0.22, 0.22, 0.012);
                }
            }
        } else {
            // 客户端本地补一层，跟飞时更跟手
            level.addParticle(trail, x, y, z, 0, 0, 0);
            level.addParticle(smoke, x, y, z,
                    Mth.nextDouble(RandomSource.create(), -0.35, 0.35),
                    Mth.nextDouble(RandomSource.create(), -0.35, 0.35),
                    Mth.nextDouble(RandomSource.create(), -0.35, 0.35));
        }
    }

    private static Entity resolveLocked(Entity interceptor, Level level) {
        if (!(level instanceof ServerLevel sl) || interceptor == null) {
            return null;
        }
        var data = interceptor.getPersistentData();
        if (!data.hasUUID(NBT_TARGET)) {
            return null;
        }
        Entity e = com.yourname.radaraddon.ActiveMissileIndex.resolve(sl, data.getUUID(NBT_TARGET));
        if (isValidThreat(e) && e.distanceTo(interceptor) <= seekRangeOf(interceptor, e)) {
            return e;
        }
        data.remove(NBT_TARGET);
        return null;
    }

    private static DecoySim resolveBait(Entity interceptor, Level level, Entity locked) {
        if (!(level instanceof ServerLevel sl) || interceptor == null) {
            return null;
        }
        if (CountermeasureCloud.isCommitted(interceptor)) {
            DecoySim decoy = CountermeasureCloud.committedSim(sl, interceptor);
            if (decoy != null && decoy.alive() && interceptor.position().distanceToSqr(decoy.pos()) <= 400.0 * 400.0) {
                return decoy;
            }
            CountermeasureCloud.clearCommit(interceptor);
        }
        DecoySim bait = pickDecoy(sl, interceptor, locked);
        if (bait != null) {
            CountermeasureCloud.commit(interceptor, bait.id());
            return bait;
        }
        return null;
    }

    /** 弹道弹只要附近有诱饵，拦截弹改追诱饵。 */
    private static DecoySim pickDecoy(ServerLevel sl, Entity interceptor, Entity locked) {
        if (sl == null || interceptor == null) {
            return null;
        }
        Vec3 from = interceptor.position();
        double icptR = isBallisticThreat(locked) ? 420.0 : 80.0;
        CountermeasureDecoy a = CountermeasureCloud.nearest(sl, from, icptR, CountermeasureCloud.TYPE_BOTH);
        CountermeasureDecoy b = locked != null
                ? CountermeasureCloud.nearest(sl, locked.position(), 160.0, CountermeasureCloud.TYPE_BOTH)
                : null;
        CountermeasureDecoy best = null;
        double bestD = Double.MAX_VALUE;
        if (a != null && a.id() != null) {
            best = a;
            bestD = from.distanceToSqr(a.pos());
        }
        if (b != null && b.id() != null) {
            double dd = from.distanceToSqr(b.pos());
            if (dd < bestD) {
                best = b;
                bestD = dd;
            }
        }
        if (best == null || best.id() == null) {
            return null;
        }
        if (!isBallisticThreat(locked) && locked != null
                && bestD > locked.distanceToSqr(interceptor) * 1.25) {
            return null;
        }
        return DecoyCloudIndex.get(sl, best.id());
    }

    private static void rememberChase(CompoundTag data, Entity target) {
        if (data == null || target == null) {
            return;
        }
        rememberChaseId(data, target.getUUID());
    }

    private static void rememberChaseId(CompoundTag data, UUID id) {
        if (data == null || id == null) {
            return;
        }
        if (data.hasUUID(NBT_CHASE) && data.getUUID(NBT_CHASE).equals(id)) {
            return;
        }
        data.putUUID(NBT_CHASE, id);
        data.remove(NBT_MIN_DIST);
        data.remove(NBT_OVERSHOOT);
        data.remove(NBT_LAST_X);
        data.remove(NBT_LAST_Y);
        data.remove(NBT_LAST_Z);
        data.remove(NBT_TVX);
        data.remove(NBT_TVY);
        data.remove(NBT_TVZ);
    }

    private static void detonateKill(Level level, Entity interceptor, Entity target, DecoySim bait) {
        if (bait != null) {
            bait.kill();
        } else if (target != null && !target.level().isClientSide) {
            // ECS-2 hit receipt: the fuse fired on the real target (not a decoy). Disappearance alone never writes one.
            com.yourname.radaraddon.ecs2.EcsHitReceipts.record(target.level().dimension().location().toString(),
                    target.getUUID(), com.yourname.radaraddon.ecs2.EcsShooterKind.VLS, interceptor.getId(),
                    target.level().getGameTime());
            if (target instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity om) {
                om.detonate();
            } else {
                target.discard();
            }
        }
        PortableantimissilemissiletansheexplodeProcedure.execute(
                level, interceptor.getX(), interceptor.getY(), interceptor.getZ(), interceptor);
    }

    private static void selfDestruct(Level level, Entity interceptor) {
        // 与命中共用空爆特效（无拆方块）
        PortableantimissilemissiletansheexplodeProcedure.airburst(
                level, interceptor.getX(), interceptor.getY(), interceptor.getZ());
        if (!interceptor.level().isClientSide) interceptor.discard();
    }

    private static String shortThreat(Entity e) {
        if (e == null) return "?";
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return key != null ? key.getPath() : e.getClass().getSimpleName();
    }
}
