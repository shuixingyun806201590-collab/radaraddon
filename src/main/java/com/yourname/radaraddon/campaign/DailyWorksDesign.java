package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Map;

/** Local coordinates relative to the daily record's root, one block above the pad. */
public final class DailyWorksDesign {
    private DailyWorksDesign() {}

    @FunctionalInterface
    public interface Sink {
        void put(int x, int dy, int z, BlockState state, boolean core);
    }

    private static int node(String role) {
        return switch (role) {
            case "PAC_COMMAND" -> 0;
            case "BASE_FUEL" -> 1;
            case "BASE_STORE" -> 2;
            case "ASSEMBLY" -> 4;
            default -> -1;
        };
    }

    private record Berm(List<int[]> cells, int radius, int height) {}

    private static Berm berm(CampaignKind kind) {
        boolean sensor = kind == CampaignKind.RADAR || kind == CampaignKind.CIWS;
        var cells = CampaignBatteryLayout.fortificationCells(CampaignBases.extent(kind), CampaignBases.padRadius(kind), sensor);
        int radius = 0, height = 0;
        for (int[] cell : cells) {
            radius = Math.max(radius, Math.max(Math.abs(cell[0]), Math.abs(cell[2])));
            height = Math.max(height, cell[1]);
        }
        return new Berm(cells, radius, height);
    }

    private static final Map<CampaignKind, Berm> BERMS = Map.of(
            CampaignKind.RADAR, berm(CampaignKind.RADAR),
            CampaignKind.CIWS, berm(CampaignKind.CIWS),
            CampaignKind.PAC2, berm(CampaignKind.PAC2),
            CampaignKind.PAC3, berm(CampaignKind.PAC3));

    /** Maximum horizontal footprint, including the berms outside a weapon's clear pad. */
    public static int radius(String role) {
        int index = node(role);
        if (index >= 0) return NodeDesign.radius(index);
        CampaignKind kind = DailyDefense.kind(role);
        return kind == null ? 0 : BERMS.get(kind).radius;
    }

    public static int radiusZ(String role) {
        int index = node(role);
        if (index < 0) return radius(role);
        int z = NodeDesign.radius(index);
        while (!NodeDesign.onPad(0, z)) z--;
        return z;
    }

    /** Clear area around an installed component, larger than its stone footing. */
    public static int padRadius(String role) {
        CampaignKind kind = DailyDefense.kind(role);
        return kind == null ? radius(role) : CampaignBases.padRadius(kind);
    }

    public static boolean battery(String role) { return DailyDefense.kind(role)!=null; }

    /** Above-pad height of the blueprint alone. DailyDefense installs the weapon separately. */
    public static int height(String role) {
        int index = node(role);
        if (index >= 0) return NodeDesign.height(index);
        CampaignKind kind = DailyDefense.kind(role);
        return kind == null ? 0 : BERMS.get(kind).height;
    }

    public static boolean destroyed(ServerLevel level, String role, BlockPos root) {
        int index = node(role);
        return index >= 0 && NodeSiteWork.destroyed(level, index, root.getX(), root.getY() - 1, root.getZ());
    }

    public static void visit(String role, Sink sink) {
        int index = node(role);
        if (index >= 0) {
            // Carry over the campaign's support columns under the vault's projecting earth berm.
            NodeSiteShape shape = NodeSiteShape.get(index);
            for (int col : shape.columns) {
                int x = shape.x(col), z = shape.z(col);
                if (!NodeDesign.onPad(x, z)) {
                    sink.put(x, -2, z, shape.at(col, -1), false);
                    sink.put(x, -1, z, shape.at(col, 0), false);
                }
            }
            NodeDesign.visit(index, (x, y, z, state) ->
                    sink.put(x, y - 1, z, state, NodeDesign.core(index, x, y, z)));
            return;
        }
        CampaignKind kind = DailyDefense.kind(role);
        if (kind == null) throw new IllegalArgumentException("Unknown daily work " + role);
        // CampaignBases uses a 7x7 stone-brick footing. The site survey supplies support below it.
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++)
            sink.put(x, -1, z, Blocks.STONE_BRICKS.defaultBlockState(), false);
        // CampaignBases.state seats daily batteries facing south. The standard layout opens north.
        for (int[] cell : BERMS.get(kind).cells) {
            int[] offset = CampaignVillageLayout.rotate(cell[0], cell[2], 2);
            BlockState state = (cell[3] == 0 ? Blocks.COARSE_DIRT : Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState();
            sink.put(offset[0], cell[1] - 1, offset[1], state, false);
        }
    }
}
