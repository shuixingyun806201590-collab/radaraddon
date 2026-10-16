package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.CarrierBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class CarrierBlockActionPacket {

    public enum Action {
        ASSEMBLE, LAUNCH, RECALL, STRIKE, CLEAR, STATUS, SET_PLANES, SET_MODEL, SET_BOMB, SET_FUZE,
        ABORT, SET_MODE, SET_WAVE, SET_STRIKE_SRC, TOP_UP, ADJUST_AMMO
    }

    private final BlockPos pos;
    private final Action action;
    private final int value;

    public CarrierBlockActionPacket(BlockPos pos, Action action) {
        this(pos, action, 0);
    }

    public CarrierBlockActionPacket(BlockPos pos, Action action, int value) {
        this.pos = pos;
        this.action = action;
        this.value = value;
    }

    public static void encode(CarrierBlockActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeEnum(pkt.action);
        buf.writeVarInt(pkt.value);
    }

    public static CarrierBlockActionPacket decode(FriendlyByteBuf buf) {
        return new CarrierBlockActionPacket(buf.readBlockPos(), buf.readEnum(Action.class), buf.readVarInt());
    }

    public static void handle(CarrierBlockActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            // RTS 豁免距离只限本次会话绑定的那台指挥台
            boolean rts = player.getPersistentData().getBoolean("carrier_rts_mode")
                    && player.getPersistentData().contains("carrier_rts_block")
                    && player.getPersistentData().getLong("carrier_rts_block") == pkt.pos.asLong();
            if (!rts && !NetworkGuards.requireNearBlock(player, pkt.pos)) return;
            BlockEntity be = player.serverLevel().getBlockEntity(pkt.pos);
            if (!(be instanceof CarrierBlockEntity carrier)) return;
            if (!rts && !carrier.isPlayerInRange(player)) return;

            switch (pkt.action) {
                case ASSEMBLE -> carrier.assemble(player);
                case LAUNCH -> carrier.launch(player);
                case RECALL -> carrier.recall(player);
                case STRIKE -> carrier.strike(player);
                case CLEAR -> carrier.clearFleet(player);
                case STATUS -> carrier.status(player);
                case ABORT -> carrier.abort(player);
                case SET_PLANES -> {
                    carrier.planeCount = Math.max(1, Math.min(8, pkt.value));
                    carrier.setChanged();
                }
                case SET_MODEL -> carrier.setModelIndex(pkt.value);
                case SET_BOMB -> carrier.setBombKindIndex(pkt.value);
                case SET_FUZE -> carrier.setFuzeModeIndex(pkt.value);
                case SET_MODE -> carrier.setCommandMode(pkt.value);
                case SET_WAVE -> carrier.setWaveSize(pkt.value);
                case SET_STRIKE_SRC -> carrier.setStrikeSource(pkt.value);
                case TOP_UP -> carrier.topUp(player);
                case ADJUST_AMMO -> {
                    // 客户端从不发送；弹库只走补给（MagazineCarrierSupply / TOP_UP），这里忽略防刷弹
                }
            }

            if (rts) {
                var s = com.yourname.radaraddon.carrier.CarrierSessionManager
                        .getIfPresent(player.serverLevel(), pkt.pos);
                RadarAddonNetwork.INSTANCE.send(
                        net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player),
                        CarrierTacticalStatusPacket.from(carrier, s));
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
