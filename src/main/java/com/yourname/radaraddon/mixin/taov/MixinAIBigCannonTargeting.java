package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.cannon_control.big_cannon.AIBigCannonControllerBlockEntity;
import com.verr1.taov.util.VariableTicker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = AIBigCannonControllerBlockEntity.class, remap = false)
public abstract class MixinAIBigCannonTargeting {

    @Unique
    private static boolean radar$resolved;
    @Unique
    private static Method radar$active;
    @Unique
    private static Method radar$shouldOverride;
    @Unique
    private static Method radar$levelOf;
    @Unique
    private static Method radar$shipWorldPosShip;
    @Unique
    private static Method radar$shipWorldPosId;
    @Unique
    private static Method radar$acquireRange;
    @Unique
    private static Method radar$collectPlayers;
    @Unique
    private static Method radar$collectShips;
    @Unique
    private static Method radar$filterPlayers;
    @Unique
    private static Method radar$filterShips;
    @Unique
    private static Method radar$clearIfForbidden;
    @Unique
    private static Method radar$gasAim;

    @Inject(method = "getTargetablePlayers", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$arenaPlayers(CallbackInfoReturnable<List<?>> cir) {
        if (!radar$active()) return;
        long self = invokeShipId();
        Object ship = shipOn();
        ServerLevel level = radar$levelOf(this);
        Vec3 from = ship != null ? radar$shipWorldPos(ship) : radar$shipWorldPos(level, self);
        if (!radar$shouldOverride(self, ship)) {
            cir.setReturnValue(Collections.emptyList());
            return;
        }
        cir.setReturnValue(radar$collectPlayers(level, self, ship, from));
    }

    @Inject(method = "getTargetableShips", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$arenaShips(CallbackInfoReturnable<List<?>> cir) {
        if (!radar$active()) return;
        long self = invokeShipId();
        Object ship = shipOn();
        ServerLevel level = radar$levelOf(this);
        Vec3 from = ship != null ? radar$shipWorldPos(ship) : radar$shipWorldPos(level, self);
        if (!radar$shouldOverride(self, ship)) {
            cir.setReturnValue(Collections.emptyList());
            return;
        }
        cir.setReturnValue(radar$collectShips(level, self, ship, from));
    }

    @Inject(method = "getTargetablePlayers", at = @At("RETURN"), cancellable = true, remap = false)
    private void radar$filterPlayers(CallbackInfoReturnable<List<?>> cir) {
        if (!radar$active()) return;
        List<?> src = cir.getReturnValue();
        List<Object> copy = src == null ? new ArrayList<>() : new ArrayList<>(src);
        radar$filterPlayers(invokeShipId(), shipOn(), copy);
        cir.setReturnValue(copy);
    }

    @Inject(method = "getTargetableShips", at = @At("RETURN"), cancellable = true, remap = false)
    private void radar$filterShips(CallbackInfoReturnable<List<?>> cir) {
        if (!radar$active()) return;
        List<?> src = cir.getReturnValue();
        List<Object> copy = src == null ? new ArrayList<>() : new ArrayList<>(src);
        radar$filterShips(invokeShipId(), shipOn(), copy);
        cir.setReturnValue(copy);
    }

    @Inject(method = "validateTarget", at = @At("RETURN"), remap = false)
    private void radar$clearAllyTarget(CallbackInfo ci) {
        if (!radar$active()) return;
        try {
            Object selected = this.getClass().getMethod("getAITarget").invoke(this);
            radar$clearIfForbidden(selected, invokeShipId(), shipOn());
        } catch (Throwable ignored) {}
    }

    @Inject(method = "searchForTarget", at = @At("RETURN"), remap = false)
    private void radar$afterSearch(CallbackInfoReturnable<Boolean> cir) {
        if (!radar$active()) return;
        try {
            Object selected = this.getClass().getMethod("getAITarget").invoke(this);
            radar$clearIfForbidden(selected, invokeShipId(), shipOn());
        } catch (Throwable ignored) {}
    }

    @Inject(method = "scheduleAim", at = @At("RETURN"), remap = false)
    private void radar$gasAim(VariableTicker.TickCallback callback, CallbackInfo ci) {
        try {
            radar$resolve();
            if (radar$gasAim != null) radar$gasAim.invoke(null, this, invokeShipId());
        } catch (Throwable ignored) {}
    }

    private long invokeShipId() {
        try {
            Object id = this.getClass().getMethod("getShipOrGroundID").invoke(this);
            return id instanceof Number n ? n.longValue() : -1L;
        } catch (Throwable t) {
            return -1L;
        }
    }

    private Object shipOn() {
        try {
            return this.getClass().getMethod("getShipOn").invoke(this);
        } catch (Throwable t) {
            return null;
        }
    }

    @Unique
    private static boolean radar$active() {
        try {
            radar$resolve();
            return radar$active != null && Boolean.TRUE.equals(radar$active.invoke(null));
        } catch (Throwable t) {
            return false;
        }
    }

    @Unique
    private static boolean radar$shouldOverride(long self, Object ship) {
        try {
            return radar$shouldOverride != null && Boolean.TRUE.equals(radar$shouldOverride.invoke(null, self, ship));
        } catch (Throwable t) {
            return false;
        }
    }

    @Unique
    private static ServerLevel radar$levelOf(Object be) {
        try {
            Object v = radar$levelOf == null ? null : radar$levelOf.invoke(null, be);
            return v instanceof ServerLevel sl ? sl : null;
        } catch (Throwable t) {
            return null;
        }
    }

    @Unique
    private static Vec3 radar$shipWorldPos(Object ship) {
        try {
            Object v = radar$shipWorldPosShip == null ? null : radar$shipWorldPosShip.invoke(null, ship);
            return v instanceof Vec3 vec ? vec : null;
        } catch (Throwable t) {
            return null;
        }
    }

    @Unique
    private static Vec3 radar$shipWorldPos(ServerLevel level, long id) {
        try {
            Object v = radar$shipWorldPosId == null ? null : radar$shipWorldPosId.invoke(null, level, id);
            return v instanceof Vec3 vec ? vec : null;
        } catch (Throwable t) {
            return null;
        }
    }

    @Unique
    @SuppressWarnings("unchecked")
    private static List<?> radar$collectPlayers(ServerLevel level, long self, Object ship, Vec3 from) {
        try {
            double range = radar$acquireRange == null ? 0.0 : ((Number) radar$acquireRange.invoke(null)).doubleValue();
            Object v = radar$collectPlayers.invoke(null, level, self, ship, from, range);
            return v instanceof List<?> list ? list : Collections.emptyList();
        } catch (Throwable t) {
            return Collections.emptyList();
        }
    }

    @Unique
    @SuppressWarnings("unchecked")
    private static List<?> radar$collectShips(ServerLevel level, long self, Object ship, Vec3 from) {
        try {
            double range = radar$acquireRange == null ? 0.0 : ((Number) radar$acquireRange.invoke(null)).doubleValue();
            Object v = radar$collectShips.invoke(null, level, self, ship, from, range);
            return v instanceof List<?> list ? list : Collections.emptyList();
        } catch (Throwable t) {
            return Collections.emptyList();
        }
    }

    @Unique
    private static void radar$filterPlayers(long self, Object ship, List<Object> copy) {
        try {
            if (radar$filterPlayers != null) radar$filterPlayers.invoke(null, self, ship, copy);
        } catch (Throwable ignored) {}
    }

    @Unique
    private static void radar$filterShips(long self, Object ship, List<Object> copy) {
        try {
            if (radar$filterShips != null) radar$filterShips.invoke(null, self, ship, copy);
        } catch (Throwable ignored) {}
    }

    @Unique
    private static void radar$clearIfForbidden(Object selected, long self, Object ship) {
        try {
            if (radar$clearIfForbidden != null) radar$clearIfForbidden.invoke(null, selected, self, ship);
        } catch (Throwable ignored) {}
    }

    @Unique
    private static void radar$resolve() {
        if (radar$resolved) return;
        radar$resolved = true;
        try {
            ClassLoader cl = radar$cl();
            Class<?> reg = Class.forName("com.yourname.radaraddon.arena.ArenaTeamRegistry", true, cl);
            radar$active = reg.getMethod("isActive");
            Class<?> tgt = Class.forName("com.yourname.radaraddon.arena.ArenaAiTargeting", true, cl);
            radar$shouldOverride = tgt.getMethod("shouldOverride", long.class, Object.class);
            radar$levelOf = tgt.getMethod("levelOf", Object.class);
            radar$shipWorldPosShip = tgt.getMethod("shipWorldPos", Object.class);
            radar$shipWorldPosId = tgt.getMethod("shipWorldPos", ServerLevel.class, long.class);
            radar$acquireRange = tgt.getMethod("acquireRange");
            radar$collectPlayers = tgt.getMethod("collectEnemyPlayers", ServerLevel.class, long.class, Object.class, Vec3.class, double.class);
            radar$collectShips = tgt.getMethod("collectEnemyShips", ServerLevel.class, long.class, Object.class, Vec3.class, double.class);
            Class<?> ff = Class.forName("com.yourname.radaraddon.arena.ArenaFriendlyFire", true, cl);
            radar$filterPlayers = ff.getMethod("filterPlayers", long.class, Object.class, List.class);
            radar$filterShips = ff.getMethod("filterShips", long.class, Object.class, List.class);
            radar$clearIfForbidden = ff.getMethod("clearIfForbidden", Object.class, long.class, Object.class);
            Class<?> gas = Class.forName("com.yourname.radaraddon.munitions.AiGasBlind", true, cl);
            radar$gasAim = gas.getMethod("perturbCannonAim", Object.class, long.class);
        } catch (Throwable ignored) {}
    }

    @Unique
    private static ClassLoader radar$cl() {
        try {
            Object inst = net.minecraftforge.fml.ModList.get()
                    .getModContainerById("radaraddon")
                    .map(net.minecraftforge.fml.ModContainer::getMod)
                    .orElse(null);
            if (inst != null) {
                return inst.getClass().getClassLoader();
            }
        } catch (Throwable ignored) {}
        return Thread.currentThread().getContextClassLoader();
    }
}
