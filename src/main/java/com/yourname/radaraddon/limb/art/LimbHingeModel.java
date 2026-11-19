package com.yourname.radaraddon.limb.art;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.model.IDynamicBakedModel;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;

/**
 * LIMB-4 (client): the approved hinge as a block / item model at rest (pitch 0, yaw 0). Inside an assembled leg (a Create
 * contraption: Flywheel builds its blocks in a virtual world) it gives no quads - {@link LimbHingeRender} draws the hinge
 * there per joint angle (the clevis with the previous part, the link with the next), as a block model can only turn whole.
 * The collision / outline stays the hinge block's own (LimbHingeShape).
 * <p>LIMB-14b (user 11-19 「方块在这个关节这里会导致关节的部分贴图变坏或者有黑色」): the model has no ambient occlusion, so
 * vanilla (and Embeddium) light each quad from the cell in its own direction whenever the block's collision is a whole cube -
 * the limb base's is: set in a hull wall, its socket's faces toward the wall read the planks' light (0) and went black. A quad
 * facing a solid, opaque neighbour now reads its light from the opposite side (the same shade) or else from an open side.
 * Top-level class.
 */
public final class LimbHingeModel implements IDynamicBakedModel {
	/** Set for a hinge inside a contraption: draw nothing (LimbHingeRender does). */
	public static final ModelProperty<Boolean> IN_CONTRAPTION = new ModelProperty<>();

	private final List<BakedQuad> quads;
	private final TextureAtlasSprite particle;
	private final ItemTransforms transforms;

	/** LIMB-14b: the sides (bit Direction#get3DDataValue) whose neighbour is a solid, opaque block. */
	public static final ModelProperty<Integer> SOLID_SIDES = new ModelProperty<>();

	/** The quads re-lit for each set of solid sides met so far. */
	private final Map<Integer, List<BakedQuad>> relit = new ConcurrentHashMap<>();

	public LimbHingeModel(List<BakedQuad> quads, TextureAtlasSprite particle, ItemTransforms transforms) {
		this.quads = List.copyOf(quads);
		this.particle = particle;
		this.transforms = transforms;
	}

	@Override
	public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand, ModelData data, RenderType renderType) {
		if (side != null || Boolean.TRUE.equals(data.get(IN_CONTRAPTION))) {
			return List.of();
		}
		Integer solid = data.get(SOLID_SIDES);
		return solid == null || solid == 0 ? quads : relit.computeIfAbsent(solid, this::relight);
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
		if (inContraption(level)) {
			return data.derive().with(IN_CONTRAPTION, true).build();
		}
		int solid = solidSides(level, pos);
		return solid == 0 ? data : data.derive().with(SOLID_SIDES, solid).build();
	}

	/** The sides of {@code pos} whose neighbour is a solid, opaque block (light 0 inside it); 0 none, or every side (unseen). */
	static int solidSides(BlockAndTintGetter level, BlockPos pos) {
		if (level == null || pos == null) {
			return 0;
		}
		int m = 0;
		for (Direction d : Direction.values()) {
			BlockPos n = pos.relative(d);
			if (level.getBlockState(n).isSolidRender(level, n)) {
				m |= 1 << d.get3DDataValue();
			}
		}
		return m == 63 ? 0 : m;
	}

	/** The side to light a quad facing {@code d} from, given the solid sides {@code solid}: {@code d} itself when open. */
	public static Direction lightSide(Direction d, int solid) {
		if ((solid & 1 << d.get3DDataValue()) == 0) {
			return d;
		}
		if ((solid & 1 << d.getOpposite().get3DDataValue()) == 0) {
			return d.getOpposite();   // the same shade as d (east / west, north / south)
		}
		for (Direction o : ORDER) {
			if ((solid & 1 << o.get3DDataValue()) == 0) {
				return o;
			}
		}
		return d;
	}

	private static final Direction[] ORDER = {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN};

	private List<BakedQuad> relight(int solid) {
		List<BakedQuad> out = new ArrayList<>(quads.size());
		for (BakedQuad q : quads) {
			Direction d = q.getDirection();
			if ((solid & 1 << d.get3DDataValue()) != 0 && onFace(q, d)) {
				continue;   // flat on the cell's face against the solid neighbour: hidden, and it fought that block's own face
			}
			Direction to = lightSide(d, solid);
			out.add(to == d ? q : new BakedQuad(q.getVertices(), q.getTintIndex(), to, q.getSprite(), q.isShade(), q.hasAmbientOcclusion()));
		}
		return List.copyOf(out);
	}

	/** Every corner of {@code q} on the cell's face toward {@code d} (block units, the block vertex format: x y z first). */
	public static boolean onFace(BakedQuad q, Direction d) {
		int[] v = q.getVertices();
		int stride = v.length / 4, axis = d.getAxis().ordinal();
		float plane = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0F : 0.0F;
		for (int i = 0; i < 4; i++) {
			if (Math.abs(Float.intBitsToFloat(v[i * stride + axis]) - plane) > 1.0e-4F) {
				return false;
			}
		}
		return true;
	}

	/** Flywheel's / Create's virtual world a contraption's blocks are built in (by name: no hard reference). */
	static boolean inContraption(BlockAndTintGetter level) {
		String n = level == null ? "" : level.getClass().getName();
		return n.contains("VirtualRenderWorld") || n.contains("ContraptionWorld");
	}

	@Override
	public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
		return ChunkRenderTypeSet.of(RenderType.solid());
	}

	@Override
	public boolean useAmbientOcclusion() {
		return false;
	}

	@Override
	public boolean isGui3d() {
		return true;
	}

	@Override
	public boolean usesBlockLight() {
		return true;
	}

	@Override
	public boolean isCustomRenderer() {
		return false;
	}

	@Override
	public TextureAtlasSprite getParticleIcon() {
		return particle;
	}

	@Override
	public ItemOverrides getOverrides() {
		return ItemOverrides.EMPTY;
	}

	@Override
	public ItemTransforms getTransforms() {
		return transforms;
	}
}
