package com.verr1.taov.blocks.loader;

public enum ReloadTransferState {
   IDLE,
   ACQUIRE_DESTINATION,
   ACQUIRE_SOURCE,
   EXTRACT_ITEM,
   INSERT_ITEM,
   RETURN_REMAINDER,
   WAIT_COOLDOWN,
   COMPLETE,
   FAILED;
}
