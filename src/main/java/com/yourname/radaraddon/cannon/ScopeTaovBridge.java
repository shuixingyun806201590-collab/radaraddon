package com.yourname.radaraddon.cannon;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 炮镜 × TAOV 视线火控软桥：无 taov_core 时全部 no-op。
 */
public final class ScopeTaovBridge {

    public static final String TAOV_MOD = "taov_core";

    public record Claim(UUID player, BlockPos controller, BlockPos mount, String dimKey) {}

    static final Map<UUID, Claim> BY_PLAYER = new ConcurrentHashMap<>();
    static final Map<String, Claim> BY_CONTROLLER = new ConcurrentHashMap<>();

    private ScopeTaovBridge() {}

    public static boolean isPresent() {
        return ModList.get().isLoaded(TAOV_MOD);
    }

    static String controllerKey(String dim, BlockPos controller) {
        return dim + "|" + controller.asLong();
    }

    /** CREW-P3 (card review 8.2 H3): {@link #taovHold} results. */
    public static final int TAOV_FREE = 0, TAOV_AI = 1, TAOV_HELD = 2;
    private static volatile boolean taovHoldWarned;

    /**
     * CREW-P3 (card review 8.2 H3, TK-018 #6): does a TAOV cannon controller near this mount (shipyard level, loaded chunks only)
     * write it? An AI / auto controller linked to it → TAOV_AI; a player's controller linked and running, or a linked controller of
     * a kind not known here → TAOV_HELD; anything unreadable → TAOV_HELD (rather not lay a gun than lay it twice). No TAOV → FREE.
     */
    public static int taovHold(ServerLevel yard, BlockPos mount) {
        if (!isPresent() || yard == null || mount == null) return TAOV_FREE;
        try {
            return ScopeTaovBridgeInner.taovHold(yard, mount);
        } catch (Throwable t) {
            // code review r1 M3: keep off the gun, but say why once (a TAOV class / signature change would otherwise be silent)
            if (!taovHoldWarned) {
                taovHoldWarned = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[CREW-P3] TAOV cannon controller check failed - the crew keeps off every gun with a TAOV controller near it", t);
            }
            return TAOV_HELD;
        }
    }

    public static boolean tryClaim(ServerPlayer player, ServerLevel level, BlockPos mount) {
        if (!isPresent() || player == null || level == null || mount == null) return false;
        return ScopeTaovBridgeInner.tryClaim(player, level, mount);
    }

    public static void releasePlayer(UUID player) {
        if (player == null) return;
        Claim c = BY_PLAYER.remove(player);
        if (c != null) {
            BY_CONTROLLER.remove(controllerKey(c.dimKey(), c.controller()));
        }
    }

    public static void release(ServerLevel level, BlockPos mount, @Nullable UUID player) {
        if (player != null) {
            Claim c = BY_PLAYER.get(player);
            if (c != null && (mount == null || mount.equals(c.mount()))) {
                releasePlayer(player);
            }
            return;
        }
        if (level == null || mount == null) return;
        String dim = CannonScopeAttachments.dimKey(level);
        BY_PLAYER.entrySet().removeIf(e -> {
            Claim c = e.getValue();
            if (!dim.equals(c.dimKey()) || !mount.equals(c.mount())) return false;
            BY_CONTROLLER.remove(controllerKey(c.dimKey(), c.controller()));
            return true;
        });
    }

    @Nullable
    public static Claim claimForPlayer(UUID player) {
        return player == null ? null : BY_PLAYER.get(player);
    }

    public static boolean isControllerClaimed(Level level, BlockPos controllerPos) {
        if (level == null || controllerPos == null) return false;
        String k = controllerKey(CannonScopeAttachments.dimKey(level), controllerPos);
        return BY_CONTROLLER.containsKey(k) || LOAD_HOLD.containsKey(k);
    }

    @Nullable
    public static BlockPos claimedMountFor(Level level, BlockPos controllerPos) {
        if (level == null || controllerPos == null) return null;
        // LOADER-OPEN-1: held for a loading window - no mount is steered (the hold zeroes every linked mount, the scope's too)
        if (LOAD_HOLD.containsKey(controllerKey(CannonScopeAttachments.dimKey(level), controllerPos))) return null;
        Claim c = BY_CONTROLLER.get(controllerKey(CannonScopeAttachments.dimKey(level), controllerPos));
        return c == null ? null : c.mount();
    }

