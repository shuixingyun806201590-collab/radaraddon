package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleCoreBlockEntity;
import com.yourname.radaraddon.console.ConsoleCoreSyncPacket;
import com.yourname.radaraddon.console.ConsolePanelBlockEntity;
import com.yourname.radaraddon.console.ConsolePanelSyncPacket;
import com.yourname.radaraddon.network.AntennaDirectoryPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;

/** 客户端收包落地。只写已存在的 BE；不存在（区块还没到）就丢，等下次追踪补发。 */
public final class ConsoleClientHooks {

    private ConsoleClientHooks() {}

    public static void panelSync(ConsolePanelSyncPacket p) {
        if (Minecraft.getInstance().level == null) return;
        BlockEntity be = Minecraft.getInstance().level.getChunkAt(p.pos).getBlockEntity(p.pos);
        if (be instanceof ConsolePanelBlockEntity panel) panel.applySync(p.core, p.parts);
    }

    public static void coreSync(ConsoleCoreSyncPacket p) {
        if (Minecraft.getInstance().level == null) return;
        BlockEntity be = Minecraft.getInstance().level.getChunkAt(p.pos).getBlockEntity(p.pos);
        if (be instanceof ConsoleCoreBlockEntity core) core.applySync(p.members);
    }

    /** 主通道天线名录包落到核心面板（ClientPacketHooks.antennaDirectory 转来）。 */
    public static boolean antennaDirectory(AntennaDirectoryPacket pkt) {
        if (Minecraft.getInstance().screen instanceof ConsoleCoreScreen s
                && s.getMenu().getBlockPos().equals(pkt.console)) {
            s.updateAntennaDirectory(pkt);
            return true;
        }
        return false;
    }
}
