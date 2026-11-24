package com.verr1.taov.blocks.rocket_rack.hellfire;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.blocks.DirectionBaseBlock;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class HellFireDirectorBlock extends DirectionBaseBlock implements IBE<HellFireDirectorBlockEntity> {
   public static final String ID = "hell_fire_director";

   public HellFireDirectorBlock(Properties p_52591_) {
      super(p_52591_);
   }

   public Class<HellFireDirectorBlockEntity> getBlockEntityClass() {
      return HellFireDirectorBlockEntity.class;
   }

   public BlockEntityType<? extends HellFireDirectorBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends HellFireDirectorBlockEntity>)TaovWeaponBlockEntities.HELL_FIRE_DIRECTOR.get();
   }
}
