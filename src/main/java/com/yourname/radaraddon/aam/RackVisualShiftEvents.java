package com.yourname.radaraddon.aam;

import com.yourname.radaraddon.block.SensorDisplayWrench;
import com.yourname.radaraddon.network.RackVisualShiftSyncPacket;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.WeakHashMap;

/** Only a successful main-hand interaction on the server can grant an edit session. */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class RackVisualShiftEvents {
    private static final Map<ServerPlayer, MountEditSession> EDITORS = new WeakHashMap<>();
    private RackVisualShiftEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        var level = event.getLevel();
        var pos = event.getPos();
        if (!SensorDisplayWrench.held(event.getEntity()) || !VsPhysics.isLiveLevel(level) || !level.hasChunkAt(pos)) return;
        var state = level.getBlockState(pos);
        if (!RackVisualShift.isTunable(state)) return;
        event.setCanceled(true);
        if (event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START
                && RackVisualShift.mount(state) == null && event.getEntity() instanceof ServerPlayer sp && allowed(sp, pos))
            RackVisualShift.applyNudge(level, pos, event.getFace() == null ? Direction.UP : event.getFace(), sp);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !SensorDisplayWrench.held(player)
                || player.isShiftKeyDown() || event.getUseBlock() == Event.Result.DENY
                || event.getUseItem() == Event.Result.DENY) return;
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        if (!VsPhysics.isLiveLevel(level) || !level.hasChunkAt(pos)) return;
        BlockState state = level.getBlockState(pos);
        if (!RackVisualShift.isTunable(state)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(player instanceof ServerPlayer sp) || !allowed(sp, pos)) return;
        if (RackVisualShift.mount(state) == null) {
            RackVisualShift.applyNudge(level, pos, event.getFace() == null ? Direction.UP : event.getFace(), sp);
            return;
        }
        begin(sp, pos, state, RackVisualShift.packed(level, pos), 0, null);
    }

    public static boolean openMounted(ServerPlayer player, BlockPos pos, int id) {
        var level = player.serverLevel();
        var target = MountedShiftTarget.find(level, pos, id);
        if (target == null || target.shiftState() == null || !allowed(player, pos)) return false;
        begin(player, pos, target.shiftState(), target.shiftPacked(), id, level.getEntity(id).getUUID());
        return true;
    }

    private static void begin(ServerPlayer player, BlockPos pos, BlockState state, int packed, int id, java.util.UUID uuid) {
        EDITORS.put(player, new MountEditSession(player.level().dimension(), pos.immutable(), state.getBlock(),
                IWrenchTunableMount.facing(state), player.tickCount, -1, id, uuid));
        MountShiftNetwork.send(player, new MountShiftOpen(pos, packed, id, false));
    }

    private static boolean allowed(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        if (!player.isAlive() || player.isSpectator() || !player.mayBuild() || !SensorDisplayWrench.held(player)
                || !level.hasChunkAt(pos) || !level.mayInteract(player, pos)) return false;
        Vec3 center = Vec3.atCenterOf(pos);
        if (VsPhysics.isShipyardBlock(level, pos)) center = VsPhysics.pointToWorld(VsPhysics.shipAt(level, pos), center, false);
        return center != null && VsPhysics.viewerPosition(player).distanceToSqr(center) <= 64;
    }

    static void commit(ServerPlayer player, MountShiftEdit edit) {
        if (player == null) return;
        MountEditSession session = edit.done() ? EDITORS.remove(player) : EDITORS.get(player);
        ServerLevel level = player.serverLevel();
        BlockPos pos = edit.pos();
        if (session == null || session.level() != level.dimension() || !session.pos().equals(pos)
                || session.entityId() != edit.entityId() || !level.hasChunkAt(pos)) return;
        if (session.entityId() != 0) {
            var target = MountedShiftTarget.find(level, pos, edit.entityId());
            if (target == null || !session.uuid().equals(level.getEntity(edit.entityId()).getUUID())) return;
            var state = target.shiftState();
            var mount = RackVisualShift.mount(state);
            if (mount == null || !state.is(session.block()) || IWrenchTunableMount.facing(state) != session.facing()) return;
            if ((edit.done() || session.lastTick() != player.tickCount) && allowed(player, pos)
                    && player.tickCount - session.opened() <= 12000
                    && edit.packed() == RackVisualShift.clamp(state, mount, edit.packed())) {
                if (!edit.done()) EDITORS.put(player, session.updated(player.tickCount));
                if (edit.packed() != target.shiftPacked()) target.applyShift(edit.packed());
                if (edit.done()) player.displayClientMessage(RackVisualShift.shiftMessage(state, target.shiftPacked()), true);
            }
            MountShiftNetwork.send(player, new MountShiftOpen(pos, target.shiftPacked(), edit.entityId(), true));
            return;
        }
        if (!edit.done() && session.lastTick() == player.tickCount) {
            MountShiftNetwork.send(player, new RackVisualShiftSyncPacket(pos, RackVisualShift.packed(level, pos)));
            return;
        }
        if (!edit.done()) EDITORS.put(player, session.updated(player.tickCount));
        BlockState state = level.getBlockState(pos);
        IWrenchTunableMount mount = RackVisualShift.mount(state);
        if (mount == null || !state.is(session.block()) || IWrenchTunableMount.facing(state) != session.facing()) return;
        int current = RackVisualShift.packed(level, pos);
        if (player.tickCount - session.opened() > 12000 || !allowed(player, pos)
                || edit.packed() != RackVisualShift.clamp(state, mount, edit.packed())) {
            MountShiftNetwork.send(player, new RackVisualShiftSyncPacket(pos, current));
            return;
        }
        int next = edit.packed();
        if (next == current) MountShiftNetwork.send(player, new RackVisualShiftSyncPacket(pos, current));
        else if (!update(level, pos, state, next, player, true)) return;
        if (edit.done()) player.displayClientMessage(RackVisualShift.shiftMessage(state, next), true);
    }

    static boolean update(ServerLevel level, BlockPos pos, BlockState state, int next, ServerPlayer player,
                          boolean storeOnEntity) {
        if (storeOnEntity) {
            var be = ExistingBlockEntities.get(level, pos);
            if (state.hasBlockEntity() && be == null) return false;
            if (be != null) {
                RackVisualShift.writeForge(be, next);
                be.setChanged();
            }
        }
        RackVisualShiftStorage.get(level).put(pos, next);
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        var sync = new RackVisualShiftSyncPacket(pos, next);
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null) for (var other : level.getChunkSource().chunkMap.getPlayers(chunk.getPos(), false)) {
            if (other != player) MountShiftNetwork.send(other, sync);
        }
        if (player != null) MountShiftNetwork.send(player, sync);
        return true;
    }

    @SubscribeEvent public static void onWatch(ChunkWatchEvent.Watch event) {
        var chunk = event.getChunk();
        RackVisualShiftStorage.get(event.getPlayer().serverLevel()).forChunk(chunk.getPos(), (pos, packed) -> {
            if (RackVisualShift.isTunable(chunk.getBlockState(pos)))
                MountShiftNetwork.send(event.getPlayer(), new RackVisualShiftSyncPacket(pos, packed));
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof Level level && RackVisualShift.isTunable(event.getState()))
            RackVisualShift.forgetWorld(level, event.getPos());
    }
}

record MountEditSession(ResourceKey<Level> level, BlockPos pos, Block block, Direction facing, int opened,
                        int lastTick, int entityId, java.util.UUID uuid) {
    MountEditSession updated(int tick) {
        return new MountEditSession(level, pos, block, facing, opened, tick, entityId, uuid);
    }
}
