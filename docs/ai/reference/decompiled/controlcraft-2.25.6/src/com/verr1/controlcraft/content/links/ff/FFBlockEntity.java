package com.verr1.controlcraft.content.links.ff;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.port.digital.FFLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.FFTypes;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class FFBlockEntity extends CimulinkBlockEntity<FFLinkPort> {
   public static final NetworkKey FF_TYPE = NetworkKey.create("gate_type");

   public FFBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.buildRegistry(FF_TYPE)
         .withBasic(SerializePort.of(() -> this.linkPort().getCurrentType(), this::setCurrentType, SerializeUtils.ofEnum(FFTypes.class)))
         .withClient(ClientBuffer.ofEnum(FFTypes.class))
         .runtimeOnly()
         .register();
   }

   public void setCurrentType(FFTypes t) {
      this.linkPort().setCurrentType(t);
      MinecraftUtils.updateBlockState(this.f_58857_, this.m_58899_(), (BlockState)this.m_58900_().m_61124_(FFBlock.TYPE, t));
   }

   protected FFLinkPort create() {
      return new FFLinkPort();
   }
}
