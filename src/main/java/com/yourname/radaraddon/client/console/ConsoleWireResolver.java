package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleCoreBlockEntity;
import com.yourname.radaraddon.console.ConsolePanelBlockEntity;
import com.yourname.radaraddon.console.ConsolePart;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/** 客户端 CRT 解析口的实装（PL-008 D3b）：查面板与核心 BE 后交给 {@link ConsoleCrtWires}。只在渲染线程调用。 */
public final class ConsoleWireResolver implements ConsoleVideoSource.Resolver {

    public static final ConsoleWireResolver INSTANCE = new ConsoleWireResolver();

    private ConsoleWireResolver() {}

    @Override
    @Nullable
    public ConsoleVideoRef video(BlockPos panelPos, ConsolePart part, @Nullable BlockPos corePos) {
        return ConsoleCrtWires.video(part, corePos);
    }

    @Override
    @Nullable
    public Float wired(BlockPos panelPos, ConsolePart part, String port) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || panelPos == null) return null;
        BlockEntity pb = ExistingBlockEntities.get(mc.level, panelPos);
        BlockPos corePos = pb instanceof ConsolePanelBlockEntity panel ? panel.corePos() : null;
        if (corePos == null) return null;
        BlockEntity cb = ExistingBlockEntities.get(mc.level, corePos);
        if (!(cb instanceof ConsoleCoreBlockEntity core)) return null;
        return ConsoleCrtWires.wired(core.graph(), corePos, panelPos, part, port);
    }
}
