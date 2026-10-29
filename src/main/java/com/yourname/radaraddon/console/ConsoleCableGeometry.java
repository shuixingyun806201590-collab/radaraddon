package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * 线缆两端在世界里的位置（相对核心的方块局部坐标，双端共用）：部件端查面板 BE 的面坐标系与部件槽位，核心端查端口座。
 * 端点所在面板未加载 / 部件不在 → null（服务端：不剪；客户端：不画，等补发）。
 */
public final class ConsoleCableGeometry {

    private ConsoleCableGeometry() {}

    /** 端点位置 {x,y,z, nx,ny,nz}（相对核心方块原点）。 */
    @Nullable
    public static double[] endpoint(Level level, ConsoleCoreBlockEntity core, ConsoleCableEnd end) {
        if (end.core()) {
            Direction facing = core.getBlockState().getValue(ConsoleCoreBlock.FACING);
            double[] p = ConsolePortGeometry.coreLocal(facing, end.code());
            double[] n = ConsolePortGeometry.coreNormal(facing, end.code());
            return new double[]{p[0], p[1], p[2], n[0], n[1], n[2]};
        }
        ConsolePanelBlockEntity panel = ConsoleWorld.panel(level, end.pos(core.getBlockPos()));
        if (panel == null) return null;
        ConsolePart part = panel.parts().anchored(end.code());
        if (part == null) return null;
        int slot = ConsolePartPorts.slotIndex(part, end.port());
        if (slot < 0) return null;
        ConsoleFaceFrame f = panel.frame();
        double[] p = ConsolePortGeometry.partLocal(f, part, slot, part.type.ports.size());
        double[] n = ConsolePortGeometry.normal(f);
        return new double[]{p[0] + end.dx(), p[1] + end.dy(), p[2] + end.dz(), n[0], n[1], n[2]};
    }

    /** 折线顶点（相对核心方块原点）；任一端解析不到 → null。 */
    @Nullable
    public static double[] points(Level level, ConsoleCoreBlockEntity core, ConsoleCable cable) {
        double[] a = endpoint(level, core, cable.out());
        double[] b = endpoint(level, core, cable.in());
        if (a == null || b == null) return null;
        boolean straight = !cable.out().core() && !cable.in().core()
                && cable.out().onPanel(cable.in().dx(), cable.in().dy(), cable.in().dz());
        return ConsoleCablePath.points(new double[]{a[0], a[1], a[2]}, new double[]{a[3], a[4], a[5]},
                new double[]{b[0], b[1], b[2]}, new double[]{b[3], b[4], b[5]}, straight);
    }

    /** 端口点（相对核心）供高亮。 */
    @Nullable
    public static double[] portPoint(Level level, ConsoleCoreBlockEntity core, ConsoleCableEnd end) {
        double[] e = endpoint(level, core, end);
        return e == null ? null : new double[]{e[0], e[1], e[2]};
    }

    @Nullable
    public static double[] portPoint(Level level, BlockPos corePos, ConsoleCableEnd end) {
        ConsoleCoreBlockEntity core = ConsoleWorld.core(level, corePos);
        return core == null ? null : portPoint(level, core, end);
    }
}
