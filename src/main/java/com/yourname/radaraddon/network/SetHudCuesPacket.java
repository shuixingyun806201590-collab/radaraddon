package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.IrRackProbe;
import com.yourname.radaraddon.guidance.ir.IrProbeSample;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** HUD 黄框候选表：替换 cues，不碰已锁定的绿框。协议 356 起红外观测带请求序号和会话代次。 */
public class SetHudCuesPacket {
    public final BlockPos pos;
    public final List<Long> ids;
    public final int rail;
    public final boolean irObserve;
    public final BlockPos rack;
    public final long request;
    public final long cue;
    public final int requestSeq;
    public final int sessionEpoch;

    public SetHudCuesPacket(BlockPos pos, List<Long> ids) {
        this(pos, ids, false, BlockPos.ZERO, 0L, 0L, 0, 0);
    }

    public SetHudCuesPacket(BlockPos pos, List<Long> ids, boolean irObserve, BlockPos rack, long request, long cue) {
        this(pos, ids, irObserve, rack, request, cue, 0, 0);
    }

    public SetHudCuesPacket(BlockPos pos, List<Long> ids, boolean irObserve, BlockPos rack, long request, long cue, int requestSeq) {
        this(pos, ids, irObserve, rack, request, cue, requestSeq, 0);
    }

    public SetHudCuesPacket(BlockPos pos, List<Long> ids, boolean irObserve, BlockPos rack, long request, long cue,
                            int requestSeq, int sessionEpoch) {
        this(pos, ids, irObserve, rack, request, cue, requestSeq, sessionEpoch, 0);
    }

    public SetHudCuesPacket(BlockPos pos, List<Long> ids, boolean irObserve, BlockPos rack, long request, long cue,
                            int requestSeq, int sessionEpoch, int rail) {
        this.rail = rail;
        this.pos = pos;
        this.ids = ids != null ? ids : List.of();
        this.irObserve = irObserve;
        this.rack = rack == null ? BlockPos.ZERO : rack;
        this.request = request;
        this.cue = cue;
        this.requestSeq = requestSeq;
        this.sessionEpoch = sessionEpoch;
    }

    public static void encode(SetHudCuesPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        List<Long> ids = boundedIds(pkt.ids);
        int n = ids.size();
        buf.writeByte(n);
        for (int i = 0; i < n; i++) buf.writeLong(ids.get(i));
        buf.writeBoolean(pkt.irObserve);
        buf.writeBlockPos(pkt.rack);
        buf.writeVarLong(pkt.request);
        buf.writeVarLong(pkt.cue);
        buf.writeVarInt(pkt.requestSeq);
        buf.writeVarInt(pkt.sessionEpoch);
        buf.writeByte(pkt.rail);
    }

