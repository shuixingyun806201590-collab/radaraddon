package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.unstable.management.AIPool;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * TAOV AI 删船掉落物：
 * <p>
 * 「质量过低自毁」里作者在 {@code discard} <b>之前</b>清了一圈 ItemEntity，
 * 但真正掉 Create/火控块的是 {@code executeLater(discard, 120)} —— 清理已经结束。
 * {@code scheduleCrash} 还会再排一次 discard。作者说「清过了所以没问题」，服务器仍掉，就是这个时序 bug。
 * <p>
 * 这里在 {@link AIPool#discard} 全程禁动能拆块掉落，立刻清新出现的物品，
 * 并用 discard 当下的战场 AABB 再延迟清几轮（盖住晚进世界的掉落）。
 * <p>
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = AIPool.class, remap = false)
public abstract class MixinAIPoolDiscardNoDrops {

    @Unique
    private static final ThreadLocal<AABB> RADAR$COMBAT_BOX = new ThreadLocal<>();
    @Unique
    private static final ThreadLocal<Set<UUID>> RADAR$COMBAT_KEEP = new ThreadLocal<>();
    @Unique
    private static final ThreadLocal<ServerLevel> RADAR$LEVEL = new ThreadLocal<>();

    @Unique
    private static boolean radar$resolved;
    @Unique
    private static Method radar$massClear;
    @Unique
    private static Method radar$guardBegin;
    @Unique
    private static Method radar$guardEnd;
    @Unique
    private static Method radar$shipAabb;
    @Unique
    private static Method radar$snapshot;
    @Unique
    private static Method radar$removeNew;
    @Unique
    private static Method radar$schedule;
    @Unique
    private static Method radar$wreck;
    @Unique
    private static double radar$combatInflate = 48.0;
    @Unique
    private static double radar$yardInflate = 16.0;

    @Inject(method = "discard", at = @At("HEAD"), remap = false)
    private void radaraddon$beginNoDrops(long id, CallbackInfo ci) {
        radar$massClear(id);
        radar$guardBegin();
        RADAR$COMBAT_BOX.remove();
        RADAR$COMBAT_KEEP.remove();
        RADAR$LEVEL.remove();
        try {
            Object ship = radar$getShip(id);
            if (ship == null) return;
            ServerLevel level = radar$getLevel(id);
            if (level == null) return;
            radar$wreck(ship, level);
            AABB box = radar$shipAabb(ship);
            if (box == null) return;
            AABB combat = box.inflate(radar$combatInflate());
            RADAR$LEVEL.set(level);
            RADAR$COMBAT_BOX.set(combat);
            RADAR$COMBAT_KEEP.set(radar$snapshot(level, combat));
        } catch (Exception ignored) {}
    }

    @Inject(method = "discard", at = @At("RETURN"), remap = false)
    private void radaraddon$endNoDrops(long id, CallbackInfo ci) {
        try {
            ServerLevel level = RADAR$LEVEL.get();
            AABB combat = RADAR$COMBAT_BOX.get();
            Set<UUID> combatKeep = RADAR$COMBAT_KEEP.get();
            if (level != null && combat != null) {
                radar$removeNew(level, combat, combatKeep);
            }

            AABB yardBox = null;
            Set<UUID> yardKeep = Set.of();
            try {
                Object ship = radar$getShip(id);
                ServerLevel lvl = radar$getLevel(id);
                if (ship != null && lvl != null) {
                    AABB after = radar$shipAabb(ship);
                    if (after != null) {
                        yardBox = after.inflate(radar$yardInflate());
                        radar$removeNew(lvl, yardBox, Set.of());
                        yardKeep = radar$snapshot(lvl, yardBox);
                    }
                }
            } catch (Exception ignored) {}

            if (level != null && combat != null) {
                radar$schedule(level, combat, combatKeep, yardBox, yardKeep);
            }
        } finally {
            RADAR$COMBAT_BOX.remove();
            RADAR$COMBAT_KEEP.remove();
            RADAR$LEVEL.remove();
            radar$guardEnd();
        }
    }

    @Unique
    private Object radar$getShip(long id) {
        try {
            Method m = AIPool.class.getDeclaredMethod("getShipOf", long.class);
            m.setAccessible(true);
            Object r = m.invoke(this, id);
            if (r instanceof Optional<?> opt) {
                return opt.orElse(null);
            }
        } catch (Exception ignored) {}
        return null;
    }

