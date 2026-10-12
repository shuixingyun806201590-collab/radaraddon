package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirshipHelmConsoleBlockEntity;
import com.yourname.radaraddon.ship.AirshipForceBus;
import com.yourname.radaraddon.ship.AirshipFormationBus;
import com.yourname.radaraddon.ship.AirshipRotorScan;
import com.yourname.radaraddon.ship.ShipBridgeControls;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 驾驶台 / 墙屏 HELM 指令。
 * <ul>
 *   <li>0/1 thrust/pivot</li>
 *   <li>2/3/4/5 高度</li>
 *   <li>6 全桨 AUTO</li>
 *   <li>7 总距：≥0 设 0..1000；−1 清除手动</li>
 *   <li>8 扶正：0 切换 / 1 开 / 2 关</li>
 *   <li>9 加力切换</li>
 *   <li>10 爬升交战（优势高度）</li>
 *   <li>11 俯仰 −1000..1000</li>
 *   <li>12 编队频道 0..15</li>
 *   <li>13 滚转 −1000..1000</li>
 *   <li>14 姿态摇杆：高 16 位俯仰 milli，低 16 位滚转 milli（各 −1000..1000 偏移 +1000 编码）</li>
 * </ul>
 */
public class AirshipHelmAdjustPacket {
    public static final int MODE_THRUST = 0;
    public static final int MODE_PIVOT = 1;
    public static final int MODE_ALT_ABS = 2;
    public static final int MODE_ALT_DELTA = 3;
    public static final int MODE_ALT_AUTO = 4;
    public static final int MODE_ALT_HOLD = 5;
    public static final int MODE_ALL_ROTORS_AUTO = 6;
    public static final int MODE_COLLECTIVE = 7;
    public static final int MODE_STABILIZE = 8;
    public static final int MODE_BOOST = 9;
    public static final int MODE_ENGAGE_ALT = 10;
    public static final int MODE_PITCH = 11;
    public static final int MODE_FORMATION_CH = 12;
    public static final int MODE_ROLL = 13;
    public static final int MODE_ATTITUDE = 14;
    /** 目标航向：valueMilli = 度×10（0..3600） */
    public static final int MODE_HEADING_ABS = 15;

    public final BlockPos pos;
    public final int mode;
    public final int valueMilli;

    public AirshipHelmAdjustPacket(BlockPos pos, int mode, int valueMilli) {
        this.pos = pos;
        this.mode = mode;
        this.valueMilli = valueMilli;
    }

