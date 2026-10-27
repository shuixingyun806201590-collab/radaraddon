package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AIArtilleryBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Supplier;

public class AIArtilleryConfigPacket {
    public final BlockPos pos;
    public final int detectRange, cooldownTicks, barrageDuration, shellInterval, lockTimeTicks, dropHeight, targetMode;
    public final double spread;
    public final String shellEntityId, shellNbt;

    public AIArtilleryConfigPacket(BlockPos pos, int detectRange, int cooldownTicks, int barrageDuration,
                                    int shellInterval, int lockTimeTicks, int dropHeight, double spread, String shellEntityId, String shellNbt, int targetMode) {
        this.pos = pos; this.detectRange = detectRange; this.cooldownTicks = cooldownTicks;
        this.barrageDuration = barrageDuration; this.shellInterval = shellInterval; this.lockTimeTicks = lockTimeTicks;
        this.dropHeight = dropHeight; this.spread = spread;
        this.shellEntityId = shellEntityId; this.shellNbt = shellNbt; this.targetMode = targetMode;
    }

    public static void encode(AIArtilleryConfigPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos); buf.writeInt(pkt.detectRange); buf.writeInt(pkt.cooldownTicks);
        buf.writeInt(pkt.barrageDuration); buf.writeInt(pkt.shellInterval); buf.writeInt(pkt.lockTimeTicks);
        buf.writeInt(pkt.dropHeight); buf.writeDouble(pkt.spread);
        buf.writeUtf(pkt.shellEntityId, 100); buf.writeUtf(pkt.shellNbt, 500); buf.writeInt(pkt.targetMode);
    }

    public static AIArtilleryConfigPacket decode(FriendlyByteBuf buf) {
        return new AIArtilleryConfigPacket(buf.readBlockPos(), buf.readInt(), buf.readInt(), buf.readInt(),
                buf.readInt(), buf.readInt(), buf.readInt(), buf.readDouble(), buf.readUtf(100), buf.readUtf(500), buf.readInt());
    }

    public static void handle(AIArtilleryConfigPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender(); if (sender == null) return;
            var level = sender.level(); if (level == null || level.isClientSide) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.pos)) return;
            if (!NetworkGuards.isFinite(pkt.spread)) return;
            double spread = Math.max(0.0, Math.min(MAX_SPREAD, pkt.spread));
            if (!allowShellEntity(sender, pkt.shellEntityId)) {
                sender.sendSystemMessage(Component.literal("§c炮弹实体只能是非生物类（弹体/TNT 等）"));
                return;
            }
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof AIArtilleryBlockEntity artillery) {
                artillery.applyConfig(pkt.detectRange, pkt.cooldownTicks, pkt.barrageDuration, pkt.shellInterval,
                        pkt.lockTimeTicks, pkt.dropHeight, spread, pkt.shellEntityId, pkt.shellNbt, pkt.targetMode);
                sender.sendSystemMessage(Component.literal("§aAI炮击方块配置已更新"));
            }
        });
        ctx.get().setPacketHandled(true);
    }

    /** 散布半径上限（格）；防 Infinity/超大值把炮弹刷到远处 */
    private static final double MAX_SPREAD = 512.0;

    /**
     * 客户端可填任意实体 ID：非 OP 只允许 MISC 类（弹体、TNT、掉落方块等），禁止刷生物/Boss。
     * 清理规则与 AIArtilleryBlockEntity#createEntityRobust 一致；空串回落 TNT 放行。
     */
    private static boolean allowShellEntity(ServerPlayer sender, String raw) {
        if (raw == null || raw.isEmpty()) return true;
        if (sender.hasPermissions(2)) return true;
        String cleaned = raw.trim();
        String lower = cleaned.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("/summon ")) {
            cleaned = cleaned.substring(8).trim();
        } else if (lower.startsWith("summon ")) {
            cleaned = cleaned.substring(7).trim();
        }
        cleaned = cleaned.replace("\"", "").replace("'", "");
        ResourceLocation loc = ResourceLocation.tryParse(cleaned);
        if (loc == null) return true; // 无效 ID：方块端创建失败会回落 TNT
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(loc);
        if (type == null || !loc.equals(ForgeRegistries.ENTITY_TYPES.getKey(type))) return false;
        return type.getCategory() == MobCategory.MISC && type != EntityType.PLAYER;
    }
}
