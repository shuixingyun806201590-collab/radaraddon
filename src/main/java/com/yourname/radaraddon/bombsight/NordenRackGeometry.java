package com.yourname.radaraddon.bombsight;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.munition.BombDrag;
import com.yourname.radaraddon.munitions.heavy.HeavyBombRackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/**
 * NB-1: which racks the bombsight drops and where their bomb is born. The spawn is the one the drop procedure itself computes
 * (RackVsLaunch.resolveBombDrop for every bread bomb rack, the heavy rack's own mount offset for FAB/GBU-57, KgDrop's slot centre
 * for the KG bay), without the per-call log line. Kinds are LaserPodRackScan's. User 11-02: free-fall bombs plus guided bombs
 * released as free fall (no glide kits, no mine dispensers). NB-1 R13 (user 11-05 "GPT又做了几个挂架和炸弹…主动适配"): the KG
 * marks (110/240/540/870 general, 250/500/1000 fire and cluster; single pylon and six-round bay) and cluster canisters, whose
 * cross wires sit on the burst point in the air ({@link #ccipBurstAge}). Top-level class.
 */
public final class NordenRackGeometry {
    private NordenRackGeometry() {}

    /** Drag class of the bomb this rack drops, or null when the bombsight does not take it. */
    @Nullable
    public static BombDrag drag(Block block, byte kind) {
        if (block instanceof HeavyBombRackBlock hb) return hb.type.glide() ? null : BombDrag.LOW; // FAB-3000/9000, GBU-57
        return switch (kind) {
            case 22, 3, 4, 6 -> BombDrag.LOW;          // nuclear gravity bomb, JDAM-1/2, earth penetrator (BombAero.drag)
            case 27 -> BombDrag.HIGH;                    // high-drag
            case 23, 25, 26, 44, 45 -> BombDrag.NORMAL;  // general / fire / medium (incl. mixed) / little / gas
            default -> null;
        };
    }

    /**
     * CCIP-1 (user 11-03: "飞行员切到自由下落的武器就自动开启CCIP"): kinds that fall free from the airborne HUD's fire key.
     * Every bomb kind but the guided ones (JDAM, penetrator, glide: they steer to the lock / GPS the fire key requires) and the air
     * mine dispensers. The nuclear gravity bomb (22) has no guidance of its own; the cluster canister (24) opens in the air.
     */
    public static boolean freeFall(byte kind) {
        return LaserPodRackScan.isBombKind(kind) && !LaserPodRackScan.isJdamKind(kind) && !LaserPodRackScan.isDualModeBombKind(kind)
                && !LaserPodRackScan.isGlideKind(kind) && !LaserPodRackScan.isAirMineKind(kind);
    }

    /**
     * Drag class the bombsight (R13) and the CCIP solve with: {@link #drag}, plus the cluster canister (BombAero NORMAL until it
     * opens; KG cluster marks are ClusterbombtansheEntity too). Null = neither takes this rack.
     */
    @Nullable
    public static BombDrag ccipDrag(Block block, byte kind) {
        if (!(block instanceof HeavyBombRackBlock) && com.yourname.radaraddon.fleet.FleetRackKinds.base(kind) == 24) return BombDrag.NORMAL;
        return drag(block, com.yourname.radaraddon.fleet.FleetRackKinds.base(kind));
    }

    /** Entity ticks after which this kind's bomb opens in the air (cluster canister), else 0. */
    public static int ccipBurstAge(Block block, byte kind) {
        return !(block instanceof HeavyBombRackBlock) && com.yourname.radaraddon.fleet.FleetRackKinds.base(kind) == 24
                ? com.yourname.radaraddon.munitions.ClusterSubOps.AIRBURST_TICKS : 0;
    }

    /** True for kinds whose bomb has its own guidance (shown as a warning: a rack PGM target makes it steer off the cross). */
    public static boolean guided(Block block, byte kind) {
        if (block instanceof HeavyBombRackBlock hb) return hb.type.guided;
        return kind == 3 || kind == 4 || kind == 6;
    }

    /** KG mark of a KG pylon or bay, else null. */
    @Nullable
    public static com.yourname.radaraddon.munitions.kg.KgBombType kgType(net.minecraft.world.level.block.state.BlockState st) {
        if (st.getBlock() instanceof com.yourname.radaraddon.munitions.kg.KgLoadedRackBlock rack) return rack.type;
        if (st.getBlock() instanceof com.yourname.radaraddon.munitions.kg.KgBayBlock) return st.getValue(com.yourname.radaraddon.munitions.kg.KgBayBlock.BOMB_TYPE);
        return null;
    }

    /** Bomb name for the sight's HUD: the KG mark ("240KG 航弹", "500KG 集束航弹") or the rack kind's name. Server side, no lang. */
    public static String label(Level level, BlockPos rack, byte kind, int count) {
        var kg = kgType(level.getBlockState(rack));
        if (kg == null) return LaserPodRackScan.zhName(kind, count);
        String what = kg.fire() ? "燃烧航弹" : kg.cluster() ? "集束航弹" : "航弹";
        return kg.massClassKg + "KG " + what + (count > 1 ? " ×" + count : "");
    }

    /** Bomb spawn (world) and hang direction, as the rack's drop procedure computes them this tick. */
    public static RackLaunchSpawn spawn(Level level, BlockPos rack) {
        RackLaunchSpawn kg = com.yourname.radaraddon.munitions.kg.KgDrop.nextSpawn(level, rack);
        if (kg != null) return kg;
        Block b = level.getBlockState(rack).getBlock();
        if (b instanceof HeavyBombRackBlock hb) {
            return RackVsLaunch.resolve(level, rack.getX(), rack.getY(), rack.getZ(), hb.type.rackMid, 9.0 / 16.0 - hb.type.rackHeight,
                    RackVsLaunch.pitchBiasAt(level, rack.getX(), rack.getY(), rack.getZ()), false);
        }
        return RackVsLaunch.resolveBombDropQuiet(level, rack.getX(), rack.getY(), rack.getZ());
    }
}
