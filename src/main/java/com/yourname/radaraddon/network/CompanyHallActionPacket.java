package com.yourname.radaraddon.network;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.company.CompanyOps;
import com.yourname.radaraddon.company.CompanySnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;
import java.util.function.Supplier;

public class CompanyHallActionPacket {

    public enum Action {
        REFRESH,
        CREATE,
        RENAME,
        INVITE,
        ACCEPT_INVITE,
        LEAVE,
        ACCEPT_OFFER,
        COMPLETE,
        ABANDON,
        /** STRIKE-1：补领侦察照片（只在尾部追加，按序号编码）。 */
        STRIKE_PHOTO,
        CLAIM_CAMPAIGN,
        CLAIM_ALL_REWARDS, FLIP_SEEN, FIRST_CUE_SEEN, VEHICLE_CUE_SEEN
    }

    public final Action action;
    public final UUID targetId;
    public final int intArg;
    public final String strArg;
    public final BlockPos hallPos;

    public CompanyHallActionPacket(Action action, UUID targetId, int intArg, String strArg, BlockPos hallPos) {
        this.action = action;
        this.targetId = targetId == null ? new UUID(0, 0) : targetId;
        this.intArg = intArg;
        this.strArg = strArg == null ? "" : strArg;
        this.hallPos = hallPos == null ? BlockPos.ZERO : hallPos.immutable();
    }

    public static CompanyHallActionPacket refresh(BlockPos hallPos) {
        return new CompanyHallActionPacket(Action.REFRESH, null, 0, "", hallPos);
    }

    public static void encode(CompanyHallActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.action);
        buf.writeUUID(pkt.targetId);
        buf.writeVarInt(pkt.intArg);
        buf.writeUtf(pkt.strArg, 160);
        buf.writeBlockPos(pkt.hallPos);
    }

    public static CompanyHallActionPacket decode(FriendlyByteBuf buf) {
        return new CompanyHallActionPacket(
                buf.readEnum(Action.class), buf.readUUID(), buf.readVarInt(), buf.readUtf(160),
                buf.readBlockPos());
    }

    public static void handle(CompanyHallActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            if (pkt.action == Action.FIRST_CUE_SEEN || pkt.action == Action.VEHICLE_CUE_SEEN || pkt.action == Action.FLIP_SEEN) {
                com.yourname.radaraddon.company.DailyOrders.acknowledge(player, pkt.targetId, pkt.intArg,
                        pkt.action == Action.FLIP_SEEN, pkt.action == Action.VEHICLE_CUE_SEEN);
                return;
            }
            if (!requireNearHall(player, pkt.hallPos)) {
                player.displayClientMessage(Component.literal(
                        "§c请靠近呼叫电台（" + (int) CompanyOps.HALL_RANGE + " 格内）再操作"), true);
                return;
            }
            String msg = switch (pkt.action) {
                case REFRESH -> pkt.intArg == 1 ? CompanyOps.refreshOffers(player) : null;
                case FIRST_CUE_SEEN, VEHICLE_CUE_SEEN, FLIP_SEEN -> null;
                case CLAIM_CAMPAIGN, CLAIM_ALL_REWARDS -> {
                    var profile = com.yourname.radaraddon.company.CompanySavedData.get(player.server).byPlayer(player.getUUID());
                    var paid = com.yourname.radaraddon.campaign.CampaignRewards.claim(player,
                            pkt.action == Action.CLAIM_ALL_REWARDS ? profile : null);
                    yield "已领 " + paid.money() + " 券 · " + paid.research() + " 研发点";
                }
                case STRIKE_PHOTO -> CompanyOps.strikePhoto(player, pkt.targetId);
                case CREATE -> CompanyOps.create(player, pkt.strArg);
                case RENAME -> CompanyOps.rename(player, pkt.strArg);
                case INVITE -> CompanyOps.invite(player, pkt.strArg);
                case ACCEPT_INVITE -> CompanyOps.acceptInvite(player);
                case LEAVE -> CompanyOps.leave(player);
                case ACCEPT_OFFER -> CompanyOps.acceptOffer(player, pkt.targetId);
                case COMPLETE -> CompanyOps.complete(player, pkt.targetId);
                case ABANDON -> CompanyOps.abandon(player, pkt.targetId);
            };
            if (pkt.action == Action.CLAIM_CAMPAIGN || pkt.action == Action.CLAIM_ALL_REWARDS) {
                sync(player, false, msg);
                return;
            }
            if (msg != null) {
                player.displayClientMessage(Component.literal(msg), false);
            }
            // REFRESH intArg=2：合同页定时轻量同步，不带照片字节（客户端已缓存）
            sync(player, !(pkt.action == Action.REFRESH && pkt.intArg == 2));
        });
        ctx.get().setPacketHandled(true);
    }

    public static boolean requireNearHall(ServerPlayer player, BlockPos hallPos) {
        if (hallPos == null || BlockPos.ZERO.equals(hallPos)) return false;
        if (!NetworkGuards.requireNearBlock(player, hallPos, CompanyOps.HALL_RANGE)) return false;
        BlockState st = player.level().getBlockState(hallPos);
        return st.is(RadarAddonMod.COMPANY_HALL.get());
    }

    public static void sync(ServerPlayer player) {
        sync(player, true);
    }

    public static void sync(ServerPlayer player, boolean withPhotos) {
        sync(player, withPhotos, "");
    }

    private static void sync(ServerPlayer player, boolean withPhotos, String feedback) {
        CompanySnapshot snap = CompanySnapshot.build(player);
        if (!feedback.isEmpty()) {
            if (snap.pendingMoney + snap.pendingMissionCheque > 0) feedback += " · 券未领完，请腾出背包空间";
            if (snap.pendingRp + snap.pendingMissionRp > 0) feedback += " · 研发点暂存";
            snap.claimFeedback = feedback;
        }
        snap.withPhotos = withPhotos;
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new CompanyHallSyncPacket(snap));
    }

    public static void open(ServerPlayer player, BlockPos hallPos) {
        try {
            RadarAddonNetwork.INSTANCE.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    new CompanyHallOpenPacket(CompanySnapshot.build(player), hallPos));
        } catch (Throwable t) {
            player.displayClientMessage(Component.literal(
                    "§c打开呼叫电台失败: " + t.getClass().getSimpleName() + " — 请确认双端 jar 一致"), false);
            t.printStackTrace();
        }
    }
}
