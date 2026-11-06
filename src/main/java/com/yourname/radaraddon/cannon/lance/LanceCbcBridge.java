package com.yourname.radaraddon.cannon.lance;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * {@code mixin.cbc.MixinMountedBigCannonLance} 只反射本类（织进 CBC 的类不得硬引本模组，CNF 规则）。
 * 参数用 Object/Entity，反射签名稳定；非光矛炮第一次扫过后缓存为“不是”，之后每 tick 一次 Map 查询。
 */
public final class LanceCbcBridge {
    private LanceCbcBridge() {}

    public static void tick(Object contraption, Level level, Entity entity) {
        if (level == null || level.isClientSide) return;
        if (contraption instanceof MountedBigCannonContraption c && entity instanceof PitchOrientedContraptionEntity poce) {
            LanceServer.tick(c, level, poce);
        }
    }

    public static void redstone(Object contraption, Entity entity, int firePower) {
        if (contraption instanceof MountedBigCannonContraption c && entity instanceof PitchOrientedContraptionEntity poce
                && !poce.level().isClientSide) {
            LanceServer.redstone(c, poce, firePower);
        }
    }

    public static void pulse(Object contraption, Entity entity) {
        if (contraption instanceof MountedBigCannonContraption c && entity instanceof PitchOrientedContraptionEntity poce
                && !poce.level().isClientSide) {
            LanceServer.pulse(c, poce);
        }
    }
}
