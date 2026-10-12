package com.yourname.radaraddon.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.jetbrains.annotations.Nullable;

/**
 * 转台 GUI 必须顶层类，禁止写在 Block/Screen 上的匿名 MenuProvider。
 */
public final class OrdinanceTelMenuProvider implements MenuProvider {

	private final BlockPos pos;
	@Nullable
	private final BlockPos nestLocal;

	public OrdinanceTelMenuProvider(BlockPos pos) {
		this(pos, null);
	}

	public OrdinanceTelMenuProvider(BlockPos pos, @Nullable BlockPos nestLocal) {
		this.pos = pos.immutable();
		this.nestLocal = nestLocal == null ? null : nestLocal.immutable();
	}

	@Override
	public Component getDisplayName() {
		return Component.translatable("block.radaraddon.ordinance_tel");
	}

	@Override
	public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
		return new OrdinanceTelMenu(id, inv, pos, nestLocal);
	}
}
