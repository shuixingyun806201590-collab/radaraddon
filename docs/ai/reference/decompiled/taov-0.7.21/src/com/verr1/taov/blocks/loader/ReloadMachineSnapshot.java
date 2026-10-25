package com.verr1.taov.blocks.loader;

import net.minecraft.core.BlockPos;

public record ReloadMachineSnapshot(boolean running, ReloadTransferState transferState, BlockPos currentSourcePos, BlockPos currentDestinationPos) {
   public static final ReloadMachineSnapshot IDLE = new ReloadMachineSnapshot(false, ReloadTransferState.IDLE, BlockPos.f_121853_, BlockPos.f_121853_);

   public ReloadMachineSnapshot(boolean running, ReloadTransferState transferState, BlockPos currentSourcePos, BlockPos currentDestinationPos) {
      transferState = transferState == null ? ReloadTransferState.IDLE : transferState;
      currentSourcePos = currentSourcePos == null ? BlockPos.f_121853_ : currentSourcePos.m_7949_();
      currentDestinationPos = currentDestinationPos == null ? BlockPos.f_121853_ : currentDestinationPos.m_7949_();
      this.running = running;
      this.transferState = transferState;
      this.currentSourcePos = currentSourcePos;
      this.currentDestinationPos = currentDestinationPos;
   }
}
