package com.yourname.radaraddon.magazine;

import com.verr1.taov.mixinduck.ICannonAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 仅由 {@link MagazineTaovBridge} 在确认 taov_core 存在后触达，避免 NoClassDefFoundError。
 */
final class MagazineTaovBridgeInner {

    private MagazineTaovBridgeInner() {}

    static ItemStack reload(BlockEntity mountBe, ItemStack stack, boolean simulate) {
        if (!(mountBe instanceof ICannonAccess cannon)) return null;
        if (!cannon.taov$isAssembled()) return null;
        if (cannon.taov$getContraption() == null) return null;
        return cannon.taov$reloadCannon(stack, simulate);
    }

    static boolean isAssembled(BlockEntity mountBe) {
        return mountBe instanceof ICannonAccess cannon
                && cannon.taov$isAssembled()
                && cannon.taov$getContraption() != null;
    }
}
