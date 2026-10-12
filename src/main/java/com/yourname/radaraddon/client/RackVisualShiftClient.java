package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aam.RackVisualShift;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 挂架微调客户端：提示、退档清缓存。独立顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RackVisualShiftClient {

	private RackVisualShiftClient() {}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		try {
			RackVisualShift.clearClientCache();
		} catch (Throwable ignored) {
		}
	}

	@SubscribeEvent
	public static void onTooltip(ItemTooltipEvent event) {
		ItemStack stack = event.getItemStack();
		if (stack == null || stack.isEmpty()) {
			return;
		}
		Item item = stack.getItem();
		if (!(item instanceof BlockItem bi)) {
			return;
		}
		if (!RackVisualShift.isTunable(bi.getBlock().defaultBlockState())) {
			return;
		}
		event.getToolTip().add(Component.translatable("block.radaraddon.rack_visual_shift.wrench")
				.withStyle(ChatFormatting.GRAY));
	}
}
