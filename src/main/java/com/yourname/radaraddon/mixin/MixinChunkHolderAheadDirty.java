package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.ChunkSendAhead;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VSPEED-3b (see ChunkSendAhead): a block or light change in a chunk makes a copy of it sent ahead of a player out of date (the
 * player is not in vanilla's view of it yet and gets no updates). Woven into vanilla: may name this mod's classes.
 */
@Mixin(value = ChunkHolder.class, priority = 1090)
public abstract class MixinChunkHolderAheadDirty {
	@Inject(method = {"blockChanged(Lnet/minecraft/core/BlockPos;)V", "m_140056_(Lnet/minecraft/core/BlockPos;)V"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$aheadBlock(BlockPos pos, CallbackInfo ci) {
		ChunkSendAhead.changed(((ChunkHolder) (Object) this).getPos().toLong());
	}

	@Inject(method = {"sectionLightChanged(Lnet/minecraft/world/level/LightLayer;I)V", "m_140036_(Lnet/minecraft/world/level/LightLayer;I)V"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$aheadLight(LightLayer layer, int section, CallbackInfo ci) {
		ChunkSendAhead.changed(((ChunkHolder) (Object) this).getPos().toLong());
	}
}
