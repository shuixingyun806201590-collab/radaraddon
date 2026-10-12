package com.yourname.radaraddon.wreck;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AiWreckEvents {

	private AiWreckEvents() {}

	@SubscribeEvent
	public static void onTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		AiWreckOps.tick(event.getServer());
	}

	@SubscribeEvent
	public static void onChunkLoad(ChunkEvent.Load event) {
		if (!(event.getChunk() instanceof LevelChunk chunk)) return;
		if (!(event.getLevel() instanceof ServerLevel level)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		AiWreckOps.onChunkLoad(level, chunk);
	}

	@SubscribeEvent
	public static void onBreak(BlockEvent.BreakEvent event) {
		AiWreckOps.onBreak(event);
	}

	@SubscribeEvent
	public static void onUse(PlayerInteractEvent.RightClickBlock event) {
		AiWreckOps.onUse(event);
	}

	@SubscribeEvent
	public static void onUseItem(PlayerInteractEvent.RightClickItem event) {
		if (event.getLevel() == null || event.getLevel().isClientSide()) return;
		AiWreckLoot.stamp(event.getItemStack());
	}
}
