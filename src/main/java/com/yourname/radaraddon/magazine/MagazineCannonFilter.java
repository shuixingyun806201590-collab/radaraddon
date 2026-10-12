package com.yourname.radaraddon.magazine;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.item.MagazineBlockItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.Locale;
import java.util.Map;

/** 弹药库只装填 CBC 及其附属的大口径火炮。未组装的炮座可以先绑上。 */
public final class MagazineCannonFilter {

    private MagazineCannonFilter() {}

    public static boolean bindable(BlockEntity be) {
        if (be == null) return false;
        try {
            if (!MagazineBlockItem.isBindTarget(be.getBlockState().getBlock())) return false;
        } catch (Throwable ignored) {
            return false;
        }
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
        if (poce == null || !poce.isAlive()) return true;
        Contraption contraption = poce.getContraption();
        if (contraption == null) return true;
        if (containsNaval(contraption)) return false;
        if (contraption instanceof MountedBigCannonContraption) return true;
        String name = contraption.getClass().getName().toLowerCase(Locale.ROOT);
        if (name.contains("autocannon") || name.contains("machinegun") || name.contains("machine_gun")
                || name.contains("rocket") || name.contains("torpedo") || name.contains("ordinance")
                || name.contains("missile") || name.contains("rack")) {
            return false;
        }
        return name.contains("bigcannon") || name.contains("dualcannon");
    }

    public static boolean containsNaval(Contraption contraption) {
        if (contraption == null) return false;
        try {
            Map<net.minecraft.core.BlockPos, StructureTemplate.StructureBlockInfo> blocks = contraption.getBlocks();
            if (blocks == null) return false;
            for (StructureTemplate.StructureBlockInfo info : blocks.values()) {
                if (info == null || info.state() == null) continue;
                ResourceLocation id = BuiltInRegistries.BLOCK.getKey(info.state().getBlock());
                if (id != null && "radaraddon".equals(id.getNamespace()) && id.getPath().contains("naval")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
