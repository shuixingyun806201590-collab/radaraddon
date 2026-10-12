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

    /** 1.5.0beta 只传方位。这里仍带俯仰，但模式改成一个字节，拖雷达图不会再把方块 Y 当成字符串长度。 */
    private static int modeCode(String mode) {
        if (mode == null) return -1;
        return switch (mode) {
            case "TWS" -> 0;
            case "SCR" -> 1;
            case "STT" -> 2;
            case "HMS" -> 3;
            case "SCAN_AUTO" -> 4;
            case "SCAN_MAN" -> 5;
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
                    if ("SCAN_AUTO".equals(pkt.mode) || "SCAN_MAN".equals(pkt.mode)) {
                        radar.setScanAuto("SCAN_AUTO".equals(pkt.mode), sl);
                        return;
                    }
                    AirborneRadarBlockEntity.AirborneMode m = AirborneRadarBlockEntity.AirborneMode.parse(pkt.mode);
                    radar.setMode(m, sl);
                    radar.setScrScan(pkt.scrScanAngle, pkt.scrScanEl, sl);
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
