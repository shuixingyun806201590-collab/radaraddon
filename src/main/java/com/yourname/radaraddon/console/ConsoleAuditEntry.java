package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** 读档后待核对的面板（{@link ConsolePanelAudit}）。 */
public record ConsoleAuditEntry(ServerLevel level, BlockPos pos, int tries) {
}
