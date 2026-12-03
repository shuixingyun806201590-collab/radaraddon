package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.core.animation.AnimatableManager;

/**
 * Integrated N001 antenna. AesaArrayBlockEntity is reused only for the
 * antenna directory, mounting direction and console commands, not AESA RF.
 */
public final class N001BlockEntity extends AesaArrayBlockEntity {

    public N001BlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.N001_ENTITY.get(), pos, state);
    }

    @Override
    public AirborneRadarProfile radarProfile() {
        return AirborneRadarProfile.N001;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // Do not request the AESA model's "idle" clip from a different authored asset.
    }
}
