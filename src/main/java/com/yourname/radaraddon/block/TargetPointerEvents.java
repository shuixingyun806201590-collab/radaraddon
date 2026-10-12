package com.yourname.radaraddon.block;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.TargetPointerBlockEntity;
import com.yourname.radaraddon.bread.cannon.MountedTargetPointerContraption;
import com.yourname.radaraddon.network.SafeClientDispatch;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 拦截面包原 ID 右键、tick 已有 BE、底座组装件交互。禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TargetPointerEvents {

	private static final Map<String, Set<BlockPos>> LIVE = new ConcurrentHashMap<>();

	private TargetPointerEvents() {}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
		if (event.getHand() != InteractionHand.MAIN_HAND) {
			return;
		}
		Level level = event.getLevel();
		BlockPos pos = event.getPos();
		if (level == null || pos == null) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		if (!TargetPointerOps.isPointer(state)) {
			return;
		}
		if (state.getBlock() instanceof TargetPointerBlock) {
			return;
		}
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
		remember(level, pos);
		if (level.isClientSide) {
			SafeClientDispatch.run("com.yourname.radaraddon.client.TargetPointerClientHooks",
					"open", BlockPos.class, pos);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
		tryOpenMounted(event.getHand(), event.getTarget(), event.getLevel(), event);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
		tryOpenMounted(event.getHand(), event.getTarget(), event.getLevel(), event);
	}

	private static void tryOpenMounted(InteractionHand hand, Entity target, Level level,
			PlayerInteractEvent event) {
		if (hand != InteractionHand.MAIN_HAND || target == null || level == null) {
			return;
		}
		if (!(target instanceof PitchOrientedContraptionEntity poce)) {
			return;
		}
		if (!(poce.getContraption() instanceof MountedTargetPointerContraption)) {
			return;
		}
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
		if (level.isClientSide) {
			SafeClientDispatch.run("com.yourname.radaraddon.client.TargetPointerClientHooks",
					"openMounted", Integer.class, poce.getId());
		}
	}

	@SubscribeEvent
	public static void onPlace(BlockEvent.EntityPlaceEvent event) {
		if (event.getLevel() == null || event.getPos() == null) {
			return;
		}
		if (!TargetPointerOps.isPointer(event.getPlacedBlock())) {
			return;
		}
		if (event.getPlacedBlock().getBlock() instanceof TargetPointerBlock) {
			return;
		}
		if (event.getLevel() instanceof Level level) {
			remember(level, event.getPos());
		}
	}

	@SubscribeEvent
	public static void onChunkLoad(ChunkEvent.Load event) {
		if (!(event.getChunk() instanceof LevelChunk chunk)) {
			return;
		}
		if (!(event.getLevel() instanceof ServerLevel sl)) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		for (BlockEntity be : chunk.getBlockEntities().values()) {
			if (be == null || be instanceof TargetPointerBlockEntity) {
				continue;
			}
			if (TargetPointerOps.isPointer(be.getBlockState())) {
				remember(sl, be.getBlockPos());
			}
		}
	}

	@SubscribeEvent
	public static void onChunkUnload(ChunkEvent.Unload event) {
		if (!(event.getChunk() instanceof LevelChunk chunk)) {
			return;
		}
		if (!(event.getLevel() instanceof ServerLevel sl)) {
			return;
		}
		Set<BlockPos> set = LIVE.get(key(sl));
		if (set == null || set.isEmpty()) {
			return;
		}
		int cx = chunk.getPos().x;
		int cz = chunk.getPos().z;
		List<BlockPos> drop = new ArrayList<>();
		for (BlockPos p : set) {
			if ((p.getX() >> 4) == cx && (p.getZ() >> 4) == cz) {
				drop.add(p);
			}
		}
		for (BlockPos p : drop) {
			set.remove(p);
			TargetPointerOps.stopWorld(sl, p);
		}
	}

	@SubscribeEvent
	public static void onLeave(EntityLeaveLevelEvent event) {
		if (!(event.getLevel() instanceof ServerLevel sl)) {
			return;
		}
		Entity e = event.getEntity();
		if (e instanceof PitchOrientedContraptionEntity poce
				&& poce.getContraption() instanceof MountedTargetPointerContraption) {
			TargetPointerOps.stopEntity(sl, poce.getUUID());
		}
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		if (!(event.level instanceof ServerLevel sl)) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		Set<BlockPos> set = LIVE.get(key(sl));
		if (set == null || set.isEmpty()) {
			return;
		}
		List<BlockPos> drop = null;
		for (BlockPos pos : set) {
			BlockEntity be = ExistingBlockEntities.get(sl, pos);
			if (be == null || be instanceof TargetPointerBlockEntity || !TargetPointerOps.isPointer(be.getBlockState())) {
				if (drop == null) {
					drop = new ArrayList<>();
				}
				drop.add(pos);
				TargetPointerOps.stopWorld(sl, pos);
				continue;
			}
			boolean powered = sl.hasNeighborSignal(pos);
			TargetPointerOps.laseWorld(sl, pos, be.getBlockState(), be, powered);
		}
		if (drop != null) {
			for (BlockPos p : drop) {
				set.remove(p);
			}
		}
	}

	private static void remember(Level level, BlockPos pos) {
		if (level == null || pos == null || level.isClientSide) {
			return;
		}
		LIVE.computeIfAbsent(key(level), k -> ConcurrentHashMap.newKeySet()).add(pos.immutable());
	}

	private static String key(Level level) {
		return level.dimension().location().toString();
	}
}
