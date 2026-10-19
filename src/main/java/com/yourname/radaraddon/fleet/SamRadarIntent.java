package com.yourname.radaraddon.fleet;

import java.util.UUID;
import net.minecraft.core.BlockPos;

/** One fire-button invocation, including launchers assembled on a Create mount. */
public final class SamRadarIntent {
 public final UUID player;
 public final BlockPos console;
 public boolean reserved;
 public SamRadarIntent(UUID player,BlockPos console){this.player=player;this.console=console.immutable();}
}
