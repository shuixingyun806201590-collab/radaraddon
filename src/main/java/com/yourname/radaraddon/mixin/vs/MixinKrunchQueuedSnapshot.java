package com.yourname.radaraddon.mixin.vs;

import java.util.concurrent.atomic.AtomicReference;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.valkyrienskies.physics_api.VoxelShapeReference;
import org.valkyrienskies.physics_api.voxel.UnsafeVoxelChunk16Reference;
import org.valkyrienskies.physics_api.voxel.VoxelChunk16;

/** VS 2.3 beta.10: capture on the physics owner thread, before submitting the bake job. */
@Mixin(targets = "org.valkyrienskies.core.impl.shadow.Aq", remap = false)
public abstract class MixinKrunchQueuedSnapshot {
    // All four ship/terrain update paths in b(Aj). Do not silently leave a borrowed-pointer path.
    @Redirect(method = "b(Lorg/valkyrienskies/core/impl/shadow/Aj;)V",
        at = @At(value = "INVOKE", target = "Lorg/valkyrienskies/physics_api/VoxelShapeReference;getUnsafeVoxelChunk16Reference(III)Lorg/valkyrienskies/physics_api/voxel/UnsafeVoxelChunk16Reference;"),
        require = 4, allow = 4, remap = false)
    private UnsafeVoxelChunk16Reference radar$captureBeforeQueue(VoxelShapeReference shape, int x, int y, int z) {
        // Native shape deletion/replacement can bypass KrunchVoxelChunk16.close entirely.
        // An address claim therefore cannot protect a pointer borrowed from that shape.
        VoxelChunk16 snapshot = shape.copyVoxel16Chunk(x, y, z);
        if (snapshot == null) return null; // Preserve VS's missing-chunk/new-empty-chunk branch.
        AtomicReference<VoxelChunk16> owned = new AtomicReference<>(snapshot);
        // The two Aq worker functions consume their reference once. Transfer, do not copy again.
        // If submission is cancelled, the captured chunk retains VS's existing finalizer cleanup.
        return () -> {
            VoxelChunk16 result = owned.getAndSet(null);
            if (result == null) throw new IllegalStateException("Voxel snapshot already consumed");
            return result;
        };
    }
}
