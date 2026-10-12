package com.yourname.radaraddon.network;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class ScanDataPacket {

    public final List<ShipScanResult> results;
    public final int radius;
    public final BlockPos pos;
    public final Vec3 radarWorldPos;
    public final boolean jammed;
    public final boolean powered;
    public final boolean warmingUp;
    public final int warmUpTicks;
    public final boolean coolingDown;
    public final int coolDownTicks;
    public final String channelShortName;
    public final RadarBand radarBand;
    public final SearchRadarBlockEntity.RadarMode radarMode;
    public final float manualScanAngle;
    public final int bandSwitchCooldown;
    /** 本机 IFF 绑定码 0–9999 */
    public final int ownIffCode;
    public final boolean feedOk;
    public final int aperture;
    public final float beamHalfDeg;
    public final java.util.List<com.yourname.radaraddon.sensor.RadarSpan> spans;
    public final java.util.List<com.yourname.radaraddon.sensor.ClutterSample> clutter;
    public final boolean budgetExhausted;
    public final boolean lookDown;
    public final boolean raining;
    public final boolean ducting;
    public final boolean thunderNoise;
    public final float freqGHz;
    public final float feedHpbw;
    public final int apW;
    public final int apH;

    public ScanDataPacket(BlockPos pos, Vec3 radarWorldPos, List<ShipScanResult> results, int radius, boolean jammed,
                          boolean powered, boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                          String channelShortName,
                          RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                          float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                          boolean feedOk, int aperture, float beamHalfDeg) {
        this(pos, radarWorldPos, results, radius, jammed, powered, warmingUp, warmUpTicks,
                coolingDown, coolDownTicks, channelShortName, radarBand, radarMode,
                manualScanAngle, bandSwitchCooldown, ownIffCode, feedOk, aperture, beamHalfDeg,
                List.of(), List.of(), false, false);
    }

    public ScanDataPacket(BlockPos pos, Vec3 radarWorldPos, List<ShipScanResult> results, int radius, boolean jammed,
                          boolean powered, boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                          String channelShortName,
                          RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                          float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                          boolean feedOk, int aperture, float beamHalfDeg,
                          List<com.yourname.radaraddon.sensor.RadarSpan> spans,
                          List<com.yourname.radaraddon.sensor.ClutterSample> clutter,
                          boolean budgetExhausted, boolean lookDown) {
        this(pos, radarWorldPos, results, radius, jammed, powered, warmingUp, warmUpTicks,
                coolingDown, coolDownTicks, channelShortName, radarBand, radarMode,
                manualScanAngle, bandSwitchCooldown, ownIffCode, feedOk, aperture, beamHalfDeg,
                spans, clutter, budgetExhausted, lookDown, false, false, false);
    }

    public ScanDataPacket(BlockPos pos, Vec3 radarWorldPos, List<ShipScanResult> results, int radius, boolean jammed,
                          boolean powered, boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                          String channelShortName,
                          RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                          float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                          boolean feedOk, int aperture, float beamHalfDeg,
                          List<com.yourname.radaraddon.sensor.RadarSpan> spans,
                          List<com.yourname.radaraddon.sensor.ClutterSample> clutter,
                          boolean budgetExhausted, boolean lookDown,
                          boolean raining, boolean ducting, boolean thunderNoise) {
        this(pos, radarWorldPos, results, radius, jammed, powered, warmingUp, warmUpTicks,
                coolingDown, coolDownTicks, channelShortName, radarBand, radarMode,
                manualScanAngle, bandSwitchCooldown, ownIffCode, feedOk, aperture, beamHalfDeg,
                spans, clutter, budgetExhausted, lookDown, raining, ducting, thunderNoise,
                0f, 90f, 1, 1);
    }

    public ScanDataPacket(BlockPos pos, Vec3 radarWorldPos, List<ShipScanResult> results, int radius, boolean jammed,
                          boolean powered, boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                          String channelShortName,
                          RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                          float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                          boolean feedOk, int aperture, float beamHalfDeg,
                          List<com.yourname.radaraddon.sensor.RadarSpan> spans,
                          List<com.yourname.radaraddon.sensor.ClutterSample> clutter,
                          boolean budgetExhausted, boolean lookDown,
                          boolean raining, boolean ducting, boolean thunderNoise,
                          float freqGHz, float feedHpbw, int apW, int apH) {
        this.pos = pos;
        this.radarWorldPos = radarWorldPos;
        this.results = results;
        this.radius = radius;
        this.jammed = jammed;
        this.powered = powered;
        this.warmingUp = warmingUp;
        this.warmUpTicks = warmUpTicks;
        this.coolingDown = coolingDown;
        this.coolDownTicks = coolDownTicks;
        this.channelShortName = channelShortName;
        this.radarBand = radarBand;
        this.radarMode = radarMode;
        this.manualScanAngle = manualScanAngle;
        this.bandSwitchCooldown = bandSwitchCooldown;
        this.ownIffCode = ownIffCode;
        this.feedOk = feedOk;
        this.aperture = Math.max(1, Math.min(255, aperture));
        this.beamHalfDeg = beamHalfDeg;
        this.spans = spans != null ? spans : List.of();
        this.clutter = clutter != null ? clutter : List.of();
        this.budgetExhausted = budgetExhausted;
        this.lookDown = lookDown;
        this.raining = raining;
        this.ducting = ducting;
        this.thunderNoise = thunderNoise;
        this.freqGHz = freqGHz;
        this.feedHpbw = feedHpbw;
        this.apW = Math.max(1, Math.min(32, apW));
        this.apH = Math.max(1, Math.min(32, apH));
    }

    public static void encode(ScanDataPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeDouble(pkt.radarWorldPos.x);
        buf.writeDouble(pkt.radarWorldPos.y);
        buf.writeDouble(pkt.radarWorldPos.z);
        buf.writeInt(pkt.radius);
        buf.writeBoolean(pkt.jammed);
        buf.writeBoolean(pkt.powered);
        buf.writeBoolean(pkt.warmingUp);
        buf.writeInt(pkt.warmUpTicks);
        buf.writeBoolean(pkt.coolingDown);
        buf.writeInt(pkt.coolDownTicks);
        buf.writeUtf(pkt.channelShortName);
        buf.writeUtf(pkt.radarBand.name());
        buf.writeUtf(pkt.radarMode.name());
        buf.writeFloat(pkt.manualScanAngle);
        buf.writeInt(pkt.bandSwitchCooldown);
        buf.writeVarInt(pkt.ownIffCode);
        buf.writeBoolean(pkt.feedOk);
        buf.writeByte(pkt.aperture);
        buf.writeFloat(pkt.beamHalfDeg);

        buf.writeInt(pkt.results.size());
        for (ShipScanResult r : pkt.results) {
            buf.writeLong(r.shipId);
            buf.writeDouble(r.center.x);
            buf.writeDouble(r.center.y);
            buf.writeDouble(r.center.z);
            buf.writeDouble(r.velocity.x);
            buf.writeDouble(r.velocity.y);
            buf.writeDouble(r.velocity.z);
            buf.writeDouble(r.dx);
            buf.writeDouble(r.dy);
            buf.writeDouble(r.dz);
            buf.writeDouble(r.volume);
            buf.writeDouble(r.maxDim);
            buf.writeDouble(r.distance);
            buf.writeUtf(r.targetType);
            buf.writeBoolean(r.iffFriend);
        }
        SensorFieldWire.write(buf, pkt.spans, pkt.clutter,
                new com.yourname.radaraddon.sensor.SensorQuality(pkt.budgetExhausted, 0, 1, 1f, pkt.lookDown,
                        pkt.raining, pkt.ducting, pkt.thunderNoise));
        buf.writeFloat(pkt.freqGHz);
        buf.writeFloat(pkt.feedHpbw);
        buf.writeByte(pkt.apW);
        buf.writeByte(pkt.apH);
    }

    public static ScanDataPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        Vec3 radarWorldPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        int radius = buf.readInt();
        boolean jammed = buf.readBoolean();
        boolean powered = buf.readBoolean();
        boolean warmingUp = buf.readBoolean();
        int warmUpTicks = buf.readInt();
        boolean coolingDown = buf.readBoolean();
        int coolDownTicks = buf.readInt();
        String channelShortName = buf.readUtf();
        RadarBand band = RadarBand.fromString(buf.readUtf());
        SearchRadarBlockEntity.RadarMode mode = SearchRadarBlockEntity.RadarMode.valueOf(buf.readUtf());
        float scanAngle = buf.readFloat();
        int bandCd = buf.readInt();
        int ownIff = buf.readVarInt();
        boolean feedOk = buf.readBoolean();
        int aperture = buf.readByte() & 0xFF;
        float beamHalf = buf.readFloat();

        int count = buf.readInt();
        List<ShipScanResult> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long shipId = buf.readLong();
            Vec3 center = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3 velocity = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            double dx = buf.readDouble(), dy = buf.readDouble(), dz = buf.readDouble();
            double volume = buf.readDouble();
            double maxDim = buf.readDouble();
            double distance = buf.readDouble();
            String targetType = buf.readUtf();
            boolean iffFriend = buf.readBoolean();
            list.add(new ShipScanResult(shipId, center, velocity, dx, dy, dz, volume, maxDim, distance, targetType, iffFriend));
        }
        SensorFieldParsed field = SensorFieldWire.read(buf);
        float freqGHz = buf.readFloat();
        float feedHpbw = buf.readFloat();
        int apW = buf.readByte() & 0xFF;
        int apH = buf.readByte() & 0xFF;
        return new ScanDataPacket(pos, radarWorldPos, list, radius, jammed, powered, warmingUp, warmUpTicks,
                coolingDown, coolDownTicks, channelShortName, band, mode, scanAngle, bandCd, ownIff,
                feedOk, aperture, beamHalf, field.spans, field.clutter, field.budgetExhausted, field.lookDown,
                field.raining, field.ducting, field.thunderNoise, freqGHz, feedHpbw, apW, apH);
    }

    public static void handle(ScanDataPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("scanData", ScanDataPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }

    public static ScanDataPacket create(BlockPos pos, Vec3 radarWorldPos, List<ShipScanResult> results,
                                        int radius, boolean jammed, boolean powered,
                                        boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                                        String channelShortName,
                                        RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                                        float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                                        boolean feedOk, int aperture, float beamHalfDeg) {
        return new ScanDataPacket(pos, radarWorldPos, results, radius, jammed, powered,
                warmingUp, warmUpTicks, coolingDown, coolDownTicks, channelShortName,
                radarBand, radarMode, manualScanAngle, bandSwitchCooldown, ownIffCode,
                feedOk, aperture, beamHalfDeg);
    }

    public static ScanDataPacket create(BlockPos pos, Vec3 radarWorldPos, List<ShipScanResult> results,
                                        int radius, boolean jammed, boolean powered,
                                        boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                                        String channelShortName,
                                        RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                                        float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                                        boolean feedOk, int aperture, float beamHalfDeg,
                                        com.yourname.radaraddon.sensor.RadarFrame frame) {
        if (frame == null) {
            return create(pos, radarWorldPos, results, radius, jammed, powered, warmingUp, warmUpTicks,
                    coolingDown, coolDownTicks, channelShortName, radarBand, radarMode, manualScanAngle,
                    bandSwitchCooldown, ownIffCode, feedOk, aperture, beamHalfDeg);
        }
        return new ScanDataPacket(pos, radarWorldPos, results, radius, jammed, powered,
                warmingUp, warmUpTicks, coolingDown, coolDownTicks, channelShortName,
                radarBand, radarMode, manualScanAngle, bandSwitchCooldown, ownIffCode,
                feedOk, aperture, beamHalfDeg, frame.spans, frame.clutter,
                frame.quality.budgetExhausted, frame.quality.lookDown,
                frame.quality.raining, frame.quality.ducting, frame.quality.thunderNoise);
    }

    public static ScanDataPacket create(BlockPos pos, Vec3 radarWorldPos, List<ShipScanResult> results,
                                        int radius, boolean jammed, boolean powered,
                                        boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                                        String channelShortName,
                                        RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                                        float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                                        boolean feedOk, int aperture, float beamHalfDeg,
                                        com.yourname.radaraddon.sensor.RadarFrame frame,
                                        float freqGHz, float feedHpbw, int apW, int apH) {
        if (frame == null) {
            return new ScanDataPacket(pos, radarWorldPos, results, radius, jammed, powered, warmingUp, warmUpTicks,
                    coolingDown, coolDownTicks, channelShortName, radarBand, radarMode, manualScanAngle,
                    bandSwitchCooldown, ownIffCode, feedOk, aperture, beamHalfDeg,
                    List.of(), List.of(), false, false, false, false, false,
                    freqGHz, feedHpbw, apW, apH);
        }
        return new ScanDataPacket(pos, radarWorldPos, results, radius, jammed, powered,
                warmingUp, warmUpTicks, coolingDown, coolDownTicks, channelShortName,
                radarBand, radarMode, manualScanAngle, bandSwitchCooldown, ownIffCode,
                feedOk, aperture, beamHalfDeg, frame.spans, frame.clutter,
                frame.quality.budgetExhausted, frame.quality.lookDown,
                frame.quality.raining, frame.quality.ducting, frame.quality.thunderNoise,
                freqGHz, feedHpbw, apW, apH);
    }

    public static void syncToClients(Level level, BlockPos pos, Vec3 radarWorldPos, List<ShipScanResult> results,
                                     int radius, boolean jammed, boolean powered,
                                     boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                                     String channelShortName,
                                     RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                                     float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                                     boolean feedOk, int aperture, float beamHalfDeg) {
        syncToClients(level, pos, radarWorldPos, results, radius, jammed, powered, warmingUp, warmUpTicks,
                coolingDown, coolDownTicks, channelShortName, radarBand, radarMode, manualScanAngle,
                bandSwitchCooldown, ownIffCode, feedOk, aperture, beamHalfDeg, null);
    }

    public static void syncToClients(Level level, BlockPos pos, Vec3 radarWorldPos, List<ShipScanResult> results,
                                     int radius, boolean jammed, boolean powered,
                                     boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                                     String channelShortName,
                                     RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                                     float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                                     boolean feedOk, int aperture, float beamHalfDeg,
                                     com.yourname.radaraddon.sensor.RadarFrame frame) {
        if (level instanceof ServerLevel sl) {
            RadarAddonNetwork.sendToNearbyPlayers(sl, pos, create(pos, radarWorldPos, results, radius, jammed, powered,
                    warmingUp, warmUpTicks, coolingDown, coolDownTicks, channelShortName,
                    radarBand, radarMode, manualScanAngle, bandSwitchCooldown, ownIffCode,
                    feedOk, aperture, beamHalfDeg, frame));
        }
    }

    public static void syncToClients(Level level, BlockPos pos, Vec3 radarWorldPos, List<ShipScanResult> results,
                                     int radius, boolean jammed, boolean powered,
                                     boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                                     String channelShortName,
                                     RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                                     float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                                     boolean feedOk, int aperture, float beamHalfDeg,
                                     com.yourname.radaraddon.sensor.RadarFrame frame,
                                     float freqGHz, float feedHpbw, int apW, int apH) {
        if (level instanceof ServerLevel sl) {
            RadarAddonNetwork.sendToNearbyPlayers(sl, pos, create(pos, radarWorldPos, results, radius, jammed, powered,
                    warmingUp, warmUpTicks, coolingDown, coolDownTicks, channelShortName,
                    radarBand, radarMode, manualScanAngle, bandSwitchCooldown, ownIffCode,
                    feedOk, aperture, beamHalfDeg, frame, freqGHz, feedHpbw, apW, apH));
        }
    }

    public static void syncToPlayer(net.minecraft.server.level.ServerPlayer player, BlockPos pos, Vec3 radarWorldPos,
                                    List<ShipScanResult> results, int radius, boolean jammed, boolean powered,
                                    boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                                    String channelShortName,
                                    RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                                    float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                                    boolean feedOk, int aperture, float beamHalfDeg) {
        syncToPlayer(player, pos, radarWorldPos, results, radius, jammed, powered, warmingUp, warmUpTicks,
                coolingDown, coolDownTicks, channelShortName, radarBand, radarMode, manualScanAngle,
                bandSwitchCooldown, ownIffCode, feedOk, aperture, beamHalfDeg, null);
    }

    public static void syncToPlayer(net.minecraft.server.level.ServerPlayer player, BlockPos pos, Vec3 radarWorldPos,
                                    List<ShipScanResult> results, int radius, boolean jammed, boolean powered,
                                    boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                                    String channelShortName,
                                    RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                                    float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                                    boolean feedOk, int aperture, float beamHalfDeg,
                                    com.yourname.radaraddon.sensor.RadarFrame frame) {
        RadarAddonNetwork.sendToClient(player, create(pos, radarWorldPos, results, radius, jammed, powered,
                warmingUp, warmUpTicks, coolingDown, coolDownTicks, channelShortName,
                radarBand, radarMode, manualScanAngle, bandSwitchCooldown, ownIffCode,
                feedOk, aperture, beamHalfDeg, frame));
    }

    public static void syncToPlayer(net.minecraft.server.level.ServerPlayer player, BlockPos pos, Vec3 radarWorldPos,
                                    List<ShipScanResult> results, int radius, boolean jammed, boolean powered,
                                    boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                                    String channelShortName,
                                    RadarBand radarBand, SearchRadarBlockEntity.RadarMode radarMode,
                                    float manualScanAngle, int bandSwitchCooldown, int ownIffCode,
                                    boolean feedOk, int aperture, float beamHalfDeg,
                                    com.yourname.radaraddon.sensor.RadarFrame frame,
                                    float freqGHz, float feedHpbw, int apW, int apH) {
        RadarAddonNetwork.sendToClient(player, create(pos, radarWorldPos, results, radius, jammed, powered,
                warmingUp, warmUpTicks, coolingDown, coolDownTicks, channelShortName,
                radarBand, radarMode, manualScanAngle, bandSwitchCooldown, ownIffCode,
                feedOk, aperture, beamHalfDeg, frame, freqGHz, feedHpbw, apW, apH));
    }
}
