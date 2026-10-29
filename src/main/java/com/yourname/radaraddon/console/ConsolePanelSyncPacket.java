package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * 包 2（S2C，TK-007 3.8）：一块面板的 CorePos 与全部 Parts。D1 骨架：Parts 原样 NBT；
 * D2a 换成紧凑编码时升 {@link ConsoleNetwork#PROTOCOL}。
 */
public final class ConsolePanelSyncPacket {

    public final BlockPos pos;
    @Nullable
    public final BlockPos core;
    public final ListTag parts;

    public ConsolePanelSyncPacket(BlockPos pos, @Nullable BlockPos core, ListTag parts) {
        this.pos = pos;
        this.core = core;
        this.parts = parts == null ? new ListTag() : parts;
    }

    public static ConsolePanelSyncPacket of(ConsolePanelBlockEntity panel) {
        return new ConsolePanelSyncPacket(panel.getBlockPos(), panel.corePos(), panel.rawParts().copy());
    }

    public static void encode(ConsolePanelSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeBoolean(p.core != null);
        if (p.core != null) buf.writeBlockPos(p.core);
        CompoundTag t = new CompoundTag();
        if (!p.parts.isEmpty()) t.put("P", p.parts);
        buf.writeNbt(t);
    }

    public static ConsolePanelSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        BlockPos core = buf.readBoolean() ? buf.readBlockPos() : null;
        CompoundTag t = buf.readNbt();
        ListTag parts = t == null ? new ListTag() : t.getList("P", Tag.TAG_COMPOUND);
        return new ConsolePanelSyncPacket(pos, core, parts);
    }

    public static void handle(ConsolePanelSyncPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.console.ConsoleClientHooks.panelSync(p)));
        ctx.get().setPacketHandled(true);
    }
}