    // ---- LOADER-OPEN-1 (card 3.3 r2, ladder level 1): an open autoloader pauses the TAOV controllers laying its gun ----

    /** Controller key -> the autoloader guns holding it for a loading window; mount key -> the same (scope steering refused). */
    static final Map<String, java.util.Set<Object>> LOAD_HOLD = new ConcurrentHashMap<>();
    static final Map<String, java.util.Set<Object>> LOAD_MOUNTS = new ConcurrentHashMap<>();
    private static boolean loadWarned;

    /**
     * Holds every TAOV cannon controller linked to {@code mount} for {@code holder} (the existing scope hold: TAOV's
     * tickRotation is cancelled and the linked mounts' interface speeds zeroed by MixinCannonControllerScopeHold). Idempotent.
     * Returns the controllers held; 0: none linked / no TAOV; -1: the scan failed (WARN once; the caller writes last instead).
     */
    public static int pauseForLoad(ServerLevel yard, BlockPos mount, Object holder) {
        if (!isPresent() || yard == null || mount == null || holder == null) return 0;
        try {
            java.util.List<BlockPos> ctrls = ScopeTaovBridgeInner.linkedControllers(yard, mount);
            String dim = CannonScopeAttachments.dimKey(yard);
            for (BlockPos c : ctrls) LOAD_HOLD.computeIfAbsent(controllerKey(dim, c), k -> ConcurrentHashMap.newKeySet()).add(holder);
            if (!ctrls.isEmpty()) LOAD_MOUNTS.computeIfAbsent(controllerKey(dim, mount), k -> ConcurrentHashMap.newKeySet()).add(holder);
            return ctrls.size();
        } catch (Throwable t) {
            if (!loadWarned) {
                loadWarned = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[LOADER-OPEN-1] TAOV controller hold failed - the autoloader writes last instead", t);
            }
            return -1;
        }
    }

    /** Releases everything {@code holder} held (every exit path of a loading window calls it). */
    public static void resumeLoad(Object holder) {
        if (holder == null) return;
        for (Map<String, java.util.Set<Object>> m : java.util.List.of(LOAD_HOLD, LOAD_MOUNTS)) {
            m.values().forEach(s -> s.remove(holder));
            m.values().removeIf(java.util.Set::isEmpty);
        }
    }

    /** The mount is in an autoloader's loading window (its TAOV controllers held). */
    public static boolean loadHeld(Level level, BlockPos mount) {
        return level != null && mount != null && LOAD_MOUNTS.containsKey(controllerKey(CannonScopeAttachments.dimKey(level), mount));
    }

    public static boolean shouldSkipScheduleAim(Object ctrlBe) {
        if (!isPresent() || ctrlBe == null) return false;
        return ScopeTaovBridgeInner.shouldSkipScheduleAim(ctrlBe);
    }

    public static boolean applySteer(ServerPlayer player, ServerLevel level, BlockPos mount,
                                     double targetYaw, double targetPitch) {
        if (!isPresent()) return false;
        if (loadHeld(level, mount)) return false;                 // LOADER-OPEN-1: the player's laying does nothing in the window
        return ScopeTaovBridgeInner.applySteer(player, level, mount, targetYaw, targetPitch);
    }

    /**
     * 炮镜左键开火：仅打当前占用炮座（不齐射同链其它炮）。
     * @return true 已发出开火脉冲
     */
    public static boolean tryFire(ServerPlayer player, ServerLevel level, BlockPos mount) {
        if (!isPresent() || player == null || level == null || mount == null) return false;
        return ScopeTaovBridgeInner.tryFire(player, level, mount);
    }

    /** 读取炮座本地 yaw/pitch（CBC/TAOV 空间），失败返回 null。 */
    @Nullable
    public static float[] readMountAngles(Level level, BlockPos mount, float partialTick) {
        if (level == null || mount == null) return null;
        if (isPresent()) {
            float[] a = ScopeTaovBridgeInner.readMountAngles(level, mount);
            if (a != null) return a;
        }
        return readCbcMountAngles(level, mount, partialTick);
    }

    @Nullable
    static float[] readCbcMountAngles(Level level, BlockPos mount, float partialTick) {
        try {
            var be = level.getBlockEntity(mount);
            if (be instanceof rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity m) {
                return new float[]{m.getYawOffset(partialTick), m.getPitchOffset(partialTick)};
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
