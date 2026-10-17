package com.yourname.radaraddon.mixin.vs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.core.api.ships.Ship;

/**
 * VS 2.3 {@code QueryableShipDataImpl.remove(id)} 在船已不在表里时抛
 * {@code IllegalArgumentException}。beta.10 内调用方（服务端 deleteShip/teleportShip、
 * 客户端 removeShip）都丢弃返回值或自带 catch，改返回 null 不会让它们走错分支；
 * 服务端第二次 deleteShip 只在 {@code allShips.remove} 处抛，不会重复进 deletedShipObjects。
 * 与 Krunch 原生崩溃的关系未证实。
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
