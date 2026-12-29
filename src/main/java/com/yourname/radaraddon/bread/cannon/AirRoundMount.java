package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.aam.MediumAamSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jetbrains.annotations.Nullable;

public final class AirRoundMount {
    public static final BooleanProperty ALTERNATE = BooleanProperty.create("alternate");

    public static final BooleanProperty THIRD_IR = BooleanProperty.create("third_ir");

    private AirRoundMount() {}

    @Nullable
    public static BlockState loaded(BlockState empty, ItemStack stack) {
        if (stack.is(MianbaosModernwarfareModItems.MEDIUM_RADAR_D.get()))
            return MountableWeaponRack.copyFacing(empty, MianbaosModernwarfareModBlocks.MEDIUM_RADAR_D_RACK.get().defaultBlockState());
        if(stack.is(MianbaosModernwarfareModItems.LIGHT_IR_C.get()))
            return MountableWeaponRack.copyFacing(empty, MianbaosModernwarfareModBlocks.CLOSE_MISSILE_2RACK.get().defaultBlockState())
                    .setValue(ALTERNATE,true).setValue(THIRD_IR,true);
        Block rack;
        if (stack.is(MianbaosModernwarfareModItems.LIGHT_IR_A.get())) {
            rack = MianbaosModernwarfareModBlocks.CLOSE_MISSILE_1RACK.get();
        } else if (stack.is(MianbaosModernwarfareModItems.LIGHT_IR_B.get())) {
            rack = MianbaosModernwarfareModBlocks.CLOSE_MISSILE_2RACK.get();
        } else if (stack.is(MianbaosModernwarfareModItems.MEDIUM_RADAR_A.get())) {
            rack = MianbaosModernwarfareModBlocks.MEDIUM_MISSILE_RACK.get();
        } else {
            return null;
        }
        return MountableWeaponRack.copyFacing(empty, rack.defaultBlockState()).setValue(ALTERNATE, true);
    }

    public static boolean fitted(BlockState state) {
        return state.is(MianbaosModernwarfareModBlocks.MEDIUM_RADAR_D_RACK.get())
                || state.hasProperty(ALTERNATE) && state.getValue(ALTERNATE);
    }

    /** The world trigger and an assembled pylon must instantiate the same physical round. */
    @Nullable
    public static AbstractArrow createClose(byte kind, Level level) {
        return switch (kind) {
            case 13 -> MianbaosModernwarfareModEntities.CLOSEMISSILE_1TANSHE.get().create(level);
            case 16 -> MianbaosModernwarfareModEntities.CLOSEMISSILE_2TANSHE.get().create(level);
            case LaserPodRackScan.KIND_CLOSE_3 -> MianbaosModernwarfareModEntities.CLOSEMISSILE_3TANSHE.get().create(level);
            default -> null;
        };
    }

    public static AbstractArrow create(BlockState rack, Level level) {
        if (rack.is(MianbaosModernwarfareModBlocks.MEDIUM_RADAR_D_RACK.get()))
            return MianbaosModernwarfareModEntities.MEDIUM_RADAR_D.get().create(level);
        if(rack.hasProperty(THIRD_IR)&&rack.getValue(THIRD_IR))
            return MianbaosModernwarfareModEntities.LIGHT_IR_C.get().create(level);
        if (rack.is(MianbaosModernwarfareModBlocks.CLOSE_MISSILE_1RACK.get()))
            return MianbaosModernwarfareModEntities.LIGHT_IR_A.get().create(level);
        if (rack.is(MianbaosModernwarfareModBlocks.CLOSE_MISSILE_2RACK.get()))
            return MianbaosModernwarfareModEntities.LIGHT_IR_B.get().create(level);
        if (rack.is(MianbaosModernwarfareModBlocks.MEDIUM_MISSILE_RACK.get()))
            return MianbaosModernwarfareModEntities.MEDIUM_RADAR_A.get().create(level);
        return null;
    }

    /** Mod balance input to the existing block damage pipeline. */
    public static float blockPower(Entity round, float standard) {
        var type = round.getType();
        if (type == MianbaosModernwarfareModEntities.LIGHT_IR_C.get()) return 14.0F;
        if (type == MianbaosModernwarfareModEntities.LIGHT_IR_A.get()) return 14.0F;
        if (type == MianbaosModernwarfareModEntities.LIGHT_IR_B.get()) return 16.0F;
        if (round instanceof MediumAamSource medium)
            return standard * AamProfile.of(medium.mediumKind()).warheadScale();
        return standard;
    }
}
