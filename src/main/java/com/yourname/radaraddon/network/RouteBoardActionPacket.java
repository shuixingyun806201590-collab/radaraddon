package com.yourname.radaraddon.network;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.economy.EconomyOps;
import com.yourname.radaraddon.economy.EconomySnapshot;
import com.yourname.radaraddon.economy.MarketEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;
import java.util.function.Supplier;

public class RouteBoardActionPacket {

    public enum Action {
        REFRESH,
        REGISTER_HARBOR,
        UNREGISTER_HARBOR,
        RENAME_HARBOR,
        ACCEPT_SCOUT,
        ACCEPT_DELIVERY,
        COMPLETE_CONTRACT,
        CLAIM_WEEK,
        OPEN_LONG,
        OPEN_SHORT,
        CLOSE_POSITION
    }

    public final Action action;
    public final UUID targetId;
    public final int intArg;
    public final String strArg;
    public final BlockPos boardPos;

    public RouteBoardActionPacket(Action action, UUID targetId, int intArg, String strArg, BlockPos boardPos) {
        this.action = action;
        this.targetId = targetId == null ? new UUID(0, 0) : targetId;
        this.intArg = intArg;
        this.strArg = strArg == null ? "" : strArg;
        this.boardPos = boardPos == null ? BlockPos.ZERO : boardPos.immutable();
    }

    public static RouteBoardActionPacket refresh(BlockPos boardPos) {
        return new RouteBoardActionPacket(Action.REFRESH, null, 0, "", boardPos);
    }

    public static void encode(RouteBoardActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.action);
        buf.writeUUID(pkt.targetId);
        buf.writeVarInt(pkt.intArg);
        buf.writeUtf(pkt.strArg, 160);
        buf.writeBlockPos(pkt.boardPos);
    }

    public static RouteBoardActionPacket decode(FriendlyByteBuf buf) {
        return new RouteBoardActionPacket(
                buf.readEnum(Action.class), buf.readUUID(), buf.readVarInt(), buf.readUtf(160),
                buf.readBlockPos());
    }

    public static void handle(RouteBoardActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            if (!requireNearBoard(player, pkt.boardPos)) {
                player.displayClientMessage(Component.literal(
                        "§c请靠近航线看板（" + (int) NetworkGuards.ROUTE_BOARD_RANGE + " 格内）再操作"), true);
                return;
            }
            String msg = switch (pkt.action) {
                case REFRESH -> null;
                case REGISTER_HARBOR -> EconomyOps.registerNearbyHarbor(player);
                case UNREGISTER_HARBOR -> EconomyOps.unregisterHarbor(player, pkt.targetId);
                case RENAME_HARBOR -> EconomyOps.renameHarbor(player, pkt.targetId, pkt.strArg);
                case ACCEPT_SCOUT -> EconomyOps.acceptRouteAsContract(player, pkt.intArg, false, pkt.strArg);
                case ACCEPT_DELIVERY -> EconomyOps.acceptRouteAsContract(player, pkt.intArg, true, pkt.strArg);
                case COMPLETE_CONTRACT -> EconomyOps.completeContract(player, pkt.targetId);
                case CLAIM_WEEK -> EconomyOps.claimWeekReward(player);
                case OPEN_LONG -> MarketEngine.open(player, pkt.strArg, true, Math.max(1, pkt.intArg));
                case OPEN_SHORT -> MarketEngine.open(player, pkt.strArg, false, Math.max(1, pkt.intArg));
                case CLOSE_POSITION -> MarketEngine.close(player, pkt.targetId);
            };
            if (msg != null) {
                player.displayClientMessage(Component.literal(msg), false);
            }
            sync(player);
        });
        ctx.get().setPacketHandled(true);
    }

    private static boolean requireNearBoard(ServerPlayer player, BlockPos boardPos) {
        if (boardPos == null || BlockPos.ZERO.equals(boardPos)) return false;
        if (!NetworkGuards.requireNearBlock(player, boardPos, NetworkGuards.ROUTE_BOARD_RANGE)) return false;
        BlockState st = player.level().getBlockState(boardPos);
        return st.is(RadarAddonMod.ROUTE_BOARD.get());
    }

    public static void sync(ServerPlayer player) {
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new RouteBoardSyncPacket(EconomySnapshot.build(player)));
    }

    public static void open(ServerPlayer player, BlockPos boardPos) {
        try {
            RadarAddonNetwork.INSTANCE.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    new RouteBoardOpenPacket(EconomySnapshot.build(player), boardPos));
        } catch (Throwable t) {
            player.displayClientMessage(Component.literal(
                    "§c打开航线看板失败: " + t.getClass().getSimpleName() + " — 请确认双端 jar 一致"), false);
            t.printStackTrace();
        }
    }
}
