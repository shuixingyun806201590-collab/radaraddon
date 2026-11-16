package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.airc.game.AircWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * AIRC-3: every change of a block goes through here on both sides (placing, breaking, explosions, pistons, contraptions,
 * doors opening), which the Forge block events do not all see. The air chambers only look the chunk up in their own table of
 * tracked ships' chunks (for any other chunk that is all it costs), and care only for a change between a block that holds
 * water out and one that does not.
 */
@Mixin(LevelChunk.class)
public abstract class MixinLevelChunkAircChange {
	@Inject(method = {"setBlockState(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;",
			"m_6978_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;"}, at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$aircBlockChanged(BlockPos pos, BlockState state, boolean moved, CallbackInfoReturnable<BlockState> cir) {
		try {
			com.yourname.radaraddon.airc.game.AircDry.hookSeen(8);
			BlockState before = cir.getReturnValue();
			if (before == null || before == state) return;
			Level level = ((LevelChunk) (Object) this).getLevel();
			AircWorld world = AircWorld.peek(level);
			if (world != null) world.blockChanged(pos, before, state);
		} catch (Throwable t) {
			// never break a block change
			com.yourname.radaraddon.airc.game.AircDry.hookFailed("block change", t);
		}
	}
}
