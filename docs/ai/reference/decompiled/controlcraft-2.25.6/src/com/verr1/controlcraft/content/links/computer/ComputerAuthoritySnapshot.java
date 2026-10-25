package com.verr1.controlcraft.content.links.computer;

import java.util.UUID;
import org.jetbrains.annotations.Nullable;

public record ComputerAuthoritySnapshot(ComputerAuthorityMode mode, @Nullable UUID ownerId, long leaseExpireTick, long token) {
   public static ComputerAuthoritySnapshot none() {
      return new ComputerAuthoritySnapshot(ComputerAuthorityMode.NONE, null, 0L, 0L);
   }

   public boolean isActive() {
      return this.mode != ComputerAuthorityMode.NONE && this.ownerId != null && this.token != 0L;
   }

   public boolean isOwnedBy(@Nullable UUID playerId, long gameTick) {
      if (playerId == null || this.ownerId == null || !this.ownerId.equals(playerId) || this.token == 0L) {
         return false;
      } else {
         return this.mode == ComputerAuthorityMode.FORCED ? true : this.mode == ComputerAuthorityMode.LEASED && gameTick <= this.leaseExpireTick;
      }
   }
}
