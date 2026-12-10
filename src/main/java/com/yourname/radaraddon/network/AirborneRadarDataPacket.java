package com.yourname.radaraddon.network;

import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.block.entity.AirborneMissileTrack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class AirborneRadarDataPacket {
    public final BlockPos pos;
    public final Vec3 radarPos;
    public final List<AirborneRadarTarget> targets;
    public final List<Long> lockedShipIds;
    public final long primaryLockedId;
    public final double antennaAngle;
    public final Vec3 targetPos;
    public final Vec3 targetVel;
    public final double targetDistance;
    public final boolean burnThrough;
    public final int threatDirection;
    public final boolean isLocked;
    public final int missileThreatDir;
    public final boolean missileThreatActive;
    public final List<AirborneMissileTrack> missiles;
    public final boolean powered;
    public final AirborneRadarBlockEntity.AirborneMode mode;
    public final float scrScanAngle;
    /** 相控阵扫描俯仰中心。协议 339 起附在包尾。345 起紧跟 scanAuto。 */
    public float scrScanEl;
    public boolean scanAuto;
    /** AR-1 包尾：扫描空域 / 锁定跟踪 / 光电头瞄 / 记忆龄（协议 367）。 */
    public AirborneScanWire scan = AirborneScanWire.EMPTY;
    public final String channelShortName;
    public final List<Long> candidates;
    public final String guidanceMode;
    public final boolean headTrackEnabled;
    @Nullable
    public final BlockPos linkedLaserPod;
    public final List<AirbornePylonSnap> pylons;
    public final boolean aesa;
    public final java.util.List<com.yourname.radaraddon.sensor.RadarSpan> spans;
    public final java.util.List<com.yourname.radaraddon.sensor.ClutterSample> clutter;
    public final boolean budgetExhausted;
    public final boolean lookDown;
    public final boolean raining;
    public final boolean ducting;
    public final boolean thunderNoise;
    public final com.yourname.radaraddon.ew.EwPodSnap ew;

    public AirborneRadarDataPacket(BlockPos pos, Vec3 radarPos,
                                   List<AirborneRadarTarget> targets,
                                   List<Long> lockedShipIds, long primaryLockedId, double antennaAngle,
                                   Vec3 targetPos, Vec3 targetVel, double targetDistance, boolean burnThrough,
                                   int threatDirection, boolean isLocked, int missileThreatDir, boolean missileThreatActive,
                                   List<AirborneMissileTrack> missiles, boolean powered,
                                   AirborneRadarBlockEntity.AirborneMode mode, float scrScanAngle, String channelShortName,
                                   List<Long> candidates, String guidanceMode, boolean headTrackEnabled) {
        this(pos, radarPos, targets, lockedShipIds, primaryLockedId, antennaAngle,
                targetPos, targetVel, targetDistance, burnThrough,
                threatDirection, isLocked, missileThreatDir, missileThreatActive,
                missiles, powered, mode, scrScanAngle, channelShortName,
                candidates, guidanceMode, headTrackEnabled, null, List.of(), false);
    }

    public AirborneRadarDataPacket(BlockPos pos, Vec3 radarPos,
                                   List<AirborneRadarTarget> targets,
                                   List<Long> lockedShipIds, long primaryLockedId, double antennaAngle,
                                   Vec3 targetPos, Vec3 targetVel, double targetDistance, boolean burnThrough,
                                   int threatDirection, boolean isLocked, int missileThreatDir, boolean missileThreatActive,
                                   List<AirborneMissileTrack> missiles, boolean powered,
                                   AirborneRadarBlockEntity.AirborneMode mode, float scrScanAngle, String channelShortName,
                                   List<Long> candidates, String guidanceMode, boolean headTrackEnabled,
                                   @Nullable BlockPos linkedLaserPod) {
        this(pos, radarPos, targets, lockedShipIds, primaryLockedId, antennaAngle,
                targetPos, targetVel, targetDistance, burnThrough,
                threatDirection, isLocked, missileThreatDir, missileThreatActive,
                missiles, powered, mode, scrScanAngle, channelShortName,
                candidates, guidanceMode, headTrackEnabled, linkedLaserPod, List.of(), false);
    }

    public AirborneRadarDataPacket(BlockPos pos, Vec3 radarPos,
                                   List<AirborneRadarTarget> targets,
                                   List<Long> lockedShipIds, long primaryLockedId, double antennaAngle,
                                   Vec3 targetPos, Vec3 targetVel, double targetDistance, boolean burnThrough,
                                   int threatDirection, boolean isLocked, int missileThreatDir, boolean missileThreatActive,
                                   List<AirborneMissileTrack> missiles, boolean powered,
                                   AirborneRadarBlockEntity.AirborneMode mode, float scrScanAngle, String channelShortName,
                                   List<Long> candidates, String guidanceMode, boolean headTrackEnabled,
                                   @Nullable BlockPos linkedLaserPod, List<AirbornePylonSnap> pylons) {
        this(pos, radarPos, targets, lockedShipIds, primaryLockedId, antennaAngle,
                targetPos, targetVel, targetDistance, burnThrough,
                threatDirection, isLocked, missileThreatDir, missileThreatActive,
                missiles, powered, mode, scrScanAngle, channelShortName,
                candidates, guidanceMode, headTrackEnabled, linkedLaserPod, pylons, false);
    }

    public AirborneRadarDataPacket(BlockPos pos, Vec3 radarPos,
                                   List<AirborneRadarTarget> targets,
                                   List<Long> lockedShipIds, long primaryLockedId, double antennaAngle,
                                   Vec3 targetPos, Vec3 targetVel, double targetDistance, boolean burnThrough,
                                   int threatDirection, boolean isLocked, int missileThreatDir, boolean missileThreatActive,
                                   List<AirborneMissileTrack> missiles, boolean powered,
                                   AirborneRadarBlockEntity.AirborneMode mode, float scrScanAngle, String channelShortName,
                                   List<Long> candidates, String guidanceMode, boolean headTrackEnabled,
                                   @Nullable BlockPos linkedLaserPod, List<AirbornePylonSnap> pylons, boolean aesa) {
        this.pos = pos;
        this.radarPos = radarPos;
        this.targets = targets != null ? targets : new ArrayList<>();
        this.lockedShipIds = lockedShipIds != null ? lockedShipIds : new ArrayList<>();
        this.primaryLockedId = primaryLockedId;
        this.antennaAngle = antennaAngle;
        this.targetPos = targetPos;
        this.targetVel = targetVel;
        this.targetDistance = targetDistance;
        this.burnThrough = burnThrough;
        this.threatDirection = threatDirection;
        this.isLocked = isLocked;
        this.missileThreatDir = missileThreatDir;
        this.missileThreatActive = missileThreatActive;
        this.missiles = missiles != null ? missiles : new ArrayList<>();
        this.powered = powered;
        this.mode = mode;
        this.scrScanAngle = scrScanAngle;
        this.channelShortName = channelShortName != null ? channelShortName : "";
        this.candidates = candidates != null ? candidates : new ArrayList<>();
        this.guidanceMode = guidanceMode;
        this.headTrackEnabled = headTrackEnabled;
        this.linkedLaserPod = linkedLaserPod;
        this.pylons = pylons != null ? pylons : new ArrayList<>();
        this.aesa = aesa;
        this.spans = java.util.List.of();
        this.clutter = java.util.List.of();
        this.budgetExhausted = false;
        this.lookDown = false;
        this.raining = false;
        this.ducting = false;
        this.thunderNoise = false;
        this.ew = com.yourname.radaraddon.ew.EwPodSnap.EMPTY;
    }

    public AirborneRadarDataPacket(BlockPos pos, Vec3 radarPos,
                                   List<AirborneRadarTarget> targets,
                                   List<Long> lockedShipIds, long primaryLockedId, double antennaAngle,
                                   Vec3 targetPos, Vec3 targetVel, double targetDistance, boolean burnThrough,
                                   int threatDirection, boolean isLocked, int missileThreatDir, boolean missileThreatActive,
                                   List<AirborneMissileTrack> missiles, boolean powered,
                                   AirborneRadarBlockEntity.AirborneMode mode, float scrScanAngle, String channelShortName,
                                   List<Long> candidates, String guidanceMode, boolean headTrackEnabled,
                                   @Nullable BlockPos linkedLaserPod, List<AirbornePylonSnap> pylons, boolean aesa,
                                   java.util.List<com.yourname.radaraddon.sensor.RadarSpan> spans,
                                   java.util.List<com.yourname.radaraddon.sensor.ClutterSample> clutter,
                                   boolean budgetExhausted, boolean lookDown) {
        this(pos, radarPos, targets, lockedShipIds, primaryLockedId, antennaAngle,
                targetPos, targetVel, targetDistance, burnThrough,
                threatDirection, isLocked, missileThreatDir, missileThreatActive,
                missiles, powered, mode, scrScanAngle, channelShortName,
                candidates, guidanceMode, headTrackEnabled, linkedLaserPod, pylons, aesa,
                spans, clutter, budgetExhausted, lookDown, false, false, false,
                com.yourname.radaraddon.ew.EwPodSnap.EMPTY);
    }

    public AirborneRadarDataPacket(BlockPos pos, Vec3 radarPos,
                                   List<AirborneRadarTarget> targets,
                                   List<Long> lockedShipIds, long primaryLockedId, double antennaAngle,
                                   Vec3 targetPos, Vec3 targetVel, double targetDistance, boolean burnThrough,
                                   int threatDirection, boolean isLocked, int missileThreatDir, boolean missileThreatActive,
                                   List<AirborneMissileTrack> missiles, boolean powered,
                                   AirborneRadarBlockEntity.AirborneMode mode, float scrScanAngle, String channelShortName,
                                   List<Long> candidates, String guidanceMode, boolean headTrackEnabled,
                                   @Nullable BlockPos linkedLaserPod, List<AirbornePylonSnap> pylons, boolean aesa,
                                   java.util.List<com.yourname.radaraddon.sensor.RadarSpan> spans,
                                   java.util.List<com.yourname.radaraddon.sensor.ClutterSample> clutter,
                                   boolean budgetExhausted, boolean lookDown,
                                   com.yourname.radaraddon.ew.EwPodSnap ew) {
        this(pos, radarPos, targets, lockedShipIds, primaryLockedId, antennaAngle,
                targetPos, targetVel, targetDistance, burnThrough,
                threatDirection, isLocked, missileThreatDir, missileThreatActive,
                missiles, powered, mode, scrScanAngle, channelShortName,
                candidates, guidanceMode, headTrackEnabled, linkedLaserPod, pylons, aesa,
                spans, clutter, budgetExhausted, lookDown, false, false, false, ew);
    }

    public AirborneRadarDataPacket(BlockPos pos, Vec3 radarPos,
                                   List<AirborneRadarTarget> targets,
                                   List<Long> lockedShipIds, long primaryLockedId, double antennaAngle,
                                   Vec3 targetPos, Vec3 targetVel, double targetDistance, boolean burnThrough,
                                   int threatDirection, boolean isLocked, int missileThreatDir, boolean missileThreatActive,
                                   List<AirborneMissileTrack> missiles, boolean powered,
                                   AirborneRadarBlockEntity.AirborneMode mode, float scrScanAngle, String channelShortName,
                                   List<Long> candidates, String guidanceMode, boolean headTrackEnabled,
                                   @Nullable BlockPos linkedLaserPod, List<AirbornePylonSnap> pylons, boolean aesa,
                                   java.util.List<com.yourname.radaraddon.sensor.RadarSpan> spans,
                                   java.util.List<com.yourname.radaraddon.sensor.ClutterSample> clutter,
                                   boolean budgetExhausted, boolean lookDown,
                                   boolean raining, boolean ducting, boolean thunderNoise,
                                   com.yourname.radaraddon.ew.EwPodSnap ew) {
        this.pos = pos;
        this.radarPos = radarPos;
        this.targets = targets != null ? targets : new ArrayList<>();
        this.lockedShipIds = lockedShipIds != null ? lockedShipIds : new ArrayList<>();
        this.primaryLockedId = primaryLockedId;
        this.antennaAngle = antennaAngle;
        this.targetPos = targetPos;
        this.targetVel = targetVel;
        this.targetDistance = targetDistance;
        this.burnThrough = burnThrough;
        this.threatDirection = threatDirection;
        this.isLocked = isLocked;
        this.missileThreatDir = missileThreatDir;
        this.missileThreatActive = missileThreatActive;
        this.missiles = missiles != null ? missiles : new ArrayList<>();
        this.powered = powered;
        this.mode = mode;
        this.scrScanAngle = scrScanAngle;
        this.channelShortName = channelShortName != null ? channelShortName : "";
        this.candidates = candidates != null ? candidates : new ArrayList<>();
        this.guidanceMode = guidanceMode;
        this.headTrackEnabled = headTrackEnabled;
        this.linkedLaserPod = linkedLaserPod;
        this.pylons = pylons != null ? pylons : new ArrayList<>();
        this.aesa = aesa;
        this.spans = spans != null ? spans : java.util.List.of();
        this.clutter = clutter != null ? clutter : java.util.List.of();
        this.budgetExhausted = budgetExhausted;
        this.lookDown = lookDown;
        this.raining = raining;
        this.ducting = ducting;
        this.thunderNoise = thunderNoise;
        this.ew = ew != null ? ew : com.yourname.radaraddon.ew.EwPodSnap.EMPTY;
    }

    /** 同一份扫描，面板坐标和方块坐标不是同一把钥匙时用。 */
    public AirborneRadarDataPacket keyed(BlockPos at) {
        if (at == null || at.equals(pos)) return this;
        AirborneRadarDataPacket n = new AirborneRadarDataPacket(at,
                radarPos != null ? radarPos : Vec3.ZERO,
                targets, lockedShipIds, primaryLockedId, antennaAngle,
                targetPos != null ? targetPos : Vec3.ZERO,
                targetVel != null ? targetVel : Vec3.ZERO,
                targetDistance, burnThrough, threatDirection, isLocked, missileThreatDir, missileThreatActive,
                missiles, powered, mode != null ? mode : AirborneRadarBlockEntity.AirborneMode.TWS,
                scrScanAngle, channelShortName, candidates, guidanceMode, headTrackEnabled,
                linkedLaserPod, pylons, aesa, spans, clutter, budgetExhausted, lookDown,
                raining, ducting, thunderNoise, ew);
        n.scrScanEl = scrScanEl;
        n.scanAuto = scanAuto;
        n.scan = scan;
        return n;
    }

    /** 专服先交这一份。没有接触和扫描场，但开机、扇面和扫描角都在，面板不会停在 NO SIGNAL。 */
    public AirborneRadarDataPacket scopeView() {
        AirborneRadarDataPacket n = new AirborneRadarDataPacket(
                pos != null ? pos : BlockPos.ZERO,
                radarPos != null ? radarPos : Vec3.ZERO,
                java.util.List.of(), java.util.List.of(), 0L, antennaAngle,
                Vec3.ZERO, Vec3.ZERO, 0, false,
                threatDirection, false, missileThreatDir, missileThreatActive,
                java.util.List.of(), powered,
                mode != null ? mode : AirborneRadarBlockEntity.AirborneMode.TWS,
                scrScanAngle,
                channelShortName != null ? channelShortName : "",
                java.util.List.of(),
                guidanceMode != null ? guidanceMode : "PROPORTIONAL",
                headTrackEnabled,
                null, java.util.List.of(), aesa);
        n.scrScanEl = scrScanEl;
        n.scanAuto = scanAuto;
        n.scan = scan;
        return n;
    }

    /** 大包写失败或超过 24KB 时改发这份，接触留下，扫描场丢掉。 */
    public AirborneRadarDataPacket slim() {
        java.util.List<AirborneRadarTarget> t = new ArrayList<>();
        if (targets != null) {
            for (AirborneRadarTarget x : targets) {
                if (x == null || x.pos() == null || x.vel() == null) continue;
                t.add(x);
                if (t.size() >= 24) break;
            }
        }
        java.util.List<AirborneMissileTrack> m = new ArrayList<>();
        if (missiles != null) {
            for (AirborneMissileTrack x : missiles) {
                if (x == null || x.id() == null || x.pos() == null || x.vel() == null) continue;
                m.add(x);
                if (m.size() >= 8) break;
            }
        }
        java.util.List<Long> locked = new ArrayList<>();
        if (lockedShipIds != null) {
            for (Long id : lockedShipIds) {
                if (id == null) continue;
                locked.add(id);
                if (locked.size() >= 8) break;
            }
        }
        java.util.List<com.yourname.radaraddon.network.AirbornePylonSnap> racks = java.util.List.of();
        if (pylons != null && !pylons.isEmpty()) {
            java.util.ArrayList<com.yourname.radaraddon.network.AirbornePylonSnap> keep = new java.util.ArrayList<>();
            for (com.yourname.radaraddon.network.AirbornePylonSnap p : pylons) {
                if (p == null) continue;
                keep.add(p);
                if (keep.size() >= 24) break;
            }
            racks = keep;
        }
        AirborneRadarDataPacket n = new AirborneRadarDataPacket(
                pos != null ? pos : BlockPos.ZERO,
                radarPos != null ? radarPos : Vec3.ZERO,
                t, locked, primaryLockedId, antennaAngle,
                targetPos != null ? targetPos : Vec3.ZERO,
                targetVel != null ? targetVel : Vec3.ZERO,
                targetDistance, burnThrough, threatDirection, isLocked, missileThreatDir, missileThreatActive,
                m, powered,
                mode != null ? mode : AirborneRadarBlockEntity.AirborneMode.TWS,
                scrScanAngle, channelShortName, candidates, guidanceMode, headTrackEnabled,
                linkedLaserPod, racks, aesa, java.util.List.of(), java.util.List.of(),
                budgetExhausted, lookDown, raining, ducting, thunderNoise, ew);
        n.scrScanEl = scrScanEl;
        n.scanAuto = scanAuto;
        n.scan = scan;
        return n;
    }

    public static AirborneRadarDataPacket scopeFallback(BlockPos pos, boolean powered, boolean aesa, Vec3 radar) {
        AirborneRadarDataPacket n = new AirborneRadarDataPacket(
                pos != null ? pos : BlockPos.ZERO,
                radar != null ? radar : Vec3.ZERO,
                java.util.List.of(), java.util.List.of(), 0L, 0,
                Vec3.ZERO, Vec3.ZERO, 0, false, -1, false, -1, false,
                java.util.List.of(), powered,
                AirborneRadarBlockEntity.AirborneMode.TWS, 60f, "",
                java.util.List.of(), "PROPORTIONAL", false,
                null, java.util.List.of(), aesa);
        n.scrScanEl = 0f;
        n.scanAuto = true;
        return n;
    }

    public static int measure(AirborneRadarDataPacket pkt) {
        if (pkt == null) return -1;
        io.netty.buffer.ByteBuf raw = io.netty.buffer.Unpooled.buffer();
        FriendlyByteBuf buf = new FriendlyByteBuf(raw);
        try {
            encode(pkt, buf);
            return buf.writerIndex();
        } catch (Throwable t) {
            return -1;
        } finally {
            buf.release();
        }
    }

    /** 菜单槽位里带的那一份。不走模组通道。 */
    public static byte[] toBytes(AirborneRadarDataPacket pkt) {
        if (pkt == null) return new byte[0];
        io.netty.buffer.ByteBuf raw = io.netty.buffer.Unpooled.buffer();
        FriendlyByteBuf buf = new FriendlyByteBuf(raw);
        try {
            encode(pkt, buf);
            byte[] out = new byte[buf.readableBytes()];
            buf.readBytes(out);
            return out;
        } catch (Throwable t) {
            return new byte[0];
        } finally {
            buf.release();
        }
    }

    private static String lastEncodeFail;

    public static void encode(AirborneRadarDataPacket pkt, FriendlyByteBuf buf) {
        int at = buf.writerIndex();
        try {
            writeBody(pkt, buf);
        } catch (Throwable t) {
            buf.writerIndex(at);
            writeBare(pkt, buf);
            noteEncode(t);
        }
    }

    /** 坏目标、空指针、超长字符串都不能把整包丢掉，否则面板会停在 NO SIGNAL。 */
    private static void writeBody(AirborneRadarDataPacket pkt, FriendlyByteBuf buf) {
        BlockPos pos = pkt.pos != null ? pkt.pos : BlockPos.ZERO;
        Vec3 radar = pkt.radarPos != null ? pkt.radarPos : Vec3.ZERO;
        Vec3 tp = pkt.targetPos != null ? pkt.targetPos : Vec3.ZERO;
        Vec3 tv = pkt.targetVel != null ? pkt.targetVel : Vec3.ZERO;
        buf.writeBlockPos(pos);
        buf.writeDouble(radar.x);
        buf.writeDouble(radar.y);
        buf.writeDouble(radar.z);
        List<AirborneRadarTarget> targets = new ArrayList<>();
        if (pkt.targets != null) {
            for (AirborneRadarTarget t : pkt.targets) {
                if (t == null || t.pos() == null || t.vel() == null) continue;
                targets.add(t);
                if (targets.size() >= 96) break;
            }
        }
        buf.writeInt(targets.size());
        for (AirborneRadarTarget t : targets) {
            buf.writeLong(t.shipId());
            buf.writeDouble(t.pos().x);
            buf.writeDouble(t.pos().y);
            buf.writeDouble(t.pos().z);
            buf.writeDouble(t.vel().x);
            buf.writeDouble(t.vel().y);
            buf.writeDouble(t.vel().z);
            buf.writeDouble(t.distance());
            buf.writeBoolean(t.jammed());
            buf.writeBoolean(t.iffFriend());
            buf.writeByte(t.targetDomain);
            buf.writeByte(t.sizeClass);
        }
        List<Long> locked = new ArrayList<>();
        if (pkt.lockedShipIds != null) {
            for (Long id : pkt.lockedShipIds) {
                if (id == null) continue;
                locked.add(id);
                if (locked.size() >= 32) break;
            }
        }
        buf.writeInt(locked.size());
        for (long id : locked) buf.writeLong(id);
        buf.writeLong(pkt.primaryLockedId);
        buf.writeDouble(pkt.antennaAngle);
        buf.writeDouble(tp.x);
        buf.writeDouble(tp.y);
        buf.writeDouble(tp.z);
        buf.writeDouble(tv.x);
        buf.writeDouble(tv.y);
        buf.writeDouble(tv.z);
        buf.writeDouble(pkt.targetDistance);
        buf.writeBoolean(pkt.burnThrough);
        buf.writeInt(pkt.threatDirection);
        buf.writeBoolean(pkt.isLocked);
        buf.writeInt(pkt.missileThreatDir);
        buf.writeBoolean(pkt.missileThreatActive);
        List<AirborneMissileTrack> missiles = new ArrayList<>();
        if (pkt.missiles != null) {
            for (AirborneMissileTrack m : pkt.missiles) {
                if (m == null || m.id() == null || m.pos() == null || m.vel() == null) continue;
                missiles.add(m);
                if (missiles.size() >= 48) break;
            }
        }
        buf.writeInt(missiles.size());
        for (AirborneMissileTrack m : missiles) {
            buf.writeUUID(m.id());
            buf.writeDouble(m.pos().x);
            buf.writeDouble(m.pos().y);
            buf.writeDouble(m.pos().z);
            buf.writeDouble(m.vel().x);
            buf.writeDouble(m.vel().y);
            buf.writeDouble(m.vel().z);
            buf.writeDouble(m.distance());
            buf.writeBoolean(m.friendly());
            buf.writeLong(m.targetShip());
            buf.writeBoolean(m.seekerActive());
            boolean guided = m.aim() != null;
            buf.writeBoolean(guided);
            if (guided) {
                buf.writeDouble(m.aim().x);
                buf.writeDouble(m.aim().y);
                buf.writeDouble(m.aim().z);
            }
        }
        buf.writeBoolean(pkt.powered);
        buf.writeUtf(pkt.mode != null ? pkt.mode.name() : "TWS");
        buf.writeFloat(pkt.scrScanAngle);
        writeUtfCap(buf, pkt.channelShortName, 32);
        List<Long> candidates = new ArrayList<>();
        if (pkt.candidates != null) {
            for (Long id : pkt.candidates) {
                if (id == null) continue;
                candidates.add(id);
                if (candidates.size() >= 64) break;
            }
        }
        buf.writeInt(candidates.size());
        for (long id : candidates) buf.writeLong(id);
        writeUtfCap(buf, pkt.guidanceMode, 16);
        buf.writeBoolean(pkt.headTrackEnabled);
        writeLinked(buf, pkt.linkedLaserPod);
        writePylons(buf, pkt.pylons);
        buf.writeBoolean(pkt.aesa);
        int tail = buf.writerIndex();
        try {
            writeScanTail(pkt, buf);
        } catch (Throwable t) {
            buf.writerIndex(tail);
            writeEmptyTail(buf);
            noteEncode(t);
        }
    }

    /** 挂架和扫描场写失败时，前面的开机、扫描线和接触留着。 */
    private static void writeScanTail(AirborneRadarDataPacket pkt, FriendlyByteBuf buf) {
        List<com.yourname.radaraddon.sensor.RadarSpan> spans = new ArrayList<>();
        if (pkt.spans != null) {
            for (com.yourname.radaraddon.sensor.RadarSpan s : pkt.spans) {
                if (s == null) continue;
                spans.add(s);
                if (spans.size() >= SensorFieldWire.MAX_SPANS) break;
            }
        }
        List<com.yourname.radaraddon.sensor.ClutterSample> clutter = new ArrayList<>();
        if (pkt.clutter != null) {
            for (com.yourname.radaraddon.sensor.ClutterSample c : pkt.clutter) {
                if (c == null) continue;
                clutter.add(c);
                if (clutter.size() >= SensorFieldWire.MAX_CLUTTER) break;
            }
        }
        SensorFieldWire.write(buf, spans, clutter,
                new com.yourname.radaraddon.sensor.SensorQuality(pkt.budgetExhausted, 0, 1, 1f, pkt.lookDown,
                        pkt.raining, pkt.ducting, pkt.thunderNoise));
        com.yourname.radaraddon.ew.EwPodSnap.write(buf, pkt.ew);
        buf.writeFloat(pkt.scrScanEl);
        buf.writeBoolean(pkt.scanAuto);
        AirborneScanWire.write(buf, pkt.scan, writtenTargets(pkt.targets));
    }

    /** 正文实际写出的目标（同样的空位跳过和 96 条上限），记忆龄按这个顺序对齐。 */
    private static List<AirborneRadarTarget> writtenTargets(List<AirborneRadarTarget> all) {
        List<AirborneRadarTarget> out = new ArrayList<>();
        if (all == null) return out;
        for (AirborneRadarTarget t : all) {
            if (t == null || t.pos() == null || t.vel() == null) continue;
            out.add(t);
            if (out.size() >= 96) break;
        }
        return out;
    }

    private static void writeEmptyTail(FriendlyByteBuf buf) {
        SensorFieldWire.write(buf, java.util.List.of(), java.util.List.of(),
                new com.yourname.radaraddon.sensor.SensorQuality(false, 0, 1, 1f, false, false, false, false));
        com.yourname.radaraddon.ew.EwPodSnap.write(buf, com.yourname.radaraddon.ew.EwPodSnap.EMPTY);
        buf.writeFloat(0f);
        buf.writeBoolean(false);
        AirborneScanWire.write(buf, AirborneScanWire.EMPTY, java.util.List.of());
    }

    private static void noteEncode(Throwable t) {
        String msg = String.valueOf(t);
        if (msg.equals(lastEncodeFail)) return;
        lastEncodeFail = msg;
        com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[AirborneRadar] picture encode fell back", t);
    }

    /** 正文写到一半失败时，仍交出一份能画出来的空扫描。 */
    private static void writeBare(AirborneRadarDataPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt != null && pkt.pos != null ? pkt.pos : BlockPos.ZERO);
        Vec3 radar = pkt != null && pkt.radarPos != null ? pkt.radarPos : Vec3.ZERO;
        buf.writeDouble(radar.x);
        buf.writeDouble(radar.y);
        buf.writeDouble(radar.z);
        buf.writeInt(0);
        buf.writeInt(0);
        buf.writeLong(0L);
        buf.writeDouble(0);
        for (int i = 0; i < 6; i++) buf.writeDouble(0);
        buf.writeDouble(0);
        buf.writeBoolean(false);
        buf.writeInt(-1);
        buf.writeBoolean(false);
        buf.writeInt(-1);
        buf.writeBoolean(false);
        buf.writeInt(0);
        buf.writeBoolean(pkt != null && pkt.powered);
        buf.writeUtf("TWS");
        buf.writeFloat(0f);
        buf.writeUtf("", 32);
        buf.writeInt(0);
        buf.writeUtf("", 16);
        buf.writeBoolean(false);
        buf.writeBoolean(false);
        buf.writeByte(0);
        buf.writeBoolean(pkt != null && pkt.aesa);
        writeEmptyTail(buf);
    }

    public static AirborneRadarDataPacket decode(FriendlyByteBuf buf) {
        int at = buf.readerIndex();
        try {
            AirborneRadarDataPacket pkt = decodeBody(buf);
            drain(buf);
            return pkt;
        } catch (Throwable t) {
            noteEncode(t);
            buf.readerIndex(at);
            BlockPos pos = BlockPos.ZERO;
            try {
                pos = buf.readBlockPos();
            } catch (Throwable ignored) {
            }
            drain(buf);
            return bareView(pos);
        }
    }

    /** 读完后缓冲区里不能剩字节，否则这包会被丢掉，面板停在 NO SIGNAL。 */
    private static void drain(FriendlyByteBuf buf) {
        int n = buf.readableBytes();
        if (n > 0) buf.skipBytes(n);
    }

    /** 后半段坏了也要交出一份能画的扫描，面板才不会停在 NO SIGNAL。 */
    private static AirborneRadarDataPacket bareView(BlockPos pos) {
        AirborneRadarDataPacket pkt = new AirborneRadarDataPacket(
                pos != null ? pos : BlockPos.ZERO, Vec3.ZERO, java.util.List.of(),
                java.util.List.of(), 0L, 0, Vec3.ZERO, Vec3.ZERO, 0, false,
                -1, false, -1, false, java.util.List.of(), true,
                AirborneRadarBlockEntity.AirborneMode.TWS, 0f, "",
                java.util.List.of(), "PROPORTIONAL", false);
        pkt.scrScanEl = 0f;
        pkt.scanAuto = false;
        return pkt;
    }

    private static AirborneRadarDataPacket decodeBody(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        Vec3 radarPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        int tCount = bounded(buf, 96);
        List<AirborneRadarTarget> targets = new ArrayList<>();
        for (int i = 0; i < tCount; i++) {
            long sid = buf.readLong();
            Vec3 p = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3 v = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            double d = buf.readDouble();
            boolean j = buf.readBoolean();
            boolean iff = buf.readBoolean();
            int domain = buf.readUnsignedByte(), size = buf.readUnsignedByte();
            targets.add(new AirborneRadarTarget(sid, p, v, d, j, iff).withClassification(domain, size));
        }
        int lCount = bounded(buf, 32);
        List<Long> locked = new ArrayList<>();
        for (int i = 0; i < lCount; i++) locked.add(buf.readLong());
        long primary = buf.readLong();
        double ant = buf.readDouble();
        Vec3 tp = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3 tv = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        double dist = buf.readDouble();
        boolean bt = buf.readBoolean();
        int td = buf.readInt();
        boolean il = buf.readBoolean();
        int mtd = buf.readInt();
        boolean mta = buf.readBoolean();
        int mCount = bounded(buf, 48);
        List<AirborneMissileTrack> missiles = new ArrayList<>();
        for (int i = 0; i < mCount; i++) {
            var id = buf.readUUID();
            Vec3 mp = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3 mv = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            double md = buf.readDouble();
            boolean friendly = buf.readBoolean();
            long aim = buf.readLong();
            boolean active = buf.readBoolean();
            boolean guided = buf.readBoolean();
            Vec3 aimPos = null;
            if (guided) {
                aimPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            }
            missiles.add(new AirborneMissileTrack(id, mp, mv, md, friendly, aim, active, aimPos));
        }
        boolean pwr = buf.readBoolean();
        AirborneRadarBlockEntity.AirborneMode mode;
        try {
            mode = AirborneRadarBlockEntity.AirborneMode.parse(buf.readUtf());
        } catch (Exception e) {
            mode = AirborneRadarBlockEntity.AirborneMode.TWS;
        }
        float scr = buf.readFloat();
        String ch = buf.readUtf(32);
        int cCount = bounded(buf, 64);
        List<Long> candidates = new ArrayList<>();
        for (int i = 0; i < cCount; i++) candidates.add(buf.readLong());
        String guidanceMode = buf.readUtf(16);
        boolean headTrackEnabled = buf.readBoolean();
        BlockPos linkedPod = null;
        List<AirbornePylonSnap> pylons = new ArrayList<>();
        boolean aesa = false;
        SensorFieldParsed field = new SensorFieldParsed(java.util.List.of(), java.util.List.of(), false, false);
        com.yourname.radaraddon.ew.EwPodSnap ew = com.yourname.radaraddon.ew.EwPodSnap.EMPTY;
        float scanEl = 0f;
        boolean scanAuto = false;
        AirborneScanWire scanWire = AirborneScanWire.EMPTY;
        int[] ages = new int[targets.size()];
        float[] qualities = new float[targets.size()];
        int[] trackStates = new int[targets.size()];
        java.util.Arrays.fill(trackStates, 3);
        int[] captureStates = new int[targets.size()];
        java.util.Arrays.fill(captureStates, com.yourname.radaraddon.radar.AirborneCaptureState.LOST);
        float[] captureProgress = new float[targets.size()];
        float[] positionErrors = new float[targets.size()];
        float[] velocityErrors = new float[targets.size()];
        java.util.Arrays.fill(positionErrors, com.yourname.radaraddon.radar.AirborneCaptureState.MAX_POSITION_ERROR);
        java.util.Arrays.fill(velocityErrors, com.yourname.radaraddon.radar.AirborneCaptureState.MAX_VELOCITY_ERROR);
        try {
            linkedPod = buf.readBoolean() ? buf.readBlockPos() : null;
            int pn = buf.readUnsignedByte();
            int lim = Math.min(AirbornePylonSnap.MAX, pn);
            for (int i = 0; i < lim; i++) {
                try {
                    pylons.add(AirbornePylonSnap.read(buf));
                } catch (Throwable bad) {
                    break;
                }
            }
            if (pylons.size() == lim) {
                for (int i = lim; i < pn; i++) AirbornePylonSnap.skip(buf);
                aesa = buf.readBoolean();
                field = SensorFieldWire.read(buf);
                ew = com.yourname.radaraddon.ew.EwPodSnap.read(buf);
                scanEl = buf.readFloat();
                if (buf.readableBytes() > 0) scanAuto = buf.readBoolean();
                if (buf.readableBytes() > 0) scanWire = AirborneScanWire.read(buf, ages, qualities, trackStates,
                        captureStates, captureProgress, positionErrors, velocityErrors);
            }
        } catch (Throwable ignored) {
            // 挂架段坏了也要把已经读到的扫描画面交出去
        }
        AirborneRadarDataPacket pkt = new AirborneRadarDataPacket(pos, radarPos, targets, locked, primary, ant,
                tp, tv, dist, bt, td, il, mtd, mta, missiles, pwr, mode, scr, ch, candidates, guidanceMode, headTrackEnabled,
                linkedPod, pylons, aesa, field.spans, field.clutter, field.budgetExhausted, field.lookDown,
                field.raining, field.ducting, field.thunderNoise, ew);
        pkt.scrScanEl = scanEl;
        pkt.scanAuto = scanAuto;
        pkt.scan = scanWire;
        for (int i = 0; i < targets.size() && i < ages.length; i++) {
            targets.set(i, targets.get(i).withObservation(ages[i], qualities[i], trackStates[i],
                    captureStates[i], captureProgress[i], positionErrors[i], velocityErrors[i]));
        }
        return pkt;
    }

    private static int bounded(FriendlyByteBuf buf, int max) {
        int n = buf.readInt();
        if (n < 0 || n > max) throw new IllegalStateException("count " + n);
        return n;
    }

    private static void writeUtfCap(FriendlyByteBuf buf, String s, int max) {
        if (s == null) s = "";
        if (s.length() > max) s = s.substring(0, max);
        int cap = max * 3;
        while (!s.isEmpty() && s.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > cap) {
            s = s.substring(0, s.length() - 1);
        }
        buf.writeUtf(s, max);
    }

    /** 光电吊舱坐标写失败就当没有，不能把后面的挂架和扫描段错位。 */
    private static void writeLinked(FriendlyByteBuf buf, @Nullable BlockPos linked) {
        if (linked == null) {
            buf.writeBoolean(false);
            return;
        }
        io.netty.buffer.ByteBuf raw = io.netty.buffer.Unpooled.buffer();
        FriendlyByteBuf tmp = new FriendlyByteBuf(raw);
        try {
            tmp.writeBoolean(true);
            tmp.writeBlockPos(linked);
            buf.writeBytes(tmp);
        } catch (Throwable ignored) {
            buf.writeBoolean(false);
        } finally {
            tmp.release();
        }
    }

    /** 单个挂架写失败就跳过。空列表也要写出 0，客户端才能继续读 AESA/扫描。 */
    private static void writePylons(FriendlyByteBuf buf, List<AirbornePylonSnap> pylons) {
        io.netty.buffer.ByteBuf raw = io.netty.buffer.Unpooled.buffer();
        FriendlyByteBuf tmp = new FriendlyByteBuf(raw);
        int wrote = 0;
        try {
            int n = pylons == null ? 0 : Math.min(AirbornePylonSnap.MAX, pylons.size());
            for (int i = 0; i < n && wrote < AirbornePylonSnap.MAX; i++) {
                AirbornePylonSnap s = pylons.get(i);
                if (s == null || s.pos == null) continue;
                int at = tmp.writerIndex();
                try {
                    AirbornePylonSnap.write(tmp, s);
                    wrote++;
                } catch (Throwable ignored) {
                    tmp.writerIndex(at);
                }
            }
            buf.writeByte(wrote);
            buf.writeBytes(tmp);
        } finally {
            tmp.release();
        }
    }

    public static void handle(AirborneRadarDataPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("airborneRadarData", AirborneRadarDataPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
