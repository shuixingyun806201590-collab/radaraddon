package com.yourname.radaraddon.bread.rpg;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;

/** Server side of the R reload (BREAD-B2A 3.1). Everything is read from the server inventory; the packet carries nothing. */
public final class BreadRpgReload {
	private BreadRpgReload() {}

	public static void handle(ServerPlayer player) {
		if (player == null || !VS2ReflectionHelper.isLiveMinecraftLevel(player.level())) {
			return;
		}
		ItemStack main = player.getMainHandItem();
		if (!(main.getItem() instanceof BreadRpgItem rpg) || rpg.load().loaded()) {
			return;
		}
		if (BreadRpgFire.onCooldown(player)) {
			return;
		}
		ItemStack off = player.getOffhandItem();
		if (!(off.getItem() instanceof BreadRpgRocketItem rocket)) {
			player.displayClientMessage(Component.translatable("message.radaraddon.portable_rpg.need_rocket"), true);
			return;
		}
		ItemStack loaded = new ItemStack(rocket.load() == BreadRpgLoad.HEAT
				? MianbaosModernwarfareModItems.PORTABLE_RPG_ITEM_2.get()
				: MianbaosModernwarfareModItems.PORTABLE_RPG_ITEM_3.get());
		if (!player.getAbilities().instabuild) {
			off.shrink(1);
		}
		player.setItemInHand(InteractionHand.MAIN_HAND, loaded);
		BreadRpgFire.startCooldown(player);
		BlockPos pos = player.blockPosition();
		player.level().playSound(null, pos, SoundEvents.CANDLE_PLACE, SoundSource.PLAYERS, 1.0F, 1.0F);
		player.inventoryMenu.broadcastChanges();
	}
}
