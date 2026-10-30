package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aam.RackVisualShift;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 挂架微调客户端：提示、退档清缓存、收到同步后重建网格（LOG-1 从 RackVisualShift 搬来：通用类里不留 Minecraft）。独立顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RackVisualShiftClient {

	private RackVisualShiftClient() {}

	/** 客户端：写入缓存并强制重建该格网格。状态没变时原版 setBlock 不会重画。 */
	public static void apply(BlockPos pos, int packed) {
		RackVisualShift.remember(pos, packed);
		if (!net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient()) {
			return;
		}
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null || mc.levelRenderer == null || pos == null) {
				return;
			}
			int x = pos.getX(), y = pos.getY(), z = pos.getZ();
			mc.levelRenderer.setBlocksDirty(x - 1, y - 1, z - 1, x + 1, y + 1, z + 1);
			BlockEntity be = mc.level.getBlockEntity(pos);
			if (be != null) {
				RackVisualShift.writeForge(be, packed);
				be.requestModelDataUpdate();
			}
			try {
				Class<?> wr = Class.forName("me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer");
				Object inst = wr.getMethod("instance").invoke(null);
				if (inst != null) {
					wr.getMethod("scheduleRebuildForBlockArea",
							int.class, int.class, int.class, int.class, int.class, int.class, boolean.class)
							.invoke(inst, x - 1, y - 1, z - 1, x + 1, y + 1, z + 1, true);
				}
			} catch (Throwable ignored) {
			}
		} catch (Throwable ignored) {
		}
	}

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
