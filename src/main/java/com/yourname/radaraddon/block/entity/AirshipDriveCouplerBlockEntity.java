package com.yourname.radaraddon.block.entity;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.compat.create.CreateKineticPower;
import com.yourname.radaraddon.ship.AirshipForceBus;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Create 应力消费者：固定冲击应力，按转速向 {@link AirshipForceBus} 报功率。
 */
public class AirshipDriveCouplerBlockEntity extends KineticBlockEntity {

    /** 应力单位（SU），与 Create 风扇/磨盘同量级 */
    private static final float STRESS_IMPACT = 8.0f;

    public AirshipDriveCouplerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public AirshipDriveCouplerBlockEntity(BlockPos pos, BlockState state) {
        this(RadarAddonMod.AIRSHIP_DRIVE_COUPLER_ENTITY.get(), pos, state);
    }

    @Override
    public float calculateStressApplied() {
        // Create 官方消费者只报本块冲击。整船旋翼 SU 已由各桨自己的 calculateStressApplied 计入。
        this.lastStressApplied = STRESS_IMPACT;
        return STRESS_IMPACT;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;
        float factor = CreateKineticPower.factorOf(this);
        if (factor <= 0.001f) return;
        Object ship = VsPhysics.shipAt(level, worldPosition);
        if (ship == null) return;
        long shipId = VS2ReflectionHelper.getShipId(ship);
        if (shipId <= 0L) return;
        AirshipForceBus.reportPower(shipId, ship, factor);
    }
}
