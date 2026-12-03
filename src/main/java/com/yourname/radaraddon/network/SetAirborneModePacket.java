package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SetAirborneModePacket {
    public final BlockPos pos;
    public final String mode;
    public final float scrScanAngle;
    public final float scrScanEl;
    public final boolean quiet;

    public SetAirborneModePacket(BlockPos pos, String mode, float scrScanAngle) {
        this(pos, mode, scrScanAngle, 0f, false);
    }

    public SetAirborneModePacket(BlockPos pos, String mode, float scrScanAngle, boolean quiet) {
        this(pos, mode, scrScanAngle, 0f, quiet);
    }

    public SetAirborneModePacket(BlockPos pos, String mode, float scrScanAngle, float scrScanEl, boolean quiet) {
        this.pos = pos;
        this.mode = mode;
        this.scrScanAngle = scrScanAngle;
        this.scrScanEl = scrScanEl;
        this.quiet = quiet;
    }

    public static void encode(SetAirborneModePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeByte(modeCode(pkt.mode));
        buf.writeFloat(pkt.scrScanAngle);
        buf.writeFloat(pkt.scrScanEl);
        buf.writeBoolean(pkt.quiet);
    }

    public static SetAirborneModePacket decode(FriendlyByteBuf buf) {
        try {
            if (buf.readableBytes() < 18) return discarded();
            BlockPos pos = buf.readBlockPos();
            String mode = modeName(buf.readByte());
            float az = buf.readFloat();
            float el = buf.readFloat();
            boolean quiet = buf.readBoolean();
            if (mode.isEmpty()) return discarded();
            return new SetAirborneModePacket(pos, mode, az, el, quiet);
        } catch (Throwable ignored) {
            return discarded();
        }
    }

    /**
     * 1.5.0beta 只传方位。这里仍带俯仰，但模式改成一个字节，拖雷达图不会再把方块 Y 当成字符串长度。
     * 协议 367（AR-1）：6/7 = 光电头瞄开/关；8 = 扫描空域，scrScanAngle/scrScanEl 当方位半宽/俯仰半高。
     * 协议 369（VW-1）：9 = 起落架手柄切换（本雷达所在船，见 HudGearLever），两个 float 忽略。
     * 协议 370（VW-1）：10 = 机轮刹车（scrScanAngle &gt; 0.5 按住续期 / 否则松开），11 = 停机刹车切换。
     * 协议 371（EM-1）：12 = 弹射键（本雷达所在飞机挂着的弹射器发令，见 CatapultHud），两个 float 忽略。
     * 协议 375（AIR-GND-1）：13 = HUD 选中挂架类别（scrScanAngle = AirTargetRule.WEAPON_* 0/1/2），见 HudWeaponClassSync。
     */
    private static int modeCode(String mode) {
        if (mode == null) return -1;
        return switch (mode) {
            case "TWS" -> 0;
            case "SCR" -> 1;
            case "STT" -> 2;
            case "HMS" -> 3;
            case "SCAN_AUTO" -> 4;
            case "SCAN_MAN" -> 5;
            case "EO_AIM_ON" -> 6;
            case "EO_AIM_OFF" -> 7;
            case "VOL" -> 8;
            case "GEAR" -> 9;
            case "BRAKE" -> 10;
            case "PARK" -> 11;
            case "CAT" -> 12;
            case "WPN" -> 13;
            case "RESET_SEARCH" -> 14;
            default -> -1;
        };
    }

    private static String modeName(int code) {
        return switch (code) {
            case 0 -> "TWS";
            case 1 -> "SCR";
            case 2 -> "STT";
            case 3 -> "HMS";
            case 4 -> "SCAN_AUTO";
            case 5 -> "SCAN_MAN";
            case 6 -> "EO_AIM_ON";
            case 7 -> "EO_AIM_OFF";
            case 8 -> "VOL";
            case 9 -> "GEAR";
            case 10 -> "BRAKE";
            case 11 -> "PARK";
            case 12 -> "CAT";
            case 13 -> "WPN";
            case 14 -> "RESET_SEARCH";
            default -> "";
        };
    }

    private static SetAirborneModePacket discarded() {
        return new SetAirborneModePacket(BlockPos.ZERO, "", 0f, 0f, true);
    }

    public static void handle(SetAirborneModePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (pkt.pos == null || pkt.mode == null || pkt.mode.isEmpty()) return;
            try {
                BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.radarAction(sender, pkt.pos);
                if (!(be instanceof AirborneRadarBlockEntity)) {
                    AirborneRadarBlockEntity held = AirborneRadarBlockEntity.heldFor(sender.getUUID());
                    if (held != null) be = held;
                }
                boolean held = be instanceof AirborneRadarBlockEntity radarBe
                        && radarBe == AirborneRadarBlockEntity.heldFor(sender.getUUID());
                if (!held && !com.yourname.radaraddon.world.ExistingBlockEntities.radarActionNear(sender, pkt.pos, be)) {
                    return;
                }
                if (be instanceof AirborneRadarBlockEntity radar
                        && be.getLevel() instanceof net.minecraft.server.level.ServerLevel sl) {
                    if ("RESET_SEARCH".equals(pkt.mode)) {
                        radar.resetSearch(sl);
                        if (!pkt.quiet) sender.sendSystemMessage(Component.literal("§a已恢复本型号默认宽域搜索"));
                        return;
                    }
                    if ("SCAN_AUTO".equals(pkt.mode) || "SCAN_MAN".equals(pkt.mode)) {
                        radar.setScanAuto("SCAN_AUTO".equals(pkt.mode), sl);
                        return;
                    }
                    if ("EO_AIM_ON".equals(pkt.mode) || "EO_AIM_OFF".equals(pkt.mode)) {
                        radar.setEoAim("EO_AIM_ON".equals(pkt.mode), sl, sender);
                        return;
                    }
                    if ("GEAR".equals(pkt.mode)) {
                        com.yourname.radaraddon.vehicle.wheel.HudGearLever.toggle(sender, radar);
                        return;
                    }
                    if ("BRAKE".equals(pkt.mode)) {
                        com.yourname.radaraddon.vehicle.wheel.HudGearLever.brake(sender, radar, pkt.scrScanAngle > 0.5f);
                        return;
                    }
                    if ("PARK".equals(pkt.mode)) {
                        com.yourname.radaraddon.vehicle.wheel.HudGearLever.park(sender, radar);
                        return;
                    }
                    if ("WPN".equals(pkt.mode)) {
                        if (Float.isFinite(pkt.scrScanAngle)) radar.setSelectedWeapon(Math.round(pkt.scrScanAngle));
                        return;
                    }
                    if ("CAT".equals(pkt.mode)) {
                        com.yourname.radaraddon.vehicle.catapult.CatapultHud.fire(sender, radar);
                        return;
                    }
                    if ("VOL".equals(pkt.mode)) {
                        if (Float.isFinite(pkt.scrScanAngle) && Float.isFinite(pkt.scrScanEl)) {
                            radar.setScanVolume(pkt.scrScanAngle, pkt.scrScanEl, sl);
                        }
                        return;
                    }
                    if (!Float.isFinite(pkt.scrScanAngle) || !Float.isFinite(pkt.scrScanEl)) return;
                    AirborneRadarBlockEntity.AirborneMode m = AirborneRadarBlockEntity.AirborneMode.parse(pkt.mode);
                    radar.setMode(m, sl);
                    // Mode buttons resend the current centre; only a real slew marks the centre as the player's.
                    boolean slewed = Math.abs(com.yourname.radaraddon.radar.ScanContext.normalizeAngle(
                            pkt.scrScanAngle - radar.getScrScanAngle())) > 0.05
                            || Math.abs(pkt.scrScanEl - radar.getScrScanEl()) > 0.05f;
                    if (slewed) radar.setScrScan(pkt.scrScanAngle, pkt.scrScanEl, sl);
                    if (!pkt.quiet) {
                        sender.sendSystemMessage(Component.literal("§a机载雷达已切换至 " + m.name() + " 模式"));
                    }
                }
            } catch (Throwable t) {
                com.yourname.radaraddon.RadarAddonLog.warn("[AirborneRadar] scan slew " + t.getClass().getSimpleName());
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
