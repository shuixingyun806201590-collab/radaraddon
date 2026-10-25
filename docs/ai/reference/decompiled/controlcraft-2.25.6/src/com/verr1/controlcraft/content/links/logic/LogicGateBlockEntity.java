package com.verr1.controlcraft.content.links.logic;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.port.digital.GateLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.GateTypes;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class LogicGateBlockEntity extends CimulinkBlockEntity<GateLinkPort> {
   public static final NetworkKey GATE_TYPE = NetworkKey.create("gate_type");

   protected GateLinkPort create() {
      return new GateLinkPort();
   }

   public LogicGateBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.buildRegistry(GATE_TYPE)
         .withBasic(SerializePort.of(() -> this.linkPort().getCurrentType(), this::setCurrentType, SerializeUtils.ofEnum(GateTypes.class)))
         .withClient(ClientBuffer.ofEnum(GateTypes.class))
         .runtimeOnly()
         .register();
   }

   public void setCurrentType(GateTypes t) {
      this.linkPort().setCurrentType(t);
      MinecraftUtils.updateBlockState(this.f_58857_, this.m_58899_(), (BlockState)this.m_58900_().m_61124_(LogicGateBlock.TYPE, t));
   }

   @Override
   public void tickServer() {
      super.tickServer();
      this.syncForNear(false, new NetworkKey[]{GATE_TYPE});
   }

   public GateTypes readClientGateType() {
      return this.handler().readClientBuffer(GATE_TYPE, GateTypes.class);
   }
}
