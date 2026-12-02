package com.yourname.radaraddon.mixin.dh;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Copy CPU coverage before upload; publish it with the exact uploaded buffer. */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.dataObjects.render.bufferBuilding.LodBufferContainer", remap = false)
abstract class MixinDhOpaqueFootprint {
    @Unique public volatile Object radaraddon$farMeshOpaqueFootprint;
    @Unique private volatile Object radaraddon$pendingLegacyFootprint;
    @Unique private static final ThreadLocal<Object[]> radaraddon$pendingFootprint = new ThreadLocal<>();
    @Unique private static volatile Method radaraddon$readFootprint;
    @Unique private static volatile boolean radaraddon$footprintFailed;

    @Inject(method = "tryMakeAndUploadBuffersAsync(JLcom/seibel/distanthorizons/core/level/IDhClientLevel;Ljava/util/ArrayList;Ljava/util/ArrayList;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"), require = 0, remap = false)
    private static void radaraddon$beforeUpload(long pos, @Coerce Object level, ArrayList<ByteBuffer> opaque,
            ArrayList<ByteBuffer> transparent, CallbackInfoReturnable<CompletableFuture<?>> cir) {
        radaraddon$pendingFootprint.remove();
        if (radaraddon$footprintFailed) return;
        try {
            radaraddon$initFootprint();
            radaraddon$pendingFootprint.set(new Object[] {pos, radaraddon$readFootprint.invoke(null, pos, opaque)});
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            radaraddon$failFootprint(ex);
        }
    }

    // DH 3.2 constructs its fresh container synchronously inside the upload entry,
    // before queuing any GPU task. Attach only that entry's matching position.
    // buffersUploaded remains false until DH itself finishes the actual upload.
    @Inject(method = "<init>(JLcom/seibel/distanthorizons/core/pos/blockPos/DhBlockPos;)V",
            at = @At("RETURN"), require = 0, remap = false)
    private void radaraddon$attachNewContainer(long pos, @Coerce Object minCorner, CallbackInfo ci) {
        Object[] pending = radaraddon$pendingFootprint.get();
        if (pending != null && ((Long) pending[0]).longValue() == pos)
            radaraddon$farMeshOpaqueFootprint = pending[1];
    }

    // DH 2.4.5b builds both CPU lists synchronously before queuing upload. The
    // first ArrayList STORE is the opaque list; capture before any GPU task can
    // complete and free its native bytes. The list is returned unmodified.
    @ModifyVariable(method = "makeAndUploadBuffersAsync(Lcom/seibel/distanthorizons/core/dataObjects/render/bufferBuilding/LodQuadBuilder;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("STORE"), ordinal = 0, require = 0, remap = false)
    private ArrayList<ByteBuffer> radaraddon$readLegacyOpaque(ArrayList<ByteBuffer> opaque) {
        // A reused container must never carry its preceding upload's ownership.
        radaraddon$farMeshOpaqueFootprint = null;
        radaraddon$pendingLegacyFootprint = null;
        if (radaraddon$footprintFailed) return opaque;
        try {
            radaraddon$initFootprint();
            long pos = getClass().getField("pos").getLong(this);
            radaraddon$pendingLegacyFootprint = radaraddon$readFootprint.invoke(null, pos, opaque);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            radaraddon$failFootprint(ex);
        }
        return opaque;
    }

    // DH 2.4.5's upload lambda sets buffersUploaded=true immediately before
    // completing its original future. Preserve that future and its cancellation
    // behavior, while making the matching mask visible before publication.
    @Inject(method = "lambda$makeAndUploadBuffersAsync$0(Ljava/util/ArrayList;Ljava/util/ArrayList;)V",
            at = @At(value = "FIELD", target = "Lcom/seibel/distanthorizons/core/dataObjects/render/bufferBuilding/LodBufferContainer;buffersUploaded:Z",
                    opcode = 181, shift = At.Shift.AFTER), require = 0, remap = false)
    private void radaraddon$afterLegacyUpload(ArrayList<ByteBuffer> opaque, ArrayList<ByteBuffer> transparent, CallbackInfo ci) {
        radaraddon$farMeshOpaqueFootprint = radaraddon$pendingLegacyFootprint;
        radaraddon$pendingLegacyFootprint = null;
    }

    @Unique private static void radaraddon$initFootprint() throws ReflectiveOperationException {
        if (radaraddon$readFootprint != null) return;
        Class<?> bridge = Class.forName("com.yourname.radaraddon.dhground.client.DhGroundDhFootprint");
        radaraddon$readFootprint = bridge.getMethod("capture", long.class, Object.class);
    }

    @Inject(method = "tryMakeAndUploadBuffersAsync(JLcom/seibel/distanthorizons/core/level/IDhClientLevel;Ljava/util/ArrayList;Ljava/util/ArrayList;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("RETURN"), require = 0, remap = false)
    private static void radaraddon$afterUpload(long pos, @Coerce Object level, ArrayList<ByteBuffer> opaque,
            ArrayList<ByteBuffer> transparent, CallbackInfoReturnable<CompletableFuture<?>> cir) {
        radaraddon$pendingFootprint.remove();
    }

    @Unique private static void radaraddon$failFootprint(Throwable ex) {
        if (!radaraddon$footprintFailed) {
            radaraddon$footprintFailed = true;
            System.err.println("[RadarAddon] DH opaque footprint bridge unavailable: " + ex);
            ex.printStackTrace(System.err);
        }
    }
}
