package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.KrunchVoxelLifetime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.physics_api.VSByteBuffer;
import org.valkyrienskies.physics_api_krunch.voxel.KrunchLod1BlockRegistry;

/**
 * {@code close} 调 {@code deleteChunk} 释放原生页。先摘认领并等该地址在飞拷贝，
 * 关闭只分离一次地址，等使用者退出后释放。烘焙的每次 native 调用均用 finally 归还计数。
 */
@Mixin(targets = "org.valkyrienskies.physics_api_krunch.voxel.KrunchVoxelChunk16", remap = false)
public abstract class MixinKrunchVoxelChunkCloseSafe {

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

    @Shadow(remap = false) private static native void deleteChunk(long addr);

    @Shadow(remap = false) private void ensureNotDeleted() { throw new AssertionError(); }

    @Inject(method = "getChunkAddress()J", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$transferOwnership(CallbackInfoReturnable<Long> cir) {
        long addr;
        synchronized (this) {
            ensureNotDeleted();
            addr = this.chunkAddress;
            this.chunkAddress = 0L;
        }
        // getChunkAddress is a MOVE into a native shape, not a getter. The native
        // shape may free this page without invoking Java close. Forget the claim.
        KrunchVoxelLifetime.markClosingAndWait(addr);
        KrunchVoxelLifetime.released(addr);
        cir.setReturnValue(addr);
    }

    @Inject(method = "close", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$closeAfterUsers(CallbackInfo ci) {
        long addr;
        // Detach the Java owner once: concurrent/repeated close must not delete the same page twice.
        synchronized (this) {
            addr = this.chunkAddress;
            this.chunkAddress = 0L;
        }
        if (addr != 0L) {
            KrunchVoxelLifetime.markClosingAndWait(addr);
            try { deleteChunk(addr); }
            finally { KrunchVoxelLifetime.released(addr); }
        }
        ci.cancel();
    }

	// Lease each native operation, not HEAD/RETURN: serialization/native exceptions must release the lease.
    @Shadow(remap = false) private static native void applyDenseVoxelChunkUpdate(long a, long r, long b, int n);
    @Shadow(remap = false) private static native void applySparseVoxelChunkUpdate(long a, long r, long b, int n);
    @Shadow(remap = false) private static native void bakeVoxel16Chunk(long a, long r);

    @Inject(method = "bakeChunk", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$skipBakeClosing(VSByteBuffer buffer, CallbackInfo ci) {
        if (KrunchVoxelLifetime.isClosed(this.chunkAddress)) ci.cancel();
    }
    @Redirect(method = "bakeChunk", at = @At(value = "INVOKE",
        target = "Lorg/valkyrienskies/physics_api_krunch/voxel/KrunchVoxelChunk16;applyDenseVoxelChunkUpdate(JJJI)V"), remap = false)
    private void radar$dense(long a, long r, long b, int n) {
        if (!KrunchVoxelLifetime.beginUse(a)) { KrunchVoxelLifetime.skipped("dense"); return; }
        try { applyDenseVoxelChunkUpdate(a, r, b, n); }
        finally { KrunchVoxelLifetime.endUse(a); }
    }
    @Redirect(method = "bakeChunk", at = @At(value = "INVOKE",
        target = "Lorg/valkyrienskies/physics_api_krunch/voxel/KrunchVoxelChunk16;applySparseVoxelChunkUpdate(JJJI)V"), remap = false)
    private void radar$sparse(long a, long r, long b, int n) {
        if (!KrunchVoxelLifetime.beginUse(a)) { KrunchVoxelLifetime.skipped("sparse"); return; }
        try { applySparseVoxelChunkUpdate(a, r, b, n); }
        finally { KrunchVoxelLifetime.endUse(a); }
    }
    @Redirect(method = "bakeChunk", at = @At(value = "INVOKE",
        target = "Lorg/valkyrienskies/physics_api_krunch/voxel/KrunchVoxelChunk16;bakeVoxel16Chunk(JJ)V"), remap = false)
    private void radar$bake(long a, long r) {
        if (!KrunchVoxelLifetime.beginUse(a)) { KrunchVoxelLifetime.skipped("bake"); return; }
        try { bakeVoxel16Chunk(a, r); }
        finally { KrunchVoxelLifetime.endUse(a); }
    }
}
