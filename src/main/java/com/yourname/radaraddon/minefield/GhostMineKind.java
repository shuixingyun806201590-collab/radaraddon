package com.yourname.radaraddon.minefield;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** 三种布雷：高爆 / 毒气 / 燃烧。顶层枚举，禁止塞进 EventBus 类。 */
public enum GhostMineKind {
    GAS((byte) 0, LaserPodRackScan.KIND_AIRMINE_AP),
    HE((byte) 1, LaserPodRackScan.KIND_AIRMINE_AT),
    FIRE((byte) 2, LaserPodRackScan.KIND_AIRMINE_FIRE);

    public final byte id;
    public final byte rackKind;

    GhostMineKind(byte id, byte rackKind) {
        this.id = id;
        this.rackKind = rackKind;
    }

    public static GhostMineKind byId(int id) {
        return switch (id) {
            case 1 -> HE;
            case 2 -> FIRE;
            default -> GAS;
        };
    }

    public static GhostMineKind byRackKind(byte kind) {
        if (kind == LaserPodRackScan.KIND_AIRMINE_AT) return HE;
        if (kind == LaserPodRackScan.KIND_AIRMINE_FIRE) return FIRE;
        return GAS;
    }

    public Block block() {
        return switch (this) {
            case HE -> MianbaosModernwarfareModBlocks.ANTITANKMINE.get();
            case FIRE -> MianbaosModernwarfareModBlocks.FIREMINE.get();
            default -> MianbaosModernwarfareModBlocks.GASMINE.get();
        };
    }

    public BlockState plantState() {
        Block b = block();
        if (b == null || b == Blocks.AIR) {
            return Blocks.AIR.defaultBlockState();
        }
        return b.defaultBlockState();
    }
}