    public static void encode(AirshipHelmAdjustPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.pos);
        b.writeVarInt(p.mode);
        b.writeInt(p.valueMilli);
    }

    public static AirshipHelmAdjustPacket decode(FriendlyByteBuf b) {
        return new AirshipHelmAdjustPacket(b.readBlockPos(), b.readVarInt(), b.readInt());
    }

    public static void handle(AirshipHelmAdjustPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer s = ctx.get().getSender();
            if (s == null) return;
            var level = s.serverLevel();
            if (!ShipBlockAccess.isPlayerNear(s, level, p.pos, 16.0)) return;

            Object ship = VsPhysics.shipAt(level, p.pos);
            long shipId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);

            BlockEntity be = level.getBlockEntity(p.pos);
            AirshipHelmConsoleBlockEntity console =
                    be instanceof AirshipHelmConsoleBlockEntity c ? c : null;

            if (p.mode == MODE_THRUST) {
                double v = Math.max(-1.0, Math.min(1.0, p.valueMilli / 1000.0));
                ShipBridgeControls.applyThrust(level, p.pos, v);
                return;
            }
            if (p.mode == MODE_PIVOT) {
                double v = Math.max(-1.0, Math.min(1.0, p.valueMilli / 1000.0));
                AirshipForceBus.clearHeadingHold(shipId);
                ShipBridgeControls.applyPivot(level, p.pos, v);
                return;
            }
            if (p.mode == MODE_ALL_ROTORS_AUTO) {
                if (console != null) {
                    console.enableAllRotorsAuto();
                } else {
                    AirshipRotorScan.enableAllAuto(level, p.pos);
                }
                return;
            }
            if (p.mode == MODE_COLLECTIVE) {
                if (shipId <= 0L) return;
                if (p.valueMilli < 0) {
                    AirshipForceBus.clearManualCollective(shipId);
                } else {
                    AirshipForceBus.setManualCollective(shipId, Mth.clamp(p.valueMilli / 1000f, 0f, 1f));
                }
                return;
            }

            if (shipId <= 0L) return;

            switch (p.mode) {
                case MODE_ALT_ABS -> {
                    double y = p.valueMilli / 10.0;
                    AirshipForceBus.setAltitudeTarget(shipId, ship, y);
                    if (console != null) console.setAltitudeTarget(y);
                }
                case MODE_ALT_DELTA -> {
                    AirshipForceBus.adjustAltitude(shipId, ship, p.valueMilli);
                    if (console != null) console.adjustAltitude(p.valueMilli);
                }
                case MODE_ALT_AUTO -> {
                    if (p.valueMilli == 1) {
                        AirshipForceBus.setAltitudeAuto(shipId, ship, true);
                        if (console != null) console.setAltitudeAuto(true);
                    } else if (p.valueMilli == 2) {
                        AirshipForceBus.setAltitudeAuto(shipId, ship, false);
                        if (console != null) console.setAltitudeAuto(false);
                    } else {
                        AirshipForceBus.toggleAltitudeAuto(shipId, ship);
                        if (console != null) console.toggleAltitudeAuto();
                    }
                }
                case MODE_ALT_HOLD -> {
                    AirshipForceBus.holdAltitudeHere(shipId, ship);
                    if (console != null) console.holdAltitudeHere();
                }
                case MODE_STABILIZE -> {
                    if (p.valueMilli == 1) AirshipForceBus.setStabilize(shipId, ship, true);
                    else if (p.valueMilli == 2) AirshipForceBus.setStabilize(shipId, ship, false);
                    else AirshipForceBus.toggleStabilize(shipId, ship);
                }
                case MODE_BOOST -> AirshipForceBus.toggleBoost(shipId, ship);
                case MODE_ENGAGE_ALT -> {
                    double off = p.valueMilli != 0 ? p.valueMilli : AirshipForceBus.ENGAGE_ALT_OFFSET;
                    AirshipForceBus.engageAltitudeAdvantage(shipId, ship, off);
                    if (console != null) {
                        console.setAltitudeTarget(AirshipForceBus.peekAltitude(shipId)[0]);
                        console.setAltitudeAuto(true);
                    }
                }
                case MODE_PITCH -> {
                    double v = Math.max(-1.0, Math.min(1.0, p.valueMilli / 1000.0));
                    AirshipForceBus.setPitch(shipId, ship, v);
                }
                case MODE_ROLL -> {
                    double v = Math.max(-1.0, Math.min(1.0, p.valueMilli / 1000.0));
                    AirshipForceBus.setRoll(shipId, ship, v);
                }
                case MODE_ATTITUDE -> {
                    // 编码：((pitchMilli+1000)<<16) | (rollMilli+1000)
                    int packed = p.valueMilli;
                    int pitchMilli = ((packed >>> 16) & 0xFFFF) - 1000;
                    int rollMilli = (packed & 0xFFFF) - 1000;
                    double pitch = Mth.clamp(pitchMilli / 1000.0, -1.0, 1.0);
                    double roll = Mth.clamp(rollMilli / 1000.0, -1.0, 1.0);
                    AirshipForceBus.setAttitudeFromStick(shipId, ship, pitch, roll);
                }
                case MODE_HEADING_ABS -> {
                    if (p.valueMilli < 0) {
                        AirshipForceBus.clearHeadingHold(shipId);
                        ShipBridgeControls.applyPivot(level, p.pos, 0);
                    } else {
                        double deg = (p.valueMilli / 10.0) % 360.0;
                        if (deg < 0) deg += 360.0;
                        AirshipForceBus.setHeadingTarget(shipId, ship, deg);
                        double piv = AirshipForceBus.tickHeadingHold(shipId, ship);
                        if (!Double.isNaN(piv)) {
                            ShipBridgeControls.applyPivot(level, p.pos, piv);
                        }
                    }
                }
                case MODE_FORMATION_CH -> {
                    int ch = Mth.clamp(p.valueMilli, 0, 15);
                    if (console != null) console.setFormationChannel(ch);
                    else AirshipFormationBus.join(shipId, ch);
                }
                default -> {
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
