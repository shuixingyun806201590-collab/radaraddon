package com.yourname.radaraddon.carrier;

import net.minecraft.util.Mth;

/**
 * 固定翼街机模型（WARNO / Spring StrafeAir / 协调转弯）：
 * <ul>
 *   <li>最小转弯半径约束航迹角速度 {@code ω = V/R}</li>
 *   <li>Bank-to-turn：先压坡度，再由当前 bank 驱动航迹转弯</li>
 *   <li>机头贴航迹（侧滑≈0），不做直升机式大侧滑</li>
 * </ul>
 */
public final class CarrierSteer {

    private CarrierSteer() {}

    /** (−180, 180] 最短角差：from → to */
    public static float shortestDeltaYaw(float fromDeg, float toDeg) {
        return Mth.wrapDegrees(toDeg - fromDeg);
    }

    /** 每 tick 最多转 {@code maxRateDeg} 度，朝 to 最短弧逼近；结果 wrap 到 (-180, 180] */
    public static float stepYaw(float fromDeg, float toDeg, float maxRateDeg) {
        float d = shortestDeltaYaw(fromDeg, toDeg);
        float lim = Math.max(0f, maxRateDeg);
        if (d > lim) d = lim;
        else if (d < -lim) d = -lim;
        return Mth.wrapDegrees(fromDeg + d);
    }

    /** 标量朝目标逼近（用于 roll） */
    public static float stepToward(float from, float to, float maxStep) {
        float d = to - from;
        float lim = Math.max(0f, maxStep);
        if (d > lim) d = lim;
        else if (d < -lim) d = -lim;
        return from + d;
    }

