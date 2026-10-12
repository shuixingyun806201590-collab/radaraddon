package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.big_cannon.SimpleShellBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonCommonShellProperties;

/**
 * 炮射导弹方块 —— 可被 CBC 大炮装填并发射。
 */
public class CannonMissileBlock extends SimpleShellBlock<CannonMissileProjectile> {

    public CannonMissileBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    public EntityType<? extends CannonMissileProjectile> getAssociatedEntityType() {
        return RadarAddonMod.CANNON_MISSILE_ENTITY.get();
    }

    @Override
    public boolean isBaseFuze() {
        BigCannonCommonShellProperties props = CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                .getPropertiesOf(this.getAssociatedEntityType());
        return props != null && props.fuze().baseFuze();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return null;
    }
}
