package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.ai_air.TaovAirTargeter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = TaovAirTargeter.class, remap = false)
public abstract class MixinTaovAirTargeter {

    @Unique
    private static boolean radar$resolved;
    @Unique private static Method radar$campaignTargets;
    @Unique private static final java.util.Set<String> radar$bridgeWarned=java.util.concurrent.ConcurrentHashMap.newKeySet();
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
    private static Method radar$shipId;
    @Unique
    private static Method radar$playersOn;

    @Inject(method = "getTargetableShips", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$arenaShips(CallbackInfoReturnable<List<?>> cir) {
        List<?> campaign=radar$campaign(false);if(campaign!=null){cir.setReturnValue(campaign);return;}
        if (!radar$active()) return;
        long self = selfShipId();
        Object ship = selfShip();
        Object be = delegate();
        ServerLevel level = radar$levelOf(be);
        Vec3 from = ship != null ? radar$shipWorldPos(ship) : radar$shipWorldPos(level, self);
        if (!radar$shouldOverride(self, ship)) {
            cir.setReturnValue(Collections.emptyList());
            return;
        }
        cir.setReturnValue(radar$collectShips(level, self, ship, from));
    }

    @Inject(method = "getTargetablePlayers", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$arenaPlayers(CallbackInfoReturnable<List<?>> cir) {
        List<?> campaign=radar$campaign(true);if(campaign!=null){cir.setReturnValue(campaign);return;}
        // Off by default (10-12: VS ships only); /radar_ai target_players on lets TAOV pick players again (AiPlayerTargeting, fix #8).
        if (radar$playersAllowed()) return;
        cir.setReturnValue(Collections.emptyList());
    }

    @Unique
    private static boolean radar$playersAllowed() {
        radar$resolve();
        try {
            return radar$playersOn != null && Boolean.TRUE.equals(radar$playersOn.invoke(null));
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Inject(method = "getTargetableShips", at = @At("RETURN"), cancellable = true, remap = false)
    private void radar$filterShips(CallbackInfoReturnable<List<?>> cir) {
        if(radar$campaign(false)!=null)return;
        if (!radar$active()) return;
        List<?> src = cir.getReturnValue();
        List<Object> copy = src == null ? new ArrayList<>() : new ArrayList<>(src);
        radar$filterShips(selfShipId(), selfShip(), copy);
        cir.setReturnValue(copy);
    }

    @Inject(method = "getTargetablePlayers", at = @At("RETURN"), cancellable = true, remap = false)
    private void radar$filterPlayers(CallbackInfoReturnable<List<?>> cir) {
        if(radar$campaign(true)!=null)return;
        if (!radar$active()) return;
        List<?> src = cir.getReturnValue();
        List<Object> copy = src == null ? new ArrayList<>() : new ArrayList<>(src);
        radar$filterPlayers(selfShipId(), selfShip(), copy);
        cir.setReturnValue(copy);
    }

    @Unique private List<?> radar$campaign(boolean players){
        radar$resolve();if(radar$campaignTargets==null)return null;
        Object be=delegate();ServerLevel level=be instanceof net.minecraft.world.level.block.entity.BlockEntity b&&b.getLevel() instanceof ServerLevel sl?sl:radar$levelOf(be); // not via the arena helper (an arena class failing used to null this)
        try{return (List<?>)radar$campaignTargets.invoke(null,level,selfShipId(),players);}
        catch(Throwable ex){
            // Never crash a TAOV block-entity tick. A failure inside the bridge (method found, threw) fails closed: a campaign hull withholds fire
            // rather than falling back to native targeting (which could pick a person on foot). Logged once per exception type.
            String kind=(ex instanceof java.lang.reflect.InvocationTargetException ite&&ite.getCause()!=null?ite.getCause():ex).getClass().getName();
            if(radar$bridgeWarned.add(kind))org.slf4j.LoggerFactory.getLogger("radaraddon").error("Campaign native targeting bridge failed ({})",kind,ex);
            return ex instanceof java.lang.reflect.InvocationTargetException?java.util.Collections.emptyList():null;}
    }

    private Object delegate() {
        try {
            Field f = this.getClass().getDeclaredField("delegate");
            f.setAccessible(true);
            return f.get(this);
        } catch (Throwable t) {
            return null;
        }
    }

    private Object selfShip() {
        try {
            Object be = delegate();
            if (be == null) return null;
            return be.getClass().getMethod("getShipOn").invoke(be);
        } catch (Throwable t) {
            return null;
        }
    }

    private long selfShipId() {
        try {
            radar$resolve();
            if (radar$shipId == null) return -1L;
            Object v = radar$shipId.invoke(null, selfShip());
            return v instanceof Number n ? n.longValue() : -1L;
        } catch (Throwable t) {
            return -1L;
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
    private static void radar$resolve() {
        if (radar$resolved) return;
        radar$resolved = true;
        // Campaign bridge and ship id resolve on their own: an arena class failing below used to leave selfShipId at -1 and silently bypass campaign targeting.
        try {
            ClassLoader cl0 = radar$cl();
            radar$campaignTargets=Class.forName("com.yourname.radaraddon.campaign.CampaignBodies",true,cl0).getMethod("nativeTargets",ServerLevel.class,long.class,boolean.class);
            radar$shipId = Class.forName("com.yourname.radaraddon.arena.ArenaFriendlyFire", true, cl0).getMethod("shipId", Object.class);
        } catch (Throwable ignored) {}
        try {
            radar$playersOn = Class.forName("com.yourname.radaraddon.ai.AiPlayerTargeting", true, radar$cl()).getMethod("enabled");
        } catch (Throwable ignored) {}
        try {
            ClassLoader cl = radar$cl();
            radar$campaignTargets=Class.forName("com.yourname.radaraddon.campaign.CampaignBodies",true,cl).getMethod("nativeTargets",ServerLevel.class,long.class,boolean.class);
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
            radar$shipId = ff.getMethod("shipId", Object.class);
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
