package com.yourname.radaraddon.mixin.vs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.core.api.ships.Ship;

/**
 * VS 2.3 {@code QueryableShipDataImpl.remove(id)} 在船已不在表里时抛
 * {@code IllegalArgumentException}。3v3 清场时客户端会收到重复删除包，
 * 异常打断 {@code TickableCoroutineDispatcher}，随后 Krunch
 * {@code copyVoxel16ChunkUnsafe} 复制已释放体素，未捕获 C++ 异常炸 JVM。
 */
@Mixin(targets = "org.valkyrienskies.core.impl.game.ships.QueryableShipDataImpl", remap = false)
public abstract class MixinQueryableShipDataRemoveSafe {

    @Shadow(remap = false)
    public abstract Ship getById(long id);

    @Inject(
            method = "remove(J)Lorg/valkyrienskies/core/api/ships/Ship;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void radar$skipMissingShip(long id, CallbackInfoReturnable<Ship> cir) {
        if (getById(id) == null) {
            cir.setReturnValue(null);
        }
    }
}
