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
 * 照明弹方块 —— 可被 CBC 大炮装填并发射。
 * 发射后 4 秒开始提供照明，并缓慢落下。
 */
public class IlluminationShellBlock extends SimpleShellBlock<IlluminationShellProjectile> {

    public IlluminationShellBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    public EntityType<? extends IlluminationShellProjectile> getAssociatedEntityType() {
        return RadarAddonMod.ILLUMINATION_SHELL_ENTITY.get();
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
