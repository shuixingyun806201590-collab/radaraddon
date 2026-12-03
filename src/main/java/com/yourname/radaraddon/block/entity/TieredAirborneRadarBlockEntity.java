package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.block.AirborneRadarHardware;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.core.animation.AnimatableManager;

/** The registered factory supplies one immutable hardware identity for this BE. */
public final class TieredAirborneRadarBlockEntity extends AesaArrayBlockEntity {
    private final AirborneRadarHardware hardware;

    public TieredAirborneRadarBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state,
                                          AirborneRadarHardware hardware) {
        super(type, pos, state);
        this.hardware = hardware;
    }

    public AirborneRadarHardware hardware() {
        return hardware;
    }

    @Override
    public AirborneRadarProfile radarProfile() {
        return hardware.profile;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // These author-approved static assets do not define animation clips.
    }
}