    /** 水平方向 → 机头角（未加模型 yawOffset） */
    public static float yawFromDir(double dx, double dz) {
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-8) return 0f;
        return (float) Math.toDegrees(Math.atan2(-dx / len, dz / len));
    }

    /** 机头角（未加 offset）→ 单位方向 (dx,dz) */
    public static void dirFromYaw(float yawDeg, double[] outXZ) {
        double rad = Math.toRadians(yawDeg);
        outXZ[0] = -Math.sin(rad);
        outXZ[1] = Math.cos(rad);
    }

    /** 带模型偏移的渲染 yaw：body → render */
    public static float toRenderYaw(float bodyYawDeg) {
        return bodyYawDeg + CarrierConfig.yawOffset();
    }

    /** 渲染 yaw → body */
    public static float toBodyYaw(float renderYawDeg) {
        return renderYawDeg - CarrierConfig.yawOffset();
    }

    /**
     * 将机头（render yaw）以限速转向目标朝向（render）；
     * 返回本 tick 实际转过的最短角差（signed）。
     */
    public static float steerRenderYaw(CarrierSimPlane p, float wantRenderYaw, float maxRateDeg) {
        float next = stepYaw(p.yaw, wantRenderYaw, maxRateDeg);
        float turned = shortestDeltaYaw(p.yaw, next);
        p.yaw = next;
        return turned;
    }

    /** 最短弧插值（替换散落 lerpYaw）；结果 wrap */
    public static float blendYaw(float fromDeg, float toDeg, float t) {
        return Mth.wrapDegrees(fromDeg + shortestDeltaYaw(fromDeg, toDeg) * Mth.clamp(t, 0f, 1f));
    }

    /**
     * 空速 + 转弯半径 → 最大航迹角速度（度/tick）
     */
    public static float courseRateFromRadius(double moveSpeed, double turnRadius) {
        double v = Math.max(0.2, moveSpeed);
        double r = Math.max(8.0, turnRadius);
        return (float) Math.toDegrees(v / r);
    }

    /**
     * BAR 式任务相关转弯半径：巡航 / 航渡 / 攻击对正 / 攻击进线 / 着舰。
     * 参照 Beyond All Reason 在 ATTACK 指令下放大 bomber turnRadius。
     */
    public static double turnRadiusFor(CarrierSimPlane p) {
        if (p == null) return CarrierConfig.TURN_RADIUS_CRUISE;
        return switch (p.state) {
            case RETURN, APPROACH, RECOVER -> CarrierConfig.TURN_RADIUS_LAND;
            case ATTACK -> {
                if (p.mocapJoined || p.attackStage >= 1) {
                    yield CarrierConfig.TURN_RADIUS_ATTACK_RUN;
                }
                yield CarrierConfig.TURN_RADIUS_ATTACK;
            }
            case LAUNCH -> CarrierConfig.TURN_RADIUS_TRANSIT;
            default -> p.orbitTransit ? CarrierConfig.TURN_RADIUS_TRANSIT : CarrierConfig.TURN_RADIUS_CRUISE;
        };
    }

    /**
     * 兼容旧调用：基准速率按速度缩放。新代码应优先用 {@link #courseRateFromRadius}。
     */
    public static float yawRateForSpeed(float baseRateDeg, double moveSpeed) {
        double ref = Math.max(0.2, CarrierConfig.YAW_RATE_REF_SPEED);
        double scale = Mth.clamp(ref / Math.max(0.35, moveSpeed), 0.42, 1.35);
        return (float) (baseRateDeg * scale);
    }

    /**
     * 自由飞行一 tick：bank-to-turn + 沿航迹位移。
     *
     * @param turnRadius 最小转弯半径（格）
     * @param maxBank    最大坡度绝对值（度）
     * @return 本 tick 航迹转角（signed deg）
     */
    public static float flyBankToTurn(CarrierSimPlane p, float wantCourseBody, double turnRadius, float maxBank) {
        ensureCourse(p);
        float err = shortestDeltaYaw(p.course, wantCourseBody);
        float bankLimit = Math.max(8f, Math.abs(maxBank));

        // 航向误差 → 目标坡度（正误差=需增大 course=右转=正 roll）
        float wantBank = Mth.clamp(err * CarrierConfig.BANK_ERR_GAIN, -bankLimit, bankLimit);
        // 误差很小时收翼，避免巡航抖动
        if (Math.abs(err) < 1.2f) {
            wantBank = Mth.lerp(0.35f, wantBank, 0f);
        }
        p.roll = stepToward(p.roll, wantBank, CarrierConfig.BANK_RATE);

        float maxRate = courseRateFromRadius(p.moveSpeed, turnRadius);
        // 转弯由当前 bank 驱动（协调转弯）；翼平几乎不拧航迹
        float bankFrac = Mth.clamp(p.roll / bankLimit, -1.25f, 1.25f);
        float bankDriven = maxRate * bankFrac;

        float course0 = p.course;
        float step = bankDriven;
        // 禁止对着目标方向反向大幅过冲
        if (Math.signum(step) == Math.signum(err) || Math.abs(err) < 0.8f) {
            if (Math.abs(step) > Math.abs(err)) {
                step = err;
            }
        } else {
            // 正在反向改坡：弱化错误方向转弯
            step *= 0.2f;
        }
        p.course = Mth.wrapDegrees(course0 + step);

        double bleed = Math.abs(step) * CarrierConfig.TURN_BLEED;
        if (bleed > 0) {
            p.moveSpeed = Math.max(CarrierConfig.TURN_MIN_SPEED, p.moveSpeed - bleed);
        }

        double[] dir = new double[2];
        dirFromYaw(p.course, dir);
        p.x += dir[0] * p.moveSpeed;
        p.z += dir[1] * p.moveSpeed;

        alignNoseCoordinated(p);
        return shortestDeltaYaw(course0, p.course);
    }

    /**
     * 仅姿态：平滑到目标坡度，航迹/机头限速贴 wantCourse（圆周约束位姿用）。
     * roll 只跟 wantBank，不跟瞬时 dCourse——避免左右抽搐。
     */
    public static float alignBankAttitude(CarrierSimPlane p, float wantCourseBody, float wantBank, double turnRadius) {
        ensureCourse(p);
        float bankLimit = Math.max(8f, Math.abs(wantBank) + 8f);
        float clampedWant = Mth.clamp(wantBank, -bankLimit, bankLimit);
        p.roll = stepToward(p.roll, clampedWant, CarrierConfig.BANK_RATE);

        float maxRate = courseRateFromRadius(Math.max(0.4, p.moveSpeed), turnRadius);
        // 在轨时允许略快追上切向，但仍受半径约束
        float course0 = p.course;
        p.course = stepYaw(course0, wantCourseBody, maxRate * 1.35f);
        alignNoseCoordinated(p);
        return shortestDeltaYaw(course0, p.course);
    }

    /** @deprecated 用 {@link #flyBankToTurn}；保留薄包装以免漏改调用点 */
    public static float flyInertia(CarrierSimPlane p, float wantCourseBody, float courseRateDeg, float noseRateDeg) {
        double r = Math.max(8.0, p.moveSpeed / Math.toRadians(Math.max(0.2, courseRateDeg)));
        return flyBankToTurn(p, wantCourseBody, r, CarrierConfig.ORBIT_BANK);
    }

    /** @deprecated 用 {@link #alignBankAttitude} */
    public static float alignAttitude(CarrierSimPlane p, float wantCourseBody, float courseRateDeg, float noseRateDeg) {
        float err = shortestDeltaYaw(ensureCourse(p), wantCourseBody);
        float wantBank = Mth.clamp(err * CarrierConfig.BANK_ERR_GAIN, -CarrierConfig.ORBIT_BANK, CarrierConfig.ORBIT_BANK);
        double r = Math.max(8.0, p.moveSpeed / Math.toRadians(Math.max(0.2, courseRateDeg)));
        return alignBankAttitude(p, wantCourseBody, wantBank, r);
    }

    private static float ensureCourse(CarrierSimPlane p) {
        if (!Float.isFinite(p.course)) {
            p.course = toBodyYaw(p.yaw);
        }
        return p.course;
    }

    /** 协调：机头贴航迹，侧滑硬限制很小 */
    private static void alignNoseCoordinated(CarrierSimPlane p) {
        float bodyNose = toBodyYaw(p.yaw);
        float wantNose = p.course;
        float noseRate = Math.max(CarrierConfig.BANK_RATE * 1.4f,
                courseRateFromRadius(p.moveSpeed, CarrierConfig.TURN_RADIUS_CRUISE) * 1.6f);
        float nextNose = stepYaw(bodyNose, wantNose, noseRate);
        float slip = shortestDeltaYaw(p.course, nextNose);
        if (Math.abs(slip) > CarrierConfig.SIDESLIP_MAX) {
            nextNose = Mth.wrapDegrees(p.course + Math.signum(slip) * CarrierConfig.SIDESLIP_MAX);
        }
        p.yaw = Mth.wrapDegrees(toRenderYaw(nextNose));
    }
}