    public static SetHudCuesPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int n = buf.readUnsignedByte();
        List<Long> ids = new ArrayList<>(Math.min(n, AirborneRadarProfile.MAX_CANDIDATES));
        for (int i = 0; i < n; i++) {
            long id = buf.readLong();
            if (id != 0L && ids.size() < AirborneRadarProfile.MAX_CANDIDATES && !ids.contains(id)) ids.add(id);
        }
        boolean ir = buf.readBoolean();
        BlockPos rack = buf.readBlockPos();
        return new SetHudCuesPacket(pos, ids, ir, rack, buf.readVarLong(), buf.readVarLong(),
                buf.readVarInt(), buf.readVarInt(), buf.readUnsignedByte());
    }

    /** Wire capacity covers every fit; the server still applies the actual radar's smaller limit. */
    private static List<Long> boundedIds(List<Long> source) {
        List<Long> result = new ArrayList<>(AirborneRadarProfile.MAX_CANDIDATES);
        if (source == null) return result;
        for (Long id : source) {
            if (id == null || id == 0L || result.contains(id)) continue;
            result.add(id);
            if (result.size() >= AirborneRadarProfile.MAX_CANDIDATES) break;
        }
        return result;
    }

    public static void handle(SetHudCuesPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            if (pkt.irObserve) {
                IrProbeSample probe = IrRackProbe.begin(sender, pkt.rack, pkt.rail, pkt.requestSeq, pkt.sessionEpoch);
                try {
                    observeIr(sender, pkt);
                } finally {
                    IrRackProbe.finish(probe);
                }
                return;
            }
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.radarAction(sender, pkt.pos);
            if (!com.yourname.radaraddon.world.ExistingBlockEntities.radarActionNear(sender, pkt.pos, be)) return;
            if (be instanceof AirborneRadarBlockEntity radar && be.getLevel() instanceof ServerLevel sl) {
                radar.setCues(pkt.ids, sl);
            }
        });
        ctx.get().setPacketHandled(true);
    }

    private static void observeIr(net.minecraft.server.level.ServerPlayer sender, SetHudCuesPacket pkt) {
        if (!(sender.level() instanceof ServerLevel level)) return;
        if (!NetworkGuards.requireNearBlock(sender, pkt.pos, NetworkGuards.DEFAULT_BLOCK_RANGE)) {
            deny(sender, pkt, "seat-far");
            return;
        }
        if (!NetworkGuards.requireNearBlock(sender, pkt.rack, NetworkGuards.DEFAULT_BLOCK_RANGE)) {
            deny(sender, pkt, "rack-far");
            return;
        }
        boolean seated = sender.containerMenu instanceof com.yourname.radaraddon.menu.TrackingRadarMenu menu
                && pkt.pos.equals(menu.getBlockPos()) && menu.stillValid(sender);
        boolean airborne = com.yourname.radaraddon.guidance.aam.IrLaunchCueService.racksAgree(level, pkt.pos, pkt.rack);
        if (!seated && !airborne) {
            deny(sender, pkt, "rack-not-same-ship");
            return;
        }
        var slot = com.yourname.radaraddon.LaserPodRackScan.classify(
                level, level.getBlockState(pkt.rack), pkt.rack, level.getBlockEntity(pkt.rack));
        if (slot == null) slot = com.yourname.radaraddon.bread.cannon.ContraptionRackAccess.classifyAt(level, pkt.rack);
        if (slot != null && pkt.rail != 0) slot = slot.selectedRail(pkt.rail, slot.railKind(pkt.rail));
        IrProbeSample probe = IrProbeSample.current();
        if (probe != null && slot != null) probe.kind = slot.kind();
        if (slot == null || (com.yourname.radaraddon.fleet.FleetRackKinds.base(slot.kind()) != 13 && com.yourname.radaraddon.fleet.FleetRackKinds.base(slot.kind()) != 16)) {
            deny(sender, pkt, slot == null ? "rack-empty" : "rack-kind-" + slot.kind());
            return;
        }
        boolean permitted = seated || airborne;
        // IR-R2: the rack seeker looks for heat itself; pkt.cue (radar lock) only points it, pkt.request is ignored.
        var view = com.yourname.radaraddon.guidance.aam.IrLaunchCueService.observeView(
                level, sender, pkt.pos, pkt.rack, pkt.cue, permitted, com.yourname.radaraddon.fleet.FleetRackKinds.base(slot.kind()));
        int code = view.code;
        long ship = view.cue != null ? view.cue.shipOrZero() : 0L;
        RadarAddonNetwork.sendToClient(sender, new HandoffAckPacket(
                pkt.pos, ship, view.captured(), view.detail, code, pkt.rack, pkt.requestSeq, pkt.sessionEpoch));
        IrProbeSample.reply(view.detail, ship);
        // Seeker circle + growl for the HUD operator only, ~10 Hz.
        if (view.axis != null && (level.getGameTime() & 1L) == 0L) {
            ExtNetwork.sendToClient(sender, new IrSeekerHudPacket(pkt.rack, pkt.requestSeq, pkt.sessionEpoch,
                    (float) view.axis.x, (float) view.axis.y, (float) view.axis.z, view.locked,
                    (int) Math.round(view.signal * 255.0), code));
        }
    }

    /** Before this, a guard failure sent nothing and the HUD sat on "CUE" with no reason. */
    private static void deny(net.minecraft.server.level.ServerPlayer sender, SetHudCuesPacket pkt, String why) {
        com.yourname.radaraddon.guidance.aam.IrLaunchCueService.logGuard(sender, pkt.rack, why);
        RadarAddonNetwork.sendToClient(sender, new HandoffAckPacket(
                pkt.pos, 0L, false, com.yourname.radaraddon.guidance.aam.IrCaptureDetail.guard(why),
                com.yourname.radaraddon.guidance.aam.IrCaptureRules.DENIED, pkt.rack, pkt.requestSeq, pkt.sessionEpoch));
        IrProbeSample.reply(com.yourname.radaraddon.guidance.aam.IrCaptureDetail.guard(why), 0L);
    }
}
