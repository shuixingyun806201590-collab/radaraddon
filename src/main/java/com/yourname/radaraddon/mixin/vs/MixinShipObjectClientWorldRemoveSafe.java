package com.yourname.radaraddon.mixin.vs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;

/**
 * VS 2.3 {@code ShipObjectClientWorld.removeShip} 在 {@code _loadedShips.remove(id)}
 * 得到 null 后仍构造 {@code ShipUnloadEventClient}（Kotlin 非空）。
 * 原方法只做 {@code _loadedShips.remove} + 发事件（整段 try/catch 打栈），船不在表里时
 * 跳过与原行为等价，只是不再刷 NPE 堆栈（beta.10 字节码已核）。与 Krunch 原生崩溃的关系未证实。
 */
@Mixin(targets = "org.valkyrienskies.core.impl.game.ships.ShipObjectClientWorld", remap = false)
public abstract class MixinShipObjectClientWorldRemoveSafe {

    @Inject(
            method = "removeShip(J)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void radar$skipMissingClientShip(long id, CallbackInfo ci) {
        try {
            Field field = this.getClass().getDeclaredField("_loadedShips");
            field.setAccessible(true);
            Object loaded = field.get(this);
            if (loaded == null) {
                ci.cancel();
                return;
            }
            Object ship = loaded.getClass().getMethod("getById", long.class).invoke(loaded, id);
            if (ship == null) {
                ci.cancel();
            }
        } catch (NoSuchFieldException inherited) {
            try {
                Field field = this.getClass().getSuperclass().getDeclaredField("_loadedShips");
                field.setAccessible(true);
                Object loaded = field.get(this);
                if (loaded == null || loaded.getClass().getMethod("getById", long.class).invoke(loaded, id) == null) {
                    ci.cancel();
                }
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
    }
}
