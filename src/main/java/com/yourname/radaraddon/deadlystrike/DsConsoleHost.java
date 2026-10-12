package com.yourname.radaraddon.deadlystrike;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * 指挥台 / 空战脑共用的策略宿主。顶层接口，禁止做成内部类型。
 */
public interface DsConsoleHost {

	DsEngagePolicy policy();

	boolean customProgram();

	DsGraphProgram program();

	DsGraphProgram defaultProgram();

	boolean airConsole();

	void applyLocal(DsEngagePolicy next, boolean custom, DsGraphProgram graph);

	void detach();

	BlockPos getBlockPos();

	Level getLevel();
}
