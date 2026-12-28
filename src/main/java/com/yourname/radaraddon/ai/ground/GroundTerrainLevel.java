package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.nav.GroundCell;
import com.yourname.radaraddon.ai.ground.nav.GroundColumnFloor;
import com.yourname.radaraddon.ai.ground.nav.GroundTerrain;
import com.yourname.radaraddon.campaign.CampaignRoadQuery;
import com.yourname.radaraddon.vehicle.wheel.TrackCrush;
import com.yourname.radaraddon.vehicle.wheel.TrackCrushBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackCrushLevel;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vehicle.tree.TreeScan;
import com.yourname.radaraddon.vehicle.tree.TreePart;
import com.yourname.radaraddon.vehicle.wheel.TrackCrushTier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.AbstractGlassBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.Map;

/**
 * The game-side {@link GroundTerrain} of one world (GV-2; PL-007 invariant 3): reads only loaded chunks through
 * {@code getChunkNow} (never loads, never waits), answering UNKNOWN / NaN for everything else. Per column it takes the
 * MOTION_BLOCKING_NO_LEAVES heightmap top (GV-16: or the floor under a thin overhang with the hull's headroom — the town tram's chain
 * wires, {@link GroundColumnRead}) and reads a handful of block states around it:
 * <ul>
 * <li>water on top: class WATER, height = the floor's top face, depth = water blocks above it (lava / fire: LAVA);</li>
 * <li>a log column (trunk): TREE, height = the ground under the trunk; leaves or logs within the hull height above the top: TREE
 * (canopy too low to drive under); any other solid block within the hull height above the top: SOLID (overhang, roof);</li>
 * <li>GV-13: a thin man-made obstacle on the ground — the column stands 1..{@link #crushRise} blocks over the ground on both sides along an
 * axis, at most {@link TrackCrush#THICK_MAX} columns thick, and every block of it passes the TR-6 G track-crush rule ({@link TrackCrush#eligible}:
 * no block entity, hardness ≤ 4, not natural terrain, not protected, not on a ship): CRUSH, height = the ground beside it, "depth" = the
 * approach speed the tracks need ({@link TrackCrush#specific} for {@link #crushMass}; a single layer {@link #CRUSH_THIN} m/s);</li>
 * <li>fences, fence gates, walls, doors, trapdoors, glass, panes, bars: SOLID (the tracks cannot rest on them or they stand 1.5 high);</li>
 * <li>dirt path, gravel, cobblestone, stone bricks, bricks, smooth stone, planks: ROAD; sand, soul sand / soil, mud, snow (block or ≥ 4
 * layers), powder snow, slime, honey: SOFT; everything else: OPEN. The height is the top of the block's collision shape (slabs,
 * stairs, carpets, paths read correctly).</li>
 * <li>GV-16: on a built road column whose top stands more than the hull over the road's pavement ({@link CampaignRoadQuery#deckY}) and
 * the bore is open: the pavement (RD-3 tunnels under a hill); GV-20: anywhere within the road's hard width
 * ({@link CampaignRoadQuery#hardRadius}: the tunnel's whole bore, a truss bridge's deck under its cross beams);</li>
 * <li>GV-INT: a column the campaign road builder has finished ({@link CampaignRoadQuery#builtClass} ROAD or BRIDGE, O(1) bit masks, no
 * chunk access) is ROAD whatever its block (sandstone roads, worn edges, coarse-dirt shoulders); bridge rails are stone brick walls and
 * read SOLID through the wall tag, which is what keeps the planner from leaving a bridge sideways (PL-007 §6 RD-1 convention).</li>
 * </ul>
 * {@link #version} is a per-chunk counter the integration bumps from its block-change hooks ({@link #onBlockChanged}); the nav map also
 * resamples chunks near every vehicle every few seconds, so craters the hooks miss still show up. One instance per world, held by the
 * game-side nav runtime (GV-5); {@link #of} returns null for a FakeLevel / non-live level. Server thread only.
 * <p>Status: written against the 1.20.1 official mappings used elsewhere in this mod; not compiled here (no Minecraft classpath in the
 * GV-2 session), see the card's section 5.
 */
