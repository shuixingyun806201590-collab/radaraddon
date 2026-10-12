package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.BatteryTelescopeBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 客户端 → 服务端：数字键切换炮组；成功后回推 BankSync。 */
public class BatteryTelescopeSelectBankPacket {

    public final BlockPos telescopePos;
    public final int bankIndex;

    public BatteryTelescopeSelectBankPacket(BlockPos telescopePos, int bankIndex) {
        this.telescopePos = telescopePos;
        this.bankIndex = bankIndex;
    }

    public static void encode(BatteryTelescopeSelectBankPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.telescopePos);
        buf.writeVarInt(p.bankIndex);
    }

    public static BatteryTelescopeSelectBankPacket decode(FriendlyByteBuf buf) {
        return new BatteryTelescopeSelectBankPacket(buf.readBlockPos(), buf.readVarInt());
    }

    public static void handle(BatteryTelescopeSelectBankPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || !(sp.level() instanceof ServerLevel sl)) return;
            BatteryTelescopeBridge.Claim claim = BatteryTelescopeBridge.claimForPlayer(sp.getUUID());
            if (claim == null || !claim.telescope().equals(pkt.telescopePos)) return;

            BlockPos next = BatteryTelescopeBridge.selectBank(sp, sl, pkt.bankIndex);
            if (next == null) {
                sp.displayClientMessage(Component.literal("§c无法切换到该炮组"), true);
                return;
            }
            claim = BatteryTelescopeBridge.claimForPlayer(sp.getUUID());
            if (claim == null) return;

            List<Integer> guns = new ArrayList<>();
            for (BatteryTelescopeBridge.BankInfo b : BatteryTelescopeBridge.bankInfos(sl, claim)) {
                guns.add(b.gunCount());
            }
            BatteryTelescopeBridge.LoadoutVote v =
                    BatteryTelescopeBridge.majorityLoadout(sl, claim.controller());
            RadarAddonNetwork.sendToClient(sp, new BatteryTelescopeBankSyncPacket(
                    claim.telescope(), claim.controller(), claim.bankIndex(), guns,
                    v.charge(), v.gravity(), v.drag(), v.quadratic(), v.label(), v.votes()));
            sp.displayClientMessage(Component.literal(
                    "§a炮组 " + (claim.bankIndex() + 1) + " · " + v.label()), true);
        });
        ctx.get().setPacketHandled(true);
    }
}
