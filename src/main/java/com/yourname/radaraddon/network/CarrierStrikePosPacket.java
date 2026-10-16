package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.CarrierBlockEntity;
import com.yourname.radaraddon.carrier.CarrierSession;
import com.yourname.radaraddon.carrier.CarrierSessionManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

/** C2S：战术俯视地图点出击 */
public class CarrierStrikePosPacket {

    public final BlockPos carrierPos;
    public final double x, y, z;

    public CarrierStrikePosPacket(BlockPos carrierPos, double x, double y, double z) {
        this.carrierPos = carrierPos;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static void encode(CarrierStrikePosPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.carrierPos);
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
    }

    public static CarrierStrikePosPacket decode(FriendlyByteBuf buf) {
        return new CarrierStrikePosPacket(buf.readBlockPos(),
                buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(CarrierStrikePosPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            if (!player.getPersistentData().getBoolean("carrier_rts_mode")) return;
            // 只能指挥本次 RTS 会话绑定的那台指挥台
            if (!player.getPersistentData().contains("carrier_rts_block")
                    || player.getPersistentData().getLong("carrier_rts_block") != pkt.carrierPos.asLong()) {
                return;
            }
            if (!NetworkGuards.isFiniteVec(pkt.x, pkt.y, pkt.z)) return;
            BlockEntity be = player.serverLevel().getBlockEntity(pkt.carrierPos);
            if (!(be instanceof CarrierBlockEntity carrier)) return;

            ServerLevel sl = player.serverLevel();
            CarrierSession s = CarrierSessionManager.forBlock(sl, pkt.carrierPos);
            s.setBombKind(carrier.bombKind);
            s.setFuzeMode(carrier.fuzeMode);
            s.ensureDeckFrame(sl);
            carrier.commandMode = com.yourname.radaraddon.carrier.CarrierCommandMode.STRIKE.id;
            CarrierSession.StrikeResult r = s.strikeWave(
                    new Vec3(pkt.x, pkt.y, pkt.z), carrier.waveSize, carrier.bombStock);
            carrier.setChanged();
            player.sendSystemMessage(Component.literal(r.message()
                    + "\n§7战术图出击 · 弹库 " + carrier.bombStock + " · 机弹已扣 " + r.ammoUsed()));
            RadarAddonNetwork.INSTANCE.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    CarrierTacticalStatusPacket.from(carrier, s));
        });
        ctx.get().setPacketHandled(true);
    }
}
