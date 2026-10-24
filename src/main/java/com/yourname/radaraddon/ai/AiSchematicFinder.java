package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Consumer;

/** The hull's TAOV ai_schematic block (origin of the blueprint frame) for AiContraptions. Top-level Consumer, no lambdas. */
final class AiSchematicFinder implements Consumer<BlockEntity> {
	private final ServerLevel yard;
	private final long sid;
	BlockPos origin;

	AiSchematicFinder(ServerLevel yard, long sid) {
		this.yard = yard;
		this.sid = sid;
	}

	@Override
	public void accept(BlockEntity be) {
		if (origin != null || be == null) return;
		ResourceLocation key = ForgeRegistries.BLOCKS.getKey(be.getBlockState().getBlock());
		if (key == null || !"taov_core".equals(key.getNamespace()) || !"ai_schematic".equals(key.getPath())) return;
		if (VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(yard, be.getBlockPos())) != sid) return;
		origin = be.getBlockPos();
	}
}
