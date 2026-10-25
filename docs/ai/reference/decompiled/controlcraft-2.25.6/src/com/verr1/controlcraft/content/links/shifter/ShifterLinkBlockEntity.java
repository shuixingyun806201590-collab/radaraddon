package com.verr1.controlcraft.content.links.shifter;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.port.digital.ShifterLinkPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class ShifterLinkBlockEntity extends CimulinkBlockEntity<ShifterLinkPort> {
   public static final NetworkKey PARALLEL = NetworkKey.create("parallel");
   public static final NetworkKey DELAY = NetworkKey.create("delay");
   public static final NetworkKey ASYNC = NetworkKey.create("async_shifter");

   public ShifterLinkBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.buildRegistry(PARALLEL)
         .withBasic(SerializePort.of(() -> this.linkPort().parallel(), p -> this.linkPort().setParallel(p), SerializeUtils.LONG))
         .runtimeOnly()
         .withClient(ClientBuffer.LONG.get())
         .register();
      this.buildRegistry(DELAY)
         .withBasic(SerializePort.of(() -> this.linkPort().delay(), p -> this.linkPort().setDelay(p), SerializeUtils.LONG))
         .runtimeOnly()
         .withClient(ClientBuffer.LONG.get())
         .register();
      this.buildRegistry(ASYNC)
         .withBasic(SerializePort.of(() -> this.linkPort().async(), a -> this.linkPort().setAsync(a), SerializeUtils.BOOLEAN))
         .runtimeOnly()
         .withClient(ClientBuffer.BOOLEAN.get())
         .register();
   }

   protected ShifterLinkPort create() {
      return new ShifterLinkPort();
   }
}
