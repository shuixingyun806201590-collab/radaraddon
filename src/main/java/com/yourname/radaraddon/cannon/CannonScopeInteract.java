package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.EnterCannonScopePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * 装拆在炮座；进镜对准炮镜模型（客户端射线发包为主，实体交互兜底）。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CannonScopeInteract {

    /** 视线到炮镜模型的允许偏离（米） */
    public static final double SCOPE_HIT_RADIUS = 1.85;
    public static final double SCOPE_MAX_REACH = 8.0;

    private CannonScopeInteract() {}

    @Nullable
    public static BlockPos mountFromPoce(PitchOrientedContraptionEntity poce) {
        try {
            Object ctrl = poce.getController();
            if (ctrl instanceof ControlPitchContraption.Block blockCtrl) {
                BlockPos p = blockCtrl.getControllerBlockPos();
                if (p != null) return p.immutable();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * 玩家视线是否对准炮镜模型（挂点，不含眼点前移）。
     * 供服务端兜底与客户端射线共用。
     */
    public static boolean lookingAtScopeModel(Player player, PitchOrientedContraptionEntity poce, BlockPos mount) {
        CannonScopeAttachments.Attachment att = CannonScopeAttachments.peek(player.level(), mount);
        if (att == null || att.isEmpty()) return false;
        Vec3 scope = CannonScopeAttachments.scopeWorldOnPoce(poce, att.side(), 1f, null);
        return rayHitsPoint(player.getEyePosition(1f), player.getViewVector(1f), scope, SCOPE_HIT_RADIUS, SCOPE_MAX_REACH);
    }

    /** 对任意世界坐标挂点的射线检测。 */
    public static boolean rayHitsPoint(Vec3 eye, Vec3 look, Vec3 point, double radius, double maxReach) {
        if (look.lengthSqr() < 1e-8) return false;
        Vec3 dir = look.normalize();
        Vec3 to = point.subtract(eye);
        double t = to.dot(dir);
        if (t < 0.05 || t > maxReach) return false;
        Vec3 closest = eye.add(dir.scale(t));
        return closest.distanceToSqr(point) <= radius * radius;
    }

    /**
     * 在附近已装炮镜的炮座中，找视线命中炮镜模型的那一个（客户端/服务端均可）。
     */
    @Nullable
    public static BlockPos findLookedScopeMount(Level level, Player player) {
        Vec3 eye = player.getEyePosition(1f);
        Vec3 look = player.getViewVector(1f);
        BlockPos best = null;
        double bestT = Double.MAX_VALUE;

        for (var e : CannonScopeAttachments.allEntries(level)) {
            BlockPos mount = e.getKey();
            CannonScopeAttachments.Attachment att = e.getValue();
            if (att == null || att.isEmpty()) continue;
            BlockEntity be = level.getBlockEntity(mount);
            if (!CannonScopeAim.isMount(be)) continue;

            Vec3 scope;
            PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
            if (poce != null && poce.isAlive()) {
                scope = CannonScopeAttachments.scopeWorldOnPoce(poce, att.side(), 1f, null);
            } else {
                scope = CannonScopeAttachments.scopeWorldLoose(level, mount, att.side());
            }

            if (!rayHitsPoint(eye, look, scope, SCOPE_HIT_RADIUS, SCOPE_MAX_REACH)) continue;
            double t = scope.subtract(eye).dot(look.normalize());
            if (t < bestT) {
                bestT = t;
                best = mount.immutable();
            }
        }
        return best;
    }

    /** 炮座：扳手切换左右；潜行空手卸下（不在此进镜）。 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        Player player = event.getEntity();
        ItemStack held = player.getItemInHand(event.getHand());
        if (held.is(RadarAddonMod.CANNON_SCOPE_ITEM.get())) return;

        Level level = event.getLevel();
        BlockPos clicked = event.getPos();
        BlockEntity be = level.getBlockEntity(clicked);
        if (!CannonScopeAim.isMount(be)) return;
        if (held.getItem() instanceof CannonSupplyItem || isCreateWrench(held)
                && (!CannonScopeAttachments.has(level, clicked) || player.isShiftKeyDown())) {
            var poce = CannonScopeAim.contraptionOf(be);
            if (poce != null && poce.isAlive() && poce.level() == level
                    && poce.getContraption() instanceof MountedAircraftCannonContraption gun
                    && (gun.openShift(player, event.getHand()) || gun.loadByHand(player, event.getHand()))) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
            }
            return;
        }
        if (!CannonScopeAttachments.has(level, clicked)) return;

        if (isCreateWrench(held) && !player.isShiftKeyDown()) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
            if (level.isClientSide) return;
            if (!(level instanceof ServerLevel sl)) return;
            flipSideMessage(player, CannonScopeAttachments.flipSide(sl, clicked));
            return;
        }

        if (!(player.isShiftKeyDown() && held.isEmpty())) return;

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (level.isClientSide) return;
        if (!(level instanceof ServerLevel sl)) return;

        ItemStack removed = CannonScopeAttachments.remove(sl, clicked);
        if (removed != null && !removed.isEmpty()) {
            if (!player.getInventory().add(removed)) {
                sl.addFreshEntity(new ItemEntity(sl, clicked.getX() + 0.5, clicked.getY() + 1.0, clicked.getZ() + 0.5, removed));
            }
            player.displayClientMessage(Component.literal("§7已卸下光学炮镜"), true);
        }
    }

    public static boolean isCreateWrench(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        try {
            return stack.getItem() instanceof com.simibubi.create.content.equipment.wrench.WrenchItem;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void flipSideMessage(Player player, byte side) {
        if (side == 0) {
            player.displayClientMessage(Component.literal("§c无法切换炮镜左右"), true);
            return;
        }
        player.displayClientMessage(Component.literal(side < 0 ? "§a炮镜已调到左侧" : "§a炮镜已调到右侧"), true);
    }

    /** 服务端：客户端对准炮镜模型时扳手切换。 */
    public static void tryFlipFromClient(ServerPlayer player, ServerLevel level, BlockPos mountPos) {
        if (mountPos == null || !CannonScopeAttachments.has(level, mountPos)) return;
        if (!isCreateWrench(player.getMainHandItem())) return;
        BlockEntity be = level.getBlockEntity(mountPos);
        if (!CannonScopeAim.isMount(be)) return;
        // 距离：对准挂点附近即可
        CannonScopeAttachments.Attachment att = CannonScopeAttachments.peek(level, mountPos);
        if (att == null || att.isEmpty()) return;
        Vec3 scope;
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
        if (poce != null && poce.isAlive()) {
            scope = CannonScopeAttachments.scopeWorldOnPoce(poce, att.side(), 1f, null);
        } else {
            scope = CannonScopeAttachments.scopeWorldLoose(level, mountPos, att.side());
        }
        if (player.position().distanceToSqr(scope) > SCOPE_MAX_REACH * SCOPE_MAX_REACH) return;
        flipSideMessage(player, CannonScopeAttachments.flipSide(level, mountPos));
    }

    /** 炮身实体兜底（Create 多数时候吃不到，主路径在客户端发包）。 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        tryEnterFromEntity(event.getEntity(), event.getTarget(), event.getLevel(),
                () -> {
                    event.setCanceled(true);
                    event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
                });
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        tryEnterFromEntity(event.getEntity(), event.getTarget(), event.getLevel(),
                () -> {
                    event.setCanceled(true);
                    event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
                });
    }

    private static void tryEnterFromEntity(Player player, Entity target, Level level, Runnable cancel) {
        if (!(target instanceof PitchOrientedContraptionEntity poce)) return;
        BlockPos mount = mountFromPoce(poce);
        if (mount == null || !CannonScopeAttachments.has(level, mount)) return;
        ItemStack held = player.getMainHandItem();
        if (!held.isEmpty() || player.isShiftKeyDown()) return;
        if (!lookingAtScopeModel(player, poce, mount)) return;

        cancel.run();
        if (level.isClientSide) return;
        if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)) return;
        tryEnter(sp, sl, mount);
    }

    /** 客户端请求进入（含距离校验）。 */
    public static void tryEnterFromClient(ServerPlayer player, ServerLevel level, BlockPos mountPos) {
        if (mountPos == null) return;
        if (!CannonScopeAttachments.has(level, mountPos)) {
            player.displayClientMessage(Component.literal("§c该炮架没有炮镜"), true);
            return;
        }
        BlockEntity be = level.getBlockEntity(mountPos);
        if (!CannonScopeAim.isMount(be)) return;

        // 服务端再验一次：人要在附近，且视线大致对准炮镜
        CannonScopeAttachments.Attachment att = CannonScopeAttachments.peek(level, mountPos);
        if (att == null || att.isEmpty()) return;
        Vec3 scope;
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
        if (poce != null && poce.isAlive()) {
            scope = CannonScopeAttachments.scopeWorldOnPoce(poce, att.side(), 1f, null);
        } else {
            scope = CannonScopeAttachments.scopeWorldLoose(level, mountPos, att.side());
        }
        if (player.distanceToSqr(scope) > SCOPE_MAX_REACH * SCOPE_MAX_REACH) {
            player.displayClientMessage(Component.literal("§e离炮镜太远"), true);
            return;
        }
        // 放宽：站在附近即可（客户端已做射线），服务端只防作弊远距
        if (!rayHitsPoint(player.getEyePosition(1f), player.getViewVector(1f), scope, SCOPE_HIT_RADIUS * 1.4, SCOPE_MAX_REACH + 1)
                && player.distanceToSqr(scope) > 2.8 * 2.8) {
            player.displayClientMessage(Component.literal("§e请对准炮镜模型"), true);
            return;
        }
        tryEnter(player, level, mountPos);
    }

    /**
     * CREW-P3S S1 (user 11-18): the T0 optical scope is the crew's only - used from a crew seat (a Shift tap opens the gunner's
     * sight through it, {@code crew/}); entering it alone is refused here, where every way in passes (the client's request, the
     * gun entity, the cannon parts). Hanging it on, taking it off and flipping it stay as they were. The old entry (occupy,
     * TAOV claim, EnterCannonScopePacket) was removed by code review L1 (card docs/ai/tasks/2026-11-18-crew-p3s-scope.md
     * 8.8; it is in git before 3fa3d94a9).
     */
    public static void tryEnter(ServerPlayer player, ServerLevel level, BlockPos mount) {
        refuseAlone(player, level, mount, "mount");
    }

    /** CREW-P3S code review L2: a refusal is logged once per player per this many ticks (5 s; clicks in between are counted). */
    static final long REFUSE_LOG_TICKS = 100;
    /** Per player: game time of the last refusal logged, refusals not logged since. Dropped at logout. Server thread. */
    private static final java.util.Map<java.util.UUID, long[]> REFUSE_LOGGED = new java.util.HashMap<>();

    /** Re-review L (11-18): the player's refusal-log entry, dropped at logout (ServerEvents.onPlayerLogout). Server thread. */
    public static void forgetPlayer(java.util.UUID player) {
        REFUSE_LOGGED.remove(player);
    }

    /**
     * CREW-P3S S1: the refusal - a hint to the player every time, and a log line at most once per player per
     * {@link #REFUSE_LOG_TICKS} (review L2: clicking did flood the log); acceptance 4.2 S1: no EnterCannonScopePacket goes out.
     */
    public static void refuseAlone(ServerPlayer player, Level level, BlockPos at, String what) {
        player.displayClientMessage(Component.translatable("crew.radaraddon.scope_crew_only"), true);
        long now = level.getGameTime();
        long[] last = REFUSE_LOGGED.computeIfAbsent(player.getUUID(), k -> new long[]{Long.MIN_VALUE / 2, 0});
        if (now - last[0] < REFUSE_LOG_TICKS && now >= last[0]) {
            last[1]++;
            return;
        }
        RadarAddonMod.LOGGER.info("[CREW] T0 scope entry refused: {} at {} {} in {} (crew seats only, Shift tap){}",
                player.getGameProfile().getName(), what, at.toShortString(), CannonScopeAttachments.dimKey(level),
                last[1] > 0 ? " - " + last[1] + " more refused since the last line" : "");
        last[0] = now;
        last[1] = 0;
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        if (!CannonScopeAttachments.has(level, pos)) return;
        ItemStack removed = CannonScopeAttachments.remove(level, pos);
        if (removed != null && !removed.isEmpty()) {
            level.addFreshEntity(new ItemEntity(level,
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, removed));
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            CannonScopeAttachments.syncAllTo(sp);
        }
    }

    @SubscribeEvent
    public static void onDimChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            CannonScopeAttachments.syncAllTo(sp);
        }
    }
}
