package com.verr1.controlcraft.content.blocks.receiver;

import com.verr1.controlcraft.content.compact.createbigcannons.CreateBigCannonsCompact;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.impl.Peripherals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

public class PeripheralGetter {
   @Nullable
   public static IPeripheral get(ServerLevel level, BlockPos pos, Direction dir) {
      IPeripheral general = Peripherals.getPeripheral(level, pos, dir, () -> {
      });
      IPeripheral compact = CreateBigCannonsCompact.cannonMountPeripheral(level, pos);
      return compact == null ? general : compact;
   }
}
