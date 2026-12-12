package com.yourname.radaraddon.mixin.dh;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL44;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** DH 2.4.5b creates and binds a new VBO before storage upload, then deletes it unused.
 * Only reuse the first unallocated name. Immutable stores still need replacement on reupload. */
@Pseudo
@Mixin(targets="com.seibel.distanthorizons.core.render.glObject.buffer.GLBuffer", remap=false)
abstract class MixinDhFreshStorage {
    @Shadow protected int id;
    @Shadow protected int size;
    @Shadow protected boolean bufferStorage;
    @Shadow protected boolean isMapped;
    @Shadow public abstract int getBufferBindingTarget();
    @Shadow public abstract void bind();
    @Unique private static boolean radaraddon$loggedStorage;
    @Unique private int radaraddon$freshId;

    @Inject(method="<init>(Z)V", at=@At("RETURN"), require=1, remap=false)
    private void radaraddon$created(boolean storage, CallbackInfo ci) {
        if (storage && getClass().getName().equals(
                "com.seibel.distanthorizons.core.render.glObject.buffer.GLVertexBuffer"))
            radaraddon$freshId = id;
    }

    @Inject(method="destroyAsync()V", at=@At("HEAD"), require=1, remap=false)
    private void radaraddon$discard(CallbackInfo ci) {
        radaraddon$freshId = 0;
    }

    @Inject(method="mapBuffer", at=@At("HEAD"), require=1, remap=false)
    private void radaraddon$mapping(CallbackInfoReturnable<ByteBuffer> ci) {
        radaraddon$freshId = 0;
    }

    @Inject(method="uploadBufferStorage(Ljava/nio/ByteBuffer;I)V", at=@At("HEAD"),
            cancellable=true, require=1, remap=false)
    private void radaraddon$firstStorage(ByteBuffer data, int usage, CallbackInfo ci) {
        int fresh = radaraddon$freshId;
        radaraddon$freshId = 0;
        if (fresh == 0 || fresh != id || !bufferStorage || isMapped || size != 0 || !data.hasRemaining()) return;
        int bytes = data.remaining();
        bind();
        GL44.glBufferStorage(getBufferBindingTarget(), data, 0);
        size = bytes;
        if (!radaraddon$loggedStorage) {
            radaraddon$loggedStorage = true;
            System.out.println("[RadarAddon] DH fresh storage uploaded bytes=" + bytes);
        }
        ci.cancel();
    }
}
