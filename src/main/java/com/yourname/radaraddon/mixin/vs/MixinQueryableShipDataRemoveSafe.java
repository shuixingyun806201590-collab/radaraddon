package com.yourname.radaraddon.mixin.vs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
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
        Ship ship = getById(id);
        if (ship == null) {
            cir.setReturnValue(null);
            return;
        }
        if (ship instanceof org.valkyrienskies.core.api.ships.ServerShip)
            com.yourname.radaraddon.vs2.VsPhysics.beforeShipUnload(id);
        radar$traceRemoval(id);
    }

    /**
     * Diagnostic (user 10-22: fighters, campaign and TAOV-spawned alike, vanished ~5 s after spawning with no log line):
     * who removes a ship on the server. One line per removal with the first callers outside VS core, capped per session.
     */
    @Unique
    private static int radar$traced;

    @Unique
    private static void radar$traceRemoval(long id) {
        if (radar$traced >= 96 || !"Server thread".equals(Thread.currentThread().getName())) return;
        radar$traced++;
        StringBuilder b = new StringBuilder();
        int kept = 0;
        for (StackTraceElement f : Thread.currentThread().getStackTrace()) {
            String c = f.getClassName();
            if (c.startsWith("java.") || c.startsWith("jdk.") || c.startsWith("org.valkyrienskies.core")
                    || c.contains("MixinQueryableShipDataRemoveSafe") || c.contains("QueryableShipData")) continue;
            if (kept > 0) b.append(" < ");
            b.append(c.substring(c.lastIndexOf('.') + 1)).append('.').append(f.getMethodName()).append(':').append(f.getLineNumber());
            if (++kept >= 8) break;
        }
        org.slf4j.LoggerFactory.getLogger("radaraddon").info("[ship-remove] id={} by {}", id, b);
    }
}
