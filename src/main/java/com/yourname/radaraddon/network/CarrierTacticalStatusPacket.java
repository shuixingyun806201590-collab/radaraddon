package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.CarrierBlockEntity;
import com.yourname.radaraddon.carrier.CarrierPlaneState;
import com.yourname.radaraddon.carrier.CarrierSession;
import com.yourname.radaraddon.carrier.CarrierSquadron;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** S2C：战术俯视 HUD 状态 + 中队槽 + 组装进度 */
public class CarrierTacticalStatusPacket {

    public final int bombStock;
    public final int waveSize;
    public final int strikeSrc;
    public final int deck, air, attack, landing, ready, cooling;
    public final boolean radarLock;
    public final int slotMask;
    public final List<CarrierSquadron> squadrons;
    public final int visibleSquads;
    public final int assembleTarget;
    public final int assemblePending;
    public final int fleetTotal;

    public CarrierTacticalStatusPacket(int bombStock, int waveSize, int strikeSrc,
                                       int deck, int air, int attack, int landing,
                                       int ready, int cooling, boolean radarLock, int slotMask,
                                       List<CarrierSquadron> squadrons, int visibleSquads,
                                       int assembleTarget, int assemblePending, int fleetTotal) {
        this.bombStock = bombStock;
        this.waveSize = waveSize;
        this.strikeSrc = strikeSrc;
        this.deck = deck;
        this.air = air;
        this.attack = attack;
        this.landing = landing;
        this.ready = ready;
        this.cooling = cooling;
        this.radarLock = radarLock;
        this.slotMask = slotMask;
        this.squadrons = squadrons != null ? squadrons : List.of();
        this.visibleSquads = Math.max(1, visibleSquads);
        this.assembleTarget = assembleTarget;
        this.assemblePending = assemblePending;
        this.fleetTotal = fleetTotal;
    }

    public static CarrierTacticalStatusPacket from(CarrierBlockEntity be, CarrierSession s) {
        be.ensureSquadrons();
        int deck = s != null ? s.countState(CarrierPlaneState.DECK) : 0;
        int air = s != null
                ? s.countState(CarrierPlaneState.LAUNCH) + s.countState(CarrierPlaneState.CRUISE) : 0;
        int attack = s != null ? s.countState(CarrierPlaneState.ATTACK) : 0;
        int landing = s != null ? s.countLanding() : 0;
        int ready = s != null ? s.countReadyToLaunch() : 0;
        int cooling = Math.max(0, deck - ready);
        int mask = s != null ? s.slotMask() : 0;
        int visible = s != null ? s.visibleSquadronCount() : 1;
        List<CarrierSquadron> copy = new ArrayList<>();
        for (CarrierSquadron sq : be.squadrons) {
            if (sq.id > visible) continue;
            if (s != null) s.fillSquadronRuntime(sq);
            CarrierSquadron snap = new CarrierSquadron(sq.id, sq.size, sq.bombKind, sq.fuzeMode);
            snap.status = sq.status;
            snap.liveCount = sq.liveCount;
            snap.readyCount = sq.readyCount;
            snap.coolCount = sq.coolCount;
            snap.ammoLoaded = sq.ammoLoaded;
            snap.ammoMax = sq.ammoMax;
            if (snap.liveCount == 0) {
                // 预览弹药已由 fillSquadronRuntime 写入，勿清零（否则第2队待飞时弹数 UI 坏掉）
                if (snap.ammoMax <= 0) {
                    snap.ammoMax = sq.size * com.yourname.radaraddon.carrier.CarrierConfig.ammoPerPlane(sq.bombKind);
                }
                if (snap.status == 0) snap.status = CarrierSquadron.ST_READY;
            }
            copy.add(snap);
        }
        int fleet = s != null ? s.planeCount() : 0;
        return new CarrierTacticalStatusPacket(
                be.bombStock, be.waveSize, be.strikeSource,
                deck, air, attack, landing, ready, cooling,
                be.hasNearbyRadarLock(), mask, copy, visible,
                be.assembleTarget, be.assemblePending, fleet);
    }

    public static void encode(CarrierTacticalStatusPacket pkt, FriendlyByteBuf buf) {
        buf.writeVarInt(pkt.bombStock);
        buf.writeVarInt(pkt.waveSize);
        buf.writeVarInt(pkt.strikeSrc);
        buf.writeVarInt(pkt.deck);
        buf.writeVarInt(pkt.air);
        buf.writeVarInt(pkt.attack);
        buf.writeVarInt(pkt.landing);
        buf.writeVarInt(pkt.ready);
        buf.writeVarInt(pkt.cooling);
        buf.writeBoolean(pkt.radarLock);
        buf.writeVarInt(pkt.slotMask);
        buf.writeVarInt(pkt.visibleSquads);
        buf.writeVarInt(pkt.assembleTarget);
        buf.writeVarInt(pkt.assemblePending);
        buf.writeVarInt(pkt.fleetTotal);
        buf.writeVarInt(pkt.squadrons.size());
        for (CarrierSquadron sq : pkt.squadrons) sq.writeSync(buf);
    }

    public static CarrierTacticalStatusPacket decode(FriendlyByteBuf buf) {
        int bombStock = buf.readVarInt();
        int waveSize = buf.readVarInt();
        int strikeSrc = buf.readVarInt();
        int deck = buf.readVarInt();
        int air = buf.readVarInt();
        int attack = buf.readVarInt();
        int landing = buf.readVarInt();
        int ready = buf.readVarInt();
        int cooling = buf.readVarInt();
        boolean radarLock = buf.readBoolean();
        int slotMask = buf.readVarInt();
        int visibleSquads = buf.readVarInt();
        int assembleTarget = buf.readVarInt();
        int assemblePending = buf.readVarInt();
        int fleetTotal = buf.readVarInt();
        int n = buf.readVarInt();
        List<CarrierSquadron> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) list.add(CarrierSquadron.readSync(buf));
        return new CarrierTacticalStatusPacket(
                bombStock, waveSize, strikeSrc, deck, air, attack, landing,
                ready, cooling, radarLock, slotMask, list, visibleSquads,
                assembleTarget, assemblePending, fleetTotal);
    }

    public static void handle(CarrierTacticalStatusPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("carrierTacticalStatus", CarrierTacticalStatusPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
