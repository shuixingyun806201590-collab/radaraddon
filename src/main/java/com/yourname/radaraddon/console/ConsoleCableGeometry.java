package com.yourname.radaraddon.console;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * 线缆两端在世界里的位置（相对核心的方块局部坐标，双端共用）：部件端查面板 BE 的面坐标系与部件槽位，核心端查端口座。
 * 端点所在面板未加载 / 部件不在 → null（服务端：不剪；客户端：不画，等补发）。
 * A3：{@link #points} = 背面实际走线（{@link ConsoleCablePath#route}），{@link #ghostPoints} = 正面接线示意（旧悬链）。
 */
public final class ConsoleCableGeometry {

    private ConsoleCableGeometry() {}

    /** 端点位置 {x,y,z, nx,ny,nz}（相对核心方块原点）。 */
    @Nullable
    public static double[] endpoint(Level level, ConsoleCoreBlockEntity core, ConsoleCableEnd end) {
        ConsoleCablePath.End e = end(level, core, end);
        return e == null ? null : new double[]{e.port()[0], e.port()[1], e.port()[2], e.normal()[0], e.normal()[1], e.normal()[2]};
    }

    /** 端点 + 所在方块 + 穿出方向（竖板 / 斜台 = 背后；台面 / 核心 = 下）。 */
    @Nullable
    public static ConsoleCablePath.End end(Level level, ConsoleCoreBlockEntity core, ConsoleCableEnd end) {
        if (end.core()) {
            Direction facing = core.getBlockState().getValue(ConsoleCoreBlock.FACING);
            double[] p = ConsolePortGeometry.coreLocal(facing, end.code());
            double[] n = ConsolePortGeometry.coreNormal(facing, end.code());
            return new ConsoleCablePath.End(p, n, new double[]{0, 0, 0}, ConsoleCablePath.CORE_EXIT.clone());
        }
        ConsolePanelBlockEntity panel = ConsoleWorld.panel(level, end.pos(core.getBlockPos()));
        if (panel == null) return null;
        ConsolePart part = panel.parts().anchored(end.code());
        if (part == null) return null;
        int slot = ConsolePartPorts.slotIndex(part, end.port());
        if (slot < 0) return null;
        ConsoleFaceFrame f = panel.frame();
        double[] p = ConsolePortGeometry.partLocal(f, part, slot, part.type.ports.size());
        return new ConsoleCablePath.End(new double[]{p[0] + end.dx(), p[1] + end.dy(), p[2] + end.dz()},
                ConsolePortGeometry.normal(f), new double[]{end.dx(), end.dy(), end.dz()}, ConsoleCablePath.exit(f));
    }

    /** 全台正面棱柱：核心四个端口座面 + 每块（已加载的）成员面板的正面；正前方被本台成员挡住的面不算。 */
    public static List<double[]> fronts(Level level, ConsoleCoreBlockEntity core) {
        List<double[]> out = new ArrayList<>();
        Direction facing = core.getBlockState().getValue(ConsoleCoreBlock.FACING);
        BlockPos c = core.getBlockPos();
        java.util.Set<BlockPos> members = core.members();
        for (int face = 0; face < 4; face++) {
            if (members.contains(c.relative(ConsoleCorePorts.faceDirection(facing, face)))) continue;
            out.add(ConsoleCablePath.prism(ConsoleCorePorts.frame(facing, face), 0, 0, 0));
        }
        for (BlockPos m : members) {
            ConsolePanelBlockEntity panel = ConsoleWorld.panel(level, m);
            if (panel == null) continue;
            int[] f = ConsoleCablePath.frontNeighbour(panel.frame());
            BlockPos ahead = m.offset(f[0], f[1], f[2]);
            if (members.contains(ahead) || ahead.equals(c)) continue;
            out.add(ConsoleCablePath.prism(panel.frame(), m.getX() - c.getX(), m.getY() - c.getY(), m.getZ() - c.getZ()));
        }
        return out;
    }

    /** 本台实心方块（成员 + 核心）最小角，相对核心。 */
    public static List<int[]> solids(ConsoleCoreBlockEntity core) {
        BlockPos c = core.getBlockPos();
        List<int[]> out = new ArrayList<>();
        out.add(new int[]{0, 0, 0});
        for (BlockPos m : core.members()) out.add(new int[]{m.getX() - c.getX(), m.getY() - c.getY(), m.getZ() - c.getZ()});
        return out;
    }

    /** 背面实际走线（相对核心方块原点）；任一端解析不到 → null。 */
    @Nullable
    public static double[] points(Level level, ConsoleCoreBlockEntity core, ConsoleCable cable) {
        return points(level, core, cable, fronts(level, core), solids(core));
    }

    @Nullable
    public static double[] points(Level level, ConsoleCoreBlockEntity core, ConsoleCable cable, List<double[]> fronts, List<int[]> solids) {
        ConsoleCablePath.End a = end(level, core, cable.out());
        ConsoleCablePath.End b = end(level, core, cable.in());
        if (a == null || b == null) return null;
        return ConsoleCablePath.route(a, b, ConsoleCablePath.lane(cable), fronts, solids);
    }

    /** 正面接线示意（旧走法：同面板贴面直线，否则悬链）。 */
    @Nullable
    public static double[] ghostPoints(Level level, ConsoleCoreBlockEntity core, ConsoleCable cable) {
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
