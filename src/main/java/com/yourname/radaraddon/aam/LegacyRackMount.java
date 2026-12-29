package com.yourname.radaraddon.aam;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.block.ElectroOpticalPod2Block;
import com.yourname.radaraddon.blocks.rocket_rack.RocketRackBlock;
import com.yourname.radaraddon.bread.cannon.CountermeasureLauncherOps;
import com.yourname.radaraddon.fleet.FleetLauncherBlock;
import com.yourname.radaraddon.ordnance.OrdinanceBallisticPylonBlock;
import com.yourname.radaraddon.ordnance.OrdinanceKind;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/** Adapter for legacy rack families. No launch-slot numbers in wrench behaviour. */
final class LegacyRackMount implements IWrenchTunableMount {
    private static final LegacyRackMount RACK = new LegacyRackMount();

    @Nullable static IWrenchTunableMount resolve(BlockState state) {
        var block = state.getBlock();
        if (block instanceof RocketRackBlock) return RACK;
        if (block instanceof FleetLauncherBlock fleet) {
            return switch (fleet.kind) {
                case HARPOON_RACK, MK62_RACK, KH38MT_RACK, LD10_RACK, KH58_RACK, KH31P_RACK, AIM54_RACK,
                     AIM260_RACK, R37M_RACK, KH35U_RACK, KH32_RACK, VIKHR_APU6, O25, SPIKE_BOX, SPIKE_TWIN -> RACK;
                default -> null;
            };
        }
        var id = ForgeRegistries.BLOCKS.getKey(block);
        if (id == null || (!"radaraddon".equals(id.getNamespace()) && !"mianbaos_modernwarfare".equals(id.getNamespace()))) return null;
        if (block instanceof OrdinanceBallisticPylonBlock || block instanceof ElectroOpticalPod2Block
                || OrdinanceKind.isSeekerBlock(block) || CountermeasureLauncherOps.isLauncher(block)
                || LaserPodRackScan.isAaLauncher(block)) return null;
        return LaserPodRackScan.classify(state, BlockPos.ZERO) == null ? null : RACK;
    }
}
