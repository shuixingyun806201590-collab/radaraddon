package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.KrunchVoxelLifetime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.physics_api_krunch.voxel.KrunchLod1BlockRegistry;
import org.valkyrienskies.physics_api_krunch.voxel.KrunchVoxelChunk16;

/**
 * {@code copyVoxel16Chunk} 把地址交给 native memcpy。船已 close 后线程池仍可能
 * 跑排队拷贝。未认领或正在关闭则返回地址 0 的空壳（不调 {@code createEmptyVoxelChunk16Native}）。
 */
@Mixin(targets = "org.valkyrienskies.physics_api_krunch.voxel.KrunchUnsafeVoxelChunk16Reference", remap = false)
public abstract class MixinKrunchCopyVoxelChunkSafe {

	@Shadow(remap = false)
	private long chunkAddress;

	@Shadow(remap = false)
	private KrunchLod1BlockRegistry lod1BlockRegistry;

	@Shadow(remap = false)
	private static native long copyVoxel16ChunkUnsafe(long chunkAddress);

	@Inject(
			method = "copyVoxel16Chunk()Lorg/valkyrienskies/physics_api_krunch/voxel/KrunchVoxelChunk16;",
			at = @At("HEAD"),
			cancellable = true,
			remap = false)
	private void radar$safeCopy(CallbackInfoReturnable<KrunchVoxelChunk16> cir) {
		long addr = this.chunkAddress;
		if (!KrunchVoxelLifetime.beginUse(addr)) {
			cir.setReturnValue(new KrunchVoxelChunk16(0L, this.lod1BlockRegistry));
			return;
		}
		try {
			long copied = copyVoxel16ChunkUnsafe(addr);
			cir.setReturnValue(new KrunchVoxelChunk16(copied, this.lod1BlockRegistry));
		} finally {
			KrunchVoxelLifetime.endUse(addr);
		}
	}
}