public final class GroundTerrainLevel implements GroundTerrain {
	/** Blocks above the surface the hull needs free (the model's height rounded up). */
	public int hullHeight = 3;
	/**
	 * GV-13: highest crushable obstacle (blocks over the ground; the track-crush column stops at the hull top, about 3 m for the T-72) and
	 * the vehicle mass the needed speed is worked out for (the TAOV T-72 after its turret assembled: 14 081 kg in the 11-03 log).
	 */
	public int crushRise = 3;
	public double crushMass = 14_000.0;
	/** Approach speed reported for a single-layer obstacle (the crush rule needs more than {@link TrackCrush#SPEED_MIN}). */
	static final double CRUSH_THIN = 1.0;
	/** GV-20: a one-block obstacle whose collision tops out at this (a bottom slab, a carpet) is a step, not a crushable wall. */
	static final double HALF_STEP = 0.5 + 1.0e-6;
	private final TrackCrushLevel crushLevel;
	private final TrackCrushBlock[] crushUp = new TrackCrushBlock[TrackCrush.COLUMN_MAX];
	private final ServerLevel level;
	// Only enabled on the front's private N54 map.
	boolean frontTracks;
    private int gap;
    private boolean giant;
    /** The tracked surface is separate from the wheeled map. Span excludes the raised idler and sprocket. */
    public void tracked(int contactLength) {
        gap = Math.min(8, Math.max(1, (contactLength-1)/2));
        giant = contactLength >= 16;
        crushMass = giant ? 600000 : 40000;
        hullHeight = giant ? 7 : 3;
    }
	private final Map<Long, Integer> versions = new HashMap<>();
	/** GV-16: the surface under a thin overhang (tram wires over town streets), {@link GroundColumnRead}. */
	private final GroundColumnRead column;
	private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
	private int lastX = Integer.MIN_VALUE, lastZ = Integer.MIN_VALUE, lastClass;
	private double lastHeight, lastDepth;

	@Override
	public boolean cruiseRoad(int x, int z) {
		return CampaignRoadQuery.builtClass(level, x, z) == CampaignRoadQuery.ROAD;
	}

	private GroundTerrainLevel(ServerLevel level) {
		this.level = level;
		this.crushLevel = new TrackCrushLevel(level);
		this.column = new GroundColumnRead(level);
	}

	/** The terrain for a live server level; null for a FakeLevel or anything VS does not consider a live Minecraft level. */
	public static GroundTerrainLevel of(ServerLevel level) {
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		return new GroundTerrainLevel(level);
	}

	/** Block-change hook (break, place, explosion, crater): bumps the chunk's version so the nav map resamples it. */
	public void onBlockChanged(int x, int z) {
		long key = ((long) (x >> 4) << 32) ^ ((z >> 4) & 0xffffffffL);
		Integer v = versions.get(key);
		versions.put(key, v == null ? 1 : v + 1);
        lastX = Integer.MIN_VALUE;
	}

	public void clear() {
		versions.clear();
		lastX = Integer.MIN_VALUE;
	}

	@Override
	public int version(int cx, int cz) {
		Integer v = versions.get(((long) cx << 32) ^ (cz & 0xffffffffL));
		return v == null ? 0 : v;
	}

	@Override
	public double height(int x, int z) {
		classify(x, z);
		return lastHeight;
	}

	@Override
	public int cellClass(int x, int z) {
		classify(x, z);
		return lastClass;
	}

	@Override
	public double waterDepth(int x, int z) {
		classify(x, z);
		return lastDepth;
	}

