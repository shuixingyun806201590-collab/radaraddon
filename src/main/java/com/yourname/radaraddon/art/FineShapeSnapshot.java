package com.yourname.radaraddon.art;

import java.util.Arrays;
import net.minecraft.world.level.block.state.BlockState;

/** VART-1 精细伪装块的渲染数据（材质 + 零件，不可变，按值比较，做烘焙缓存的键）。顶层类（渲染数据类型约束）。 */
public final class FineShapeSnapshot {
	private final BlockState material;
	private final int[] parts;
	private final int hash;

	public FineShapeSnapshot(BlockState material, int[] parts) {
		this.material = material;
		this.parts = parts;
		this.hash = 31 * material.hashCode() + Arrays.hashCode(parts);
	}

	public BlockState material() {
		return material;
	}

	/** 零件数组（调用方不得修改）。 */
	public int[] parts() {
		return parts;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof FineShapeSnapshot s && s.hash == hash && s.material.equals(material) && Arrays.equals(s.parts, parts);
	}

	@Override
	public int hashCode() {
		return hash;
	}
}
