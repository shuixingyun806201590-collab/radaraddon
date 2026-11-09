package com.yourname.radaraddon.network;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.company.CompanyOps;
import com.yourname.radaraddon.company.tech.TechCatalog;
import com.yourname.radaraddon.company.tech.WorldTechOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：科技投料 / 交货 / 开工 / 取货 / 刷新。须靠近大厅。 */
public class TechActionPacket {

    public enum Op { FUND, DELIVER, MAKE, TAKE, REFRESH, FUND_RP, FUND_ITEMS }

    public final Op op;
    public final String nodeOrRecipeId;
    public final BlockPos hallPos;
    public final int qty;

    public TechActionPacket(Op op, String nodeOrRecipeId, BlockPos hallPos) {
        this(op, nodeOrRecipeId, hallPos, 1);
    }

    public TechActionPacket(Op op, String nodeOrRecipeId, BlockPos hallPos, int qty) {
        this.op = op == null ? Op.REFRESH : op;
        this.nodeOrRecipeId = nodeOrRecipeId == null ? "" : nodeOrRecipeId;
        this.hallPos = hallPos == null ? BlockPos.ZERO : hallPos.immutable();
        this.qty = Math.max(1, Math.min(TechCatalog.MAX_FACTORY_BATCH, qty));
    }

    public static void encode(TechActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.op);
        buf.writeUtf(pkt.nodeOrRecipeId, 32);
        buf.writeBlockPos(pkt.hallPos);
        buf.writeVarInt(pkt.qty);
    }

    public static TechActionPacket decode(FriendlyByteBuf buf) {
        return new TechActionPacket(buf.readEnum(Op.class), buf.readUtf(32), buf.readBlockPos(), buf.readVarInt());
    }

    public static void handle(TechActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            if (!requireNearHall(player, pkt.hallPos)) {
                player.displayClientMessage(Component.literal(
                        "§c请靠近呼叫电台（" + (int) CompanyOps.HALL_RANGE + " 格内）再操作"), true);
                return;
            }
            String msg = switch (pkt.op) {
                case FUND -> WorldTechOps.fundCheque(player, pkt.nodeOrRecipeId);
                case FUND_RP -> WorldTechOps.fundRp(player, pkt.nodeOrRecipeId);
                case FUND_ITEMS -> WorldTechOps.fundItems(player, pkt.nodeOrRecipeId);
                case DELIVER -> WorldTechOps.deliver(player);
                case MAKE -> WorldTechOps.startLine(player, pkt.nodeOrRecipeId, pkt.qty);
                case TAKE -> WorldTechOps.collect(player);
                case REFRESH -> null;
            };
            if (msg != null && !msg.isEmpty()) {
                player.displayClientMessage(Component.literal(msg), false);
            }
            TechSyncPacket.send(player);
        });
        ctx.get().setPacketHandled(true);
    }

    private static boolean requireNearHall(ServerPlayer player, BlockPos hallPos) {
        if (hallPos == null || BlockPos.ZERO.equals(hallPos)) return false;
        if (!NetworkGuards.requireNearBlock(player, hallPos, CompanyOps.HALL_RANGE)) return false;
        BlockState st = player.level().getBlockState(hallPos);
        return st.is(RadarAddonMod.COMPANY_HALL.get());
    }
}
