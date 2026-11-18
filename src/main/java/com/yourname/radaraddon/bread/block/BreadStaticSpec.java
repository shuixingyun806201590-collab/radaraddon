package com.yourname.radaraddon.bread.block;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * BREAD-B1: the constant overrides of one static bread block (card §3.1 whitelist). Built by the generated table
 * {@code bread.init.BreadStaticBlocks}; immutable once handed to {@link BreadStaticBlock}.
 * <p>
 * Shapes are keyed by the state: {@code "north"} .. {@code "down"} for the facing kinds, {@code "north/floor"} for
 * {@link BreadStaticFacing#FACE_ATTACHED}. A spec with no shapes keeps vanilla {@code getShape} (full block).
 */
public final class BreadStaticSpec {
	final BreadStaticFacing facing;
	private final Map<String, VoxelShape> shapes = new LinkedHashMap<>();
	boolean visualEmpty;
	/** -1 = not overridden. */
	int lightBlock = -1;
	/** null = not overridden. */
	Boolean skylight;
	/** null = not overridden. */
	Boolean redstone;

	private BreadStaticSpec(BreadStaticFacing facing) {
		this.facing = facing;
	}

	public static BreadStaticSpec of(BreadStaticFacing facing) {
		return new BreadStaticSpec(facing);
	}

	/** {@code getVisualShape} returns {@code Shapes.empty()}. */
	public BreadStaticSpec visualEmpty() {
		this.visualEmpty = true;
		return this;
	}

	public BreadStaticSpec lightBlock(int value) {
		this.lightBlock = value;
		return this;
	}

	public BreadStaticSpec skylight(boolean value) {
		this.skylight = value;
		return this;
	}

	public BreadStaticSpec redstone(boolean value) {
		this.redstone = value;
		return this;
	}

	/** Union of {@code Block.box} boxes (6 numbers each, in pixels) for one state key. */
	public BreadStaticSpec shape(String key, double... boxes) {
		if (boxes.length == 0 || boxes.length % 6 != 0) {
			throw new IllegalArgumentException("bread static shape " + key + ": " + boxes.length + " numbers");
		}
		VoxelShape shape = Shapes.empty();
		for (int i = 0; i < boxes.length; i += 6) {
			VoxelShape box = Block.box(boxes[i], boxes[i + 1], boxes[i + 2], boxes[i + 3], boxes[i + 4], boxes[i + 5]);
			shape = i == 0 ? box : Shapes.or(shape, box);
		}
		if (shapes.put(key, shape) != null) {
			throw new IllegalArgumentException("bread static shape " + key + " twice");
		}
		return this;
	}

	public BreadStaticFacing facing() {
		return facing;
	}

	public boolean hasShapes() {
		return !shapes.isEmpty();
	}

	public Map<String, VoxelShape> shapes() {
		return Collections.unmodifiableMap(shapes);
	}

	public boolean isVisualEmpty() {
		return visualEmpty;
	}

	public int lightBlockOverride() {
		return lightBlock;
	}

	public Boolean skylightOverride() {
		return skylight;
	}

	public Boolean redstoneOverride() {
		return redstone;
	}
}
