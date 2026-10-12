package com.yourname.radaraddon.aam;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RackTuneOpenPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RackTuneEvents {

	private RackTuneEvents() {}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		if (event.isCanceled()) return;
		if (event.getHand() != InteractionHand.MAIN_HAND) return;
		if (event.getItemStack() != null && !event.getItemStack().isEmpty()) return;
		BlockPos pos = event.getPos();
		if (pos == null || event.getLevel() == null) return;
		BlockState state = event.getLevel().getBlockState(pos);
		if (!RackTune.canTuneEmptyHand(state)) return;
		if (event.getLevel().isClientSide()) {
			RadarAddonNetwork.sendToServer(new RackTuneOpenPacket(pos));
		}
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
		event.setUseBlock(net.minecraftforge.eventbus.api.Event.Result.DENY);
		event.setUseItem(net.minecraftforge.eventbus.api.Event.Result.DENY);
	}
}
