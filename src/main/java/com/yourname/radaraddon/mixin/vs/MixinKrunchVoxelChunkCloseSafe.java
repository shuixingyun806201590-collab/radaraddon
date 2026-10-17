package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.KrunchVoxelLifetime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.physics_api.VSByteBuffer;
import org.valkyrienskies.physics_api_krunch.voxel.KrunchLod1BlockRegistry;

/**
 * {@code close} 调 {@code deleteChunk} 释放原生页。先摘认领并等该地址在飞拷贝，
 * 再让原 close 释放；返回后放行地址复用。烘焙只跳过未认领/正在关的块。
 */
@Mixin(targets = "org.valkyrienskies.physics_api_krunch.voxel.KrunchVoxelChunk16", remap = false)
public abstract class MixinKrunchVoxelChunkCloseSafe {

	@Unique
	private static final ThreadLocal<Long> RADAR$BAKE_ADDR = new ThreadLocal<>();

	@Unique
	private long radar$closingAddr;

	@Shadow(remap = false)
	private long chunkAddress;

	@Inject(
			method = "<init>(JLorg/valkyrienskies/physics_api_krunch/voxel/KrunchLod1BlockRegistry;)V",
			at = @At("RETURN"),
			remap = false)
	private void radar$claimCopied(long addr, KrunchLod1BlockRegistry registry, CallbackInfo ci) {
		KrunchVoxelLifetime.claim(this.chunkAddress);
	}

	@Inject(
			method = "<init>(Lorg/valkyrienskies/physics_api_krunch/voxel/KrunchLod1BlockRegistry;)V",
			at = @At("RETURN"),
			remap = false)
	private void radar$claimEmpty(KrunchLod1BlockRegistry registry, CallbackInfo ci) {
		KrunchVoxelLifetime.claim(this.chunkAddress);
	}

	@Inject(method = "close", at = @At("HEAD"), remap = false)
	private void radar$markClosingBeforeDelete(CallbackInfo ci) {
		long addr = this.chunkAddress;
		this.radar$closingAddr = addr;
		if (addr == 0L) {
			return;
		}
		KrunchVoxelLifetime.markClosingAndWait(addr);
	}

	@Inject(method = "close", at = @At("RETURN"), remap = false)
	private void radar$releaseAfterDelete(CallbackInfo ci) {
		long addr = this.radar$closingAddr;
		this.radar$closingAddr = 0L;
		KrunchVoxelLifetime.released(addr);
	}

	@Inject(method = "bakeChunk", at = @At("HEAD"), cancellable = true, remap = false)
	private void radar$skipBakeClosing(VSByteBuffer buffer, CallbackInfo ci) {
		long addr = this.chunkAddress;
		if (!KrunchVoxelLifetime.beginUse(addr)) {
			ci.cancel();
			return;
		}
		RADAR$BAKE_ADDR.set(Long.valueOf(addr));
	}

	@Inject(method = "bakeChunk", at = @At("RETURN"), remap = false)
	private void radar$endBakeUse(VSByteBuffer buffer, CallbackInfo ci) {
		Long held = RADAR$BAKE_ADDR.get();
		if (held == null) {
			return;
		}
		RADAR$BAKE_ADDR.remove();
		KrunchVoxelLifetime.endUse(held.longValue());
	}
}