	/** Reads one column (the three queries of a column arrive back to back, so the last column is cached). */
	private void classify(int x, int z) {
		if (x == lastX && z == lastZ) return;
		lastX = x;
		lastZ = z;
		lastDepth = 0.0;
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) {
			lastClass = GroundCell.UNKNOWN;
			lastHeight = Double.NaN;
			return;
		}
		// [rule heightmap] (GV-20: tools/ai/ground_world/WorldClassify ports these rules in this order; test_ground_nav compares the tags)
		int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
		int minY = level.getMinBuildHeight();
		// [rule overhang] GV-16: a chain / bars / lantern hanging over the street with the hull's headroom under it is not the ground (town tram wires)
		top = column.surface(chunk, x, z, top, hullHeight);
		// [rule tunnel] GV-16: a built road column whose heightmap top stands over the road by more than the hull (an RD-3 tunnel: the hill over the
		// bore) is driven on the road's pavement when the bore is open there. GV-20 (台架：真实道路生成器的隧道 / 钢桁架桥): across the road's
		// whole hard width (shoulders too: the bore is 9 wide, the built mask only 5 — the T-72 read a 5-wide strip, under its 3.75 m
		// clearance, and found no way through) and on bridge decks too (the truss bridge's full-width cross beams 12 over the deck read as
		// walls across it every 8 m)
		int road = top < minY ? CampaignRoadQuery.NONE : CampaignRoadQuery.builtClass(level, x, z);
		int deck = top < minY ? com.yourname.radaraddon.campaign.road.RoadDeck.NONE : CampaignRoadQuery.deckY(level, x, z, CampaignRoadQuery.hardRadius());
		if (deck != com.yourname.radaraddon.campaign.road.RoadDeck.NONE && top > deck - 1 + hullHeight) {
			int floor = boreFloor(chunk, x, deck, z);
			if (floor != Integer.MIN_VALUE) top = GroundColumnFloor.roadSurface(top, floor + 1, hullHeight, true);
		}
		// [rule empty]
		if (top < minY) {
			lastClass = GroundCell.UNKNOWN;
			lastHeight = Double.NaN;
			return;
		}
		BlockState state = chunk.getBlockState(pos.set(x, top, z));
		if (gap > 0 && state.is(BlockTags.LOGS)) {
			// MOTION_BLOCKING_NO_LEAVES still reports high horizontal branches. Check clearance on the tracked map only.
			top = underBranches(chunk, x, top, z, minY);
			state = chunk.getBlockState(pos.set(x, top, z));
		}
		FluidState fluid = state.getFluidState();
		// [rule fluid]
		if (!fluid.isEmpty()) {
			if (fluid.is(FluidTags.LAVA)) {
				lastClass = GroundCell.LAVA;
				lastHeight = top + 1.0;
				return;
			}
			// water: walk down to the floor
			int y = top;
			while (y > minY) {
				BlockState bed = chunk.getBlockState(pos.set(x, y, z));
				if (bed.getFluidState().isEmpty()) break;
				if (bed.getBlock() instanceof com.yourname.radaraddon.worldgen.continent.TerraceBlock) {
					lastClass = GroundCell.WATER;
					lastHeight = y + bed.getCollisionShape(level, pos).max(Direction.Axis.Y);
					lastDepth = top + 1.0 - lastHeight;
					return;
				}
				y--;
			}
			lastClass = GroundCell.WATER;
			lastHeight = y + 1.0;
			lastDepth = top - y;
			return;
		}
		// [rule fire]
		if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.MAGMA_BLOCK)) {
			lastClass = GroundCell.LAVA;
			lastHeight = top + 1.0;
			return;
		}
		// [rule trunk]
		if (state.is(BlockTags.LOGS)) {
			// trunk: the ground is under it
			int y = top;
			while (y > minY && chunk.getBlockState(pos.set(x, y, z)).is(BlockTags.LOGS)) y--;
			if (gap > 0 && y > minY && top - y >= 2 && top - y <= 64 && naturalTree(x, y + 1, z)) return;
            lastClass = GroundCell.TREE;
			lastHeight = y + 1.0;
			return;
		}
		// [rule crush] GV-13: a fence / garden wall / glass the tracks crush (before the overhang and tag rules that would call it SOLID)
		if (gap>0 && road==CampaignRoadQuery.NONE && floorMaterial(state)) {
            int bank=bridgeHeight(level,pos,x,z,top,gap);
            if (bank>top) {
                lastHeight=bank+1.0;
                lastClass=GroundCell.OPEN;
                return;
            }
        }
        if (frontTracks && gap==0 && road == CampaignRoadQuery.NONE && earth(state)) {
			int lip = narrowRut(chunk,x,z,top);
			if (lip > top) {
				lastHeight=lip+1.0;
				lastClass=GroundCell.OPEN;
				return;
			}
		}
		if (crushColumn(x, z, top)) return;
		// [rule above] what stands above the surface within the hull height
		for (int dy = 1; dy <= hullHeight; dy++) {
			BlockState above = chunk.getBlockState(pos.set(x, top + dy, z));
			if (above.isAir()) continue;
			if (gap > 0 && above.is(BlockTags.LEAVES) && crushLevel.part(x, top + dy, z) == TreePart.LEAF) continue;
            if (above.is(BlockTags.LEAVES) || above.is(BlockTags.LOGS)) {
				lastClass = GroundCell.TREE;
				lastHeight = top + 1.0;
				return;
			}
			if (!above.getCollisionShape(level, pos).isEmpty()) {
				lastClass = GroundCell.SOLID;
				lastHeight = top + 1.0;
				return;
			}
		}
		// [rule tags]
		if (state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WALLS) || state.is(BlockTags.DOORS)
				|| state.is(BlockTags.TRAPDOORS) || state.getBlock() instanceof AbstractGlassBlock || state.getBlock() instanceof IronBarsBlock
				|| state.is(Blocks.POWDER_SNOW) || state.is(Blocks.CACTUS) || state.is(Blocks.BAMBOO)) {
			lastClass = GroundCell.SOLID;
			lastHeight = top + 1.0;
			return;
		}
		VoxelShape shape = state.getCollisionShape(level, pos.set(x, top, z));
		double surface = shape.isEmpty() ? top + 1.0 : top + shape.max(Direction.Axis.Y);
		// [rule tall]
		if (!shape.isEmpty() && shape.max(Direction.Axis.Y) > 1.0) {
			// anything taller than a block that is not a fence / wall by tag (mod blocks): treat as hard
			lastClass = GroundCell.SOLID;
			lastHeight = surface;
			return;
		}
		lastHeight = surface;
		// [rule built-road]
		if (state.getBlock() instanceof com.yourname.radaraddon.worldgen.continent.TerraceBlock slice)
			state = slice.material().defaultBlockState(); // keep exact contact height, classify by parent material
		if (road != CampaignRoadQuery.NONE) {
			lastClass = GroundCell.ROAD;
		} else if (/* [rule road-blocks] */ state.is(Blocks.DIRT_PATH) || state.is(Blocks.GRAVEL) || state.is(Blocks.COBBLESTONE) || state.is(Blocks.MOSSY_COBBLESTONE)
				|| state.is(BlockTags.STONE_BRICKS) || state.is(Blocks.BRICKS) || state.is(Blocks.SMOOTH_STONE) || state.is(BlockTags.PLANKS)
				|| state.is(Blocks.STONE_BRICK_SLAB) || state.is(Blocks.COBBLESTONE_SLAB)) {
			lastClass = GroundCell.ROAD;
		} else if (/* [rule soft-blocks] */ state.is(BlockTags.SAND) || state.is(Blocks.SOUL_SAND) || state.is(Blocks.SOUL_SOIL) || state.is(Blocks.MUD)
				|| state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.SLIME_BLOCK) || state.is(Blocks.HONEY_BLOCK)
				|| (state.is(Blocks.SNOW) && shape.max(Direction.Axis.Y) >= 0.5)) {
			lastClass = GroundCell.SOFT;
		} else {
			// [rule open]
			lastClass = GroundCell.OPEN;
		}
	}

	/**
	 * GV-20: block y of the road surface under an overhead structure, given the nearest centreline sample's {@code deck} ("first free block
	 * above the pavement"): its pavement (deck − 1), else one step up (the step slab on a grade: the truss bridge's deck under its cross
	 * beams), else one step down — the first whose bore is open; {@link Integer#MIN_VALUE} when none is.
	 */
	private int boreFloor(LevelChunk chunk, int x, int deck, int z) {
		if (boreOpen(chunk, x, deck - 1, z)) return deck - 1;
		if (boreOpen(chunk, x, deck, z)) return deck;
		if (boreOpen(chunk, x, deck - 2, z)) return deck - 2;
		return Integer.MIN_VALUE;
	}

	/** Stay in this loaded column. Never skip water, a low limb, persistent leaves or a solid obstruction. */
	private int underBranches(LevelChunk chunk, int x, int top, int z, int minY) {
		int lowestLog = top, runTop = top;
		int stop = Math.max(minY, top - GroundColumnFloor.SCAN);
		for (int y = top - 1; y >= stop; y--) {
			BlockState b = chunk.getBlockState(pos.set(x, y, z));
			if (b.isAir()) continue;
			if (b.is(BlockTags.LOGS)) {
				if (lowestLog != y + 1) runTop = y;
				lowestLog = y;
				continue;
			}
			if (b.is(BlockTags.LEAVES)) {
				if (b.getFluidState().isEmpty() && crushLevel.part(x, y, z) == TreePart.LEAF) continue;
				return top;
			}
			if (b.getFluidState().isEmpty()) {
				if (b.getCollisionShape(level, pos).isEmpty()) continue;
			}
			if (lowestLog == y + 1) return runTop; // rooted column: let the ordinary tree test decide
			return lowestLog - y > hullHeight ? y : top;
		}
		return top;
	}

	private boolean naturalTree(int x, int y, int z) {
		double massMax = (giant ? TrackCrushTier.GIANT : TrackCrushTier.NORMAL).massMax();
		double speed = TreeScan.routeSpeed(crushLevel, x, y, z, giant, crushMass, massMax);
		if (!Double.isFinite(speed) || speed > 2.75) return false;
		lastClass = GroundCell.CRUSH;
		lastHeight = y;
		lastDepth = speed + .1;
		return true;
	}

    private static boolean floorMaterial(BlockState b) {
        return !b.hasBlockEntity() && b.getFluidState().isEmpty() && (b.is(BlockTags.DIRT)
            || b.is(Blocks.STONE) || b.is(Blocks.GRAVEL) || b.is(Blocks.PACKED_MUD)
            || b.is(Blocks.SPRUCE_PLANKS) || b.is(Blocks.DARK_OAK_PLANKS));
    }

    // A continuous dry depression with two solid shoulders. Reject cliffs, fluid, roofs and unloaded columns.
    public static int bridgeHeight(ServerLevel level, BlockPos.MutableBlockPos pos, int x, int z, int floor, int gap) {
        for(int dx=0;dx<=1;dx++){
            int dz=1-dx;
            int l=rawHeight(level,x-dx,z-dz), r=rawHeight(level,x+dx,z+dz);
            if(l<floor || r<floor) continue;
            int left=1,right=1;
            while(left<=gap && l==floor)l=rawHeight(level,x-(++left)*dx,z-left*dz);
            if(left>gap || l<=floor)continue;
            while(left+right<=gap+1 && r==floor)r=rawHeight(level,x+(++right)*dx,z+right*dz);
            if(left+right>gap+1 || l<=floor || r<=floor || Math.abs(l-r)>1 || Math.max(l,r)>floor+5)continue;
            if(!shoulder(level,pos,x,z,-dx,-dz,left,l) || !shoulder(level,pos,x,z,dx,dz,right,r))continue;
            boolean ok=true;
            for(int k=1-left;k<right;k++){
                int px=x+dx*k,pz=z+dz*k;
                var ch=level.getChunkSource().getChunkNow(px>>4,pz>>4);
                if(ch==null || rawHeight(level,px,pz)!=floor || !floorMaterial(ch.getBlockState(pos.set(px,floor,pz)))){ok=false;break;}
            }
            if(ok)return Math.min(l,r);
        }
        return floor;
    }

    private static boolean shoulder(ServerLevel level, BlockPos.MutableBlockPos pos, int x,int z,int dx,int dz,int step,int lip){
        for(int i=0;i<2;i++){
            int px=x+dx*(step+i),pz=z+dz*(step+i);
            int top=rawHeight(level,px,pz);
            if(top<lip-1 || top>lip+1)return false;
            var ch=level.getChunkSource().getChunkNow(px>>4,pz>>4);
            if(ch==null)return false;
            var st=ch.getBlockState(pos.set(px,top,pz));
            if(!floorMaterial(st) || !st.isCollisionShapeFullBlock(level,pos))return false;
        }
        return true;
    }

    private static boolean earth(BlockState b) {
		return (b.is(Blocks.GRASS_BLOCK) || b.is(Blocks.DIRT) || b.is(Blocks.COARSE_DIRT))
				&& b.getFluidState().isEmpty() && !b.hasBlockEntity();
	}

	// A narrow, dry slot in the ground cannot swallow a tracked hull. The
	// normal map would mark the slot AND both sides as cliffs. Only bridge
	// one cell between two level grass/dirt banks with firm outer shoulders.
	// Never infer support across a second void or look up a missing chunk.
	private int narrowRut(LevelChunk center,int x,int z,int floor) {
		for(int axis=0;axis<2;axis++){
			int dx=axis,dz=1-axis;
			int lip=rawHeight(x+dx,z+dz);
			if(lip<=floor || lip>floor+4 || rawHeight(x-dx,z-dz)!=lip)continue;
			if(!bank(x+dx,z+dz,lip) || !bank(x-dx,z-dz,lip))continue;
			int a=rawHeight(x+2*dx,z+2*dz),b=rawHeight(x-2*dx,z-2*dz);
			if(!shoulders(floor,lip,a,b) || !bank(x+2*dx,z+2*dz,a) || !bank(x-2*dx,z-2*dz,b))continue;
			for(int y=floor+1;y<=lip+hullHeight;y++)
				if(!center.getBlockState(pos.set(x,y,z)).isAir())return floor;
			return lip;
		}
		return floor;
	}
	static boolean shoulders(int floor,int lip,int a,int b){
		return lip>floor && lip<=floor+4 && a>=lip-1 && a<=lip && b>=lip-1 && b<=lip;
	}
	private int rawHeight(int x,int z){return rawHeight(level,x,z);}
	private static int rawHeight(ServerLevel level,int x,int z){
		var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
		return chunk==null?Integer.MIN_VALUE:chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
	}
	private boolean bank(int x,int z,int lip){
		var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
		if(chunk==null || !earth(chunk.getBlockState(pos.set(x,lip,z))))return false;
		for(int y=lip+1;y<=lip+hullHeight;y++){
			var block=chunk.getBlockState(pos.set(x,y,z));
			if(!block.isAir() && !block.is(Blocks.GRASS) && !block.is(Blocks.FERN))return false;
		}
		return true;
	}

	/** GV-16: the pavement at y has collision and the hull's height over it has none (no fluid): a tunnel bore is open there. */
	private boolean boreOpen(LevelChunk chunk, int x, int y, int z) {
		if (chunk.getBlockState(pos.set(x, y, z)).getCollisionShape(level, pos).isEmpty()) return false;
		for (int dy = 1; dy <= hullHeight; dy++) {
			BlockState s = chunk.getBlockState(pos.set(x, y + dy, z));
			if (!s.getFluidState().isEmpty() || !s.getCollisionShape(level, pos).isEmpty()) return false;
		}
		return true;
	}

	/** Top block y of the MOTION_BLOCKING_NO_LEAVES heightmap at a column; {@link Integer#MIN_VALUE} when its chunk is not loaded. */
	private int topAt(int x, int z) {
		LevelChunk c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		return c == null ? Integer.MIN_VALUE : column.surface(c, x, z, c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15), hullHeight);
	}

	/**
	 * GV-13: is column (x, z) with top block {@code top} a crushable obstacle? Along x and along z it looks up to {@link TrackCrush#THICK_MAX}
	 * columns each way for ground lower than the top (a column taller than this one or an unloaded one ends that axis: not thin); the
	 * thinner axis wins. The ground on both sides may differ by one block (a kerb), the obstacle stands 1..{@link #crushRise} over the
	 * higher side, and every block of it must pass the crush rule for that thickness. Sets the CRUSH result and returns true.
	 */
	private boolean crushColumn(int x, int z, int top) {
		// cheap exit for ordinary ground: no side lower than this column (a three-thick wall's middle column is missed; it needs about 3×
		// the speed of a two-thick one and is over crushNeedMax anyway)
		int lower = 0;
		if (topAt(x + 1, z) <= top - 1) lower++;
		if (topAt(x - 1, z) <= top - 1) lower++;
		if (topAt(x, z + 1) <= top - 1) lower++;
		if (topAt(x, z - 1) <= top - 1) lower++;
		if (lower == 0) return false;
		int bestThick = Integer.MAX_VALUE, floor = Integer.MIN_VALUE;
		for (int axis = 0; axis < 2; axis++) {
			int dx = axis == 0 ? 1 : 0, dz = axis == 0 ? 0 : 1;
			int kp = 0, km = 0, tp = Integer.MIN_VALUE, tm = Integer.MIN_VALUE;
			for (int k = 1; k <= TrackCrush.THICK_MAX && kp == 0; k++) {
				int t = topAt(x + dx * k, z + dz * k);
				if (t == Integer.MIN_VALUE || t > top) break;
				if (t <= top - 1) {
					kp = k;
					tp = t;
				}
			}
			if (kp == 0) continue;
			for (int k = 1; k <= TrackCrush.THICK_MAX && km == 0; k++) {
				int t = topAt(x - dx * k, z - dz * k);
				if (t == Integer.MIN_VALUE || t > top) break;
				if (t <= top - 1) {
					km = k;
					tm = t;
				}
			}
			if (km == 0 || Math.abs(tp - tm) > 1) continue;
			int thick = kp + km - 1, f = Math.max(tp, tm);
			if (thick <= TrackCrush.THICK_MAX && thick < bestThick && top - f >= 1 && top - f <= crushRise) {
				bestThick = thick;
				floor = f;
			}
		}
		if (floor == Integer.MIN_VALUE) return false;
		int count = top - floor;
		if (count > crushUp.length) return false;
		// GV-20 (towns v37+: a sloped street's half-slab steps, a slab strip between lower columns read as a 0.5 wall needing 5.1 m/s and
		// narrowed main streets to 7 m): one block whose collision tops out at half a block is a step the hull drives onto, not a wall
		if (count == 1) {
			LevelChunk c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
			VoxelShape step = c == null ? null : c.getBlockState(pos.set(x, top, z)).getCollisionShape(level, pos);
			if (step != null && !step.isEmpty() && step.max(Direction.Axis.Y) <= HALF_STEP) return false;
		}
		for (int k = 0; k < count; k++) {
			TrackCrushBlock b = crushLevel.block(x, floor + 1 + k, z, bestThick);
			if (!TrackCrush.eligible(b)) return false;
			crushUp[k] = b;
		}
		double need = TrackCrush.thin(crushUp, count) ? CRUSH_THIN : Math.sqrt(2.0 * TrackCrush.specific(crushUp, count, crushMass));
		lastClass = GroundCell.CRUSH;
		lastHeight = floor + 1.0;
		lastDepth = need;
		return true;
	}
}
