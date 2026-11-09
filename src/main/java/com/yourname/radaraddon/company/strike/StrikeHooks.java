package com.yourname.radaraddon.company.strike;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 炸弹爆炸 → 轰炸合同计分的唯一入口（由 WeaponDestruction.submitChecked 在提交成功后调用；爆心已是世界坐标）。
 * 没有进行中的轰炸合同时只读一个计数就返回。
 */
public final class StrikeHooks {

    /** 进行中的轰炸合同数（StrikeOps 维护；停服清零）。 */
    static volatile int active;

    private StrikeHooks() {}

    public static void blast(ServerLevel level, Vec3 center, double power, UUID owner, boolean bomb) {
        if (active <= 0 || level == null || center == null) return;
        if (!StrikeRules.admit(level.dimension() == Level.OVERWORLD, bomb)) {
            StrikeOps.diagnose(level, center.x, center.z, "不是炸弹类（导弹/炮弹不计）或不在主世界");
            return;
        }
        StrikeOps.onBlast(level, center.x, center.z, power, owner);
    }

    public static void setActive(int n) {
        active = Math.max(0, n);
    }

    public static int active() {
        return active;
    }
}
