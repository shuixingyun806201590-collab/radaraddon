package com.yourname.radaraddon.vs2;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.List;
import java.util.function.Predicate;

/**
 * VSPEED-2: a structure manager that knows of no structures and never asks the world for a chunk. The generator's noise
 * step asks for the structures that shape the ground about them (villages, ancient cities); here the bare ground is
 * worked out for a chunk that does not exist, off the server's thread, and nothing of the world may be touched.
 */
public final class VsNoStructures extends StructureManager {
	public VsNoStructures(LevelAccessor level, WorldOptions options) {
		super(level, options, null);
	}

	@Override
	public List<StructureStart> startsForStructure(ChunkPos pos, Predicate<Structure> which) {
		return List.of();
	}

	@Override
	public List<StructureStart> startsForStructure(SectionPos pos, Structure structure) {
		return List.of();
	}
}
