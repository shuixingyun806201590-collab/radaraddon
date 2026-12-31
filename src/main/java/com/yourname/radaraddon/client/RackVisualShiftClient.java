package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.aam.MountShiftOpen;
import com.yourname.radaraddon.aam.MountedShiftTarget;
import com.yourname.radaraddon.block.SensorDisplayWrench;
import com.yourname.radaraddon.world.ExistingBlockEntities;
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

	public static void open(MountShiftOpen packet) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		if (packet.reply()) {
			if (mc.screen instanceof MountShiftScreen edit && edit.entityId == packet.entityId()
					&& edit.pos.equals(packet.pos())) edit.acknowledge(packet.packed());
			return;
		}
		if (mc.screen != null || !SensorDisplayWrench.held(mc.player)) return;
		var target = MountedShiftTarget.find(mc.level, packet.pos(), packet.entityId());
		if (packet.entityId() != 0 ? target == null : !mc.level.hasChunkAt(packet.pos())) return;
		var state = target != null ? target.shiftState() : mc.level.getBlockState(packet.pos());
		var mount = RackVisualShift.mount(state);
		if (mount == null) return;
		if (target == null) preview(packet.pos(), packet.packed());
		else target.applyShift(packet.packed());
		mc.setScreen(new MountShiftScreen(mc.level, packet.pos(), state, mount, packet.packed(), packet.entityId()));
	}

	public static void apply(BlockPos pos, int packed) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || pos == null) return;
		if (mc.screen instanceof MountShiftScreen edit && edit.entityId == 0 && edit.pos.equals(pos)) edit.acknowledge(packed);
		else preview(pos, packed);
	}

	static void preview(BlockPos pos, int packed) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || !mc.level.hasChunkAt(pos)) return;
		var state = mc.level.getBlockState(pos);
		var mount = RackVisualShift.mount(state);
		if (mount == null && !RackVisualShift.isTunable(state)) return;
		// Extension blocks keep the angle in the high byte and may update the shared cache before this packet.
		BlockEntity be = mount == null ? null : ExistingBlockEntities.get(mc.level, pos);
		if (mount != null && RackVisualShift.cachedPacked(pos) == packed && (be == null || RackVisualShift.readForge(be) == packed)) return;
		RackVisualShift.remember(pos, packed);
		if (be != null) {
			RackVisualShift.writeForge(be, packed);
			if (mount.syncMuzzle()) return; // the cannon renderer reads the BE on every frame
			be.requestModelDataUpdate();
		}
		int x = pos.getX(), y = pos.getY(), z = pos.getZ();
		mc.levelRenderer.setBlocksDirty(x - 1, y - 1, z - 1, x + 1, y + 1, z + 1);
	}

	@SubscribeEvent public static void onUnload(net.minecraftforge.event.level.LevelEvent.Unload event) {
		if (event.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel)
			RackVisualShift.clearClientCache();
	}

	@SubscribeEvent public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		RackVisualShift.clearClientCache();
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