    @Unique
    private ServerLevel radar$getLevel(long id) {
        try {
            Method m = AIPool.class.getDeclaredMethod("getLevelOf", long.class);
            m.setAccessible(true);
            Object r = m.invoke(this, id);
            if (r instanceof Optional<?> opt) {
                Object v = opt.orElse(null);
                if (v instanceof ServerLevel sl) return sl;
            }
        } catch (Exception ignored) {}
        return null;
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

    @Unique
    private static void radar$resolve() {
        if (radar$resolved) return;
        radar$resolved = true;
        try {
            ClassLoader cl = radar$cl();
            Class<?> mass = Class.forName("com.yourname.radaraddon.munitions.AiCombatMass", true, cl);
            radar$massClear = mass.getMethod("clear", long.class);
            Class<?> guard = Class.forName("com.yourname.radaraddon.shipyard.ShipYardCaptureGuard", true, cl);
            radar$guardBegin = guard.getMethod("begin");
            radar$guardEnd = guard.getMethod("end");
            Class<?> vs = Class.forName("com.yourname.radaraddon.vs2.VS2ReflectionHelper", true, cl);
            radar$shipAabb = vs.getMethod("getShipAABB", Object.class);
            Class<?> cleanup = Class.forName("com.yourname.radaraddon.shipyard.AiDiscardDropCleanup", true, cl);
            radar$snapshot = cleanup.getMethod("snapshotItems", ServerLevel.class, AABB.class);
            radar$removeNew = cleanup.getMethod("removeNewItems", ServerLevel.class, AABB.class, Set.class);
            radar$schedule = cleanup.getMethod("scheduleDelayed",
                    ServerLevel.class, AABB.class, Set.class, AABB.class, Set.class);
            Field combat = cleanup.getField("COMBAT_INFLATE");
            Field yard = cleanup.getField("YARD_INFLATE");
            radar$combatInflate = combat.getDouble(null);
            radar$yardInflate = yard.getDouble(null);
            Class<?> wreck = Class.forName("com.yourname.radaraddon.wreck.AiWreckOps", true, cl);
            radar$wreck = wreck.getMethod("capture", Object.class, ServerLevel.class);
        } catch (Throwable ignored) {}
    }

    @Unique
    private static void radar$massClear(long id) {
        try {
            radar$resolve();
            if (radar$massClear != null) radar$massClear.invoke(null, id);
        } catch (Throwable ignored) {}
    }

    @Unique
    private static void radar$guardBegin() {
        try {
            radar$resolve();
            if (radar$guardBegin != null) radar$guardBegin.invoke(null);
        } catch (Throwable ignored) {}
    }

    @Unique
    private static void radar$guardEnd() {
        try {
            radar$resolve();
            if (radar$guardEnd != null) radar$guardEnd.invoke(null);
        } catch (Throwable ignored) {}
    }

    @Unique
    private static AABB radar$shipAabb(Object ship) {
        try {
            radar$resolve();
            if (radar$shipAabb == null) return null;
            Object v = radar$shipAabb.invoke(null, ship);
            return v instanceof AABB box ? box : null;
        } catch (Throwable t) {
            return null;
        }
    }

    @Unique
    private static double radar$combatInflate() {
        radar$resolve();
        return radar$combatInflate;
    }

    @Unique
    private static double radar$yardInflate() {
        radar$resolve();
        return radar$yardInflate;
    }

    @SuppressWarnings("unchecked")
    @Unique
    private static Set<UUID> radar$snapshot(ServerLevel level, AABB box) {
        try {
            radar$resolve();
            if (radar$snapshot == null) return Set.of();
            Object v = radar$snapshot.invoke(null, level, box);
            return v instanceof Set<?> s ? (Set<UUID>) s : Set.of();
        } catch (Throwable t) {
            return Set.of();
        }
    }

    @Unique
    private static void radar$removeNew(ServerLevel level, AABB box, Set<UUID> keep) {
        try {
            radar$resolve();
            if (radar$removeNew != null) radar$removeNew.invoke(null, level, box, keep);
        } catch (Throwable ignored) {}
    }

    @Unique
    private static void radar$wreck(Object ship, ServerLevel level) {
        try {
            radar$resolve();
            if (radar$wreck != null) radar$wreck.invoke(null, ship, level);
        } catch (Throwable ignored) {}
    }

    @Unique
    private static void radar$schedule(ServerLevel level, AABB combat, Set<UUID> combatKeep,
                                       AABB yard, Set<UUID> yardKeep) {
        try {
            radar$resolve();
            if (radar$schedule != null) {
                radar$schedule.invoke(null, level, combat, combatKeep, yard, yardKeep);
            }
        } catch (Throwable ignored) {}
    }
}
