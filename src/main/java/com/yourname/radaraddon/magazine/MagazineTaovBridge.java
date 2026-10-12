package com.yourname.radaraddon.magazine;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.fml.ModList;

/**
 * TAOV 炮架软桥：仅在 taov_core 装载时加载本类，调用 ICannonAccess.taov$reloadCannon。
 * 完整保留传入 ItemStack 的 NBT（由 TAOV/CBC 插入路径原样使用）。
 */
public final class MagazineTaovBridge {

    public static final String TAOV_MOD = "taov_core";

    private MagazineTaovBridge() {}

    public static boolean isPresent() {
        return ModList.get().isLoaded(TAOV_MOD);
    }

    /**
     * @return null = 非 TAOV 炮架或未组装；否则为 remainder（拒绝时可能与输入同引用）
     */
    public static ItemStack tryReload(BlockEntity mountBe, ItemStack stack, boolean simulate) {
        if (!isPresent() || mountBe == null || stack == null || stack.isEmpty()) {
            return null;
        }
        return MagazineTaovBridgeInner.reload(mountBe, stack, simulate);
    }

    public static boolean isAssembledMount(BlockEntity mountBe) {
        if (!isPresent() || mountBe == null) return false;
        return MagazineTaovBridgeInner.isAssembled(mountBe);
    }
}
