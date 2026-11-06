import com.yourname.radaraddon.ai.ground.nav.GroundCell;
import com.yourname.radaraddon.campaign.road.RoadDeck;
import com.yourname.radaraddon.campaign.road.RoadMask;

import java.util.Locale;

/**
 * GV-20 rule-by-rule checks of {@link WorldClassify} (the offline {@code GroundTerrainLevel.classify}): one tiny block world per rule of
 * the game reader — heightmap top, thin overhang (tram chain; GV-20 a fence + chain bracket high over a pavement), the road surface under
 * an overhead structure (GV-20: a tunnel bore's shoulder outside the built mask, a truss deck's step slab under its cross beam), water,
 * lava, fire, trunk, a crushable fence, what stands within the hull height, the fence / wall / trapdoor tags, a tall shape, the built
 * road class, the ROAD and SOFT block lists. Ground: grass at y 64 (surface 65). Prints "COLUMN name PASS|FAIL got=.. want=.."; the
 * test ({@code test_ground_nav.py}) requires every line PASS and mutates the port to see the cases fail.
 */
public final class ClassifyCheck {
	private ClassifyCheck() {
	}

	static WorldVoxels flat() {
		return new WorldVoxels(new WorldVoxels.Base() {
			@Override
			public String at(int x, int y, int z) {
				return y < 64 ? "stone" : y == 64 ? "grass_block" : null;
			}

			@Override
			public int high(int x, int z) {
				return 70;
			}
		});
	}

	static int fails;

	static void col(String name, WorldClassify c, int x, int z, int wantClass, double wantHeight) {
		c.classify(x, z);
		boolean ok = c.lastClass == wantClass && (Double.isNaN(wantHeight) ? Double.isNaN(c.lastHeight) : Math.abs(c.lastHeight - wantHeight) < 1e-6);
		if (!ok) fails++;
		System.out.println(String.format(Locale.ROOT, "COLUMN classify-%s %s got=%s/%.4f want=%s/%.4f", name, ok ? "PASS" : "FAIL", WorldClassify.className(c.lastClass),
				c.lastHeight, WorldClassify.className(wantClass), wantHeight));
	}

	public static void main(String[] args) {
		WorldVoxels v = flat();
		RoadMask built = new RoadMask(), bridges = new RoadMask();
		RoadDeck deck = new RoadDeck();
		// [rule heightmap] / [rule open]: plain grass
		// [rule road-blocks]: a dirt path (15/16 high)
		v.set(10, 64, 0, "dirt_path");
		// [rule soft-blocks]: sand; snow 6 layers on grass
		v.set(12, 64, 0, "sand");
		for (int x = 13; x <= 15; x++) for (int z = -1; z <= 1; z++) v.set(x, 65, z, "snow[layers=6]");   // a snowfield (one patch alone is crushable)
		// [rule fluid]: water 3 deep (floor 61), lava
		for (int y = 61; y <= 64; y++) v.set(20, y, 0, y == 61 ? "stone" : "water");
		v.set(22, 64, 0, "lava");
		// [rule fire]: magma
		v.set(24, 64, 0, "magma_block");
		// [rule trunk]: an oak trunk 5 high
		for (int y = 65; y < 70; y++) v.set(26, y, 0, "oak_log");
		// [rule above]: leaves 2 over the ground (canopy too low; not in the heightmap); a flower pot 2 over the ground (collision, not in the
		// heightmap: no blocksMotion)
		v.set(28, 66, 0, "oak_leaves");
		v.set(30, 66, 0, "flower_pot");
		// [rule crush]: a lone oak fence on the grass (ground both sides one lower): the tracks crush it at any speed
		v.set(32, 65, 10, "oak_fence");
		// [rule tags]: a stone brick wall (a bridge rail, a line along z) between the ground and a drop (no crush: across it the sides differ
		// by more than one block, along it the wall goes on)
		for (int z = 7; z <= 13; z++) {
			v.set(34, 65, z, "stone_brick_wall");
			for (int y = 58; y <= 64; y++) v.set(35, y, z, "air");
		}
		// a closed trapdoor awning 2 over the pavement: the 3-high hull cannot pass under it
		v.set(36, 64, 20, "smooth_stone");
		v.set(36, 67, 20, "dark_oak_trapdoor");
		// [rule crush] GV-20: a strip of bottom slabs across a street (a sloped town street's step, ground lower on both sides along x) is a
		// half step the hull drives onto, not a crushable wall
		for (int z = 9; z <= 11; z++) v.set(90, 65, z, "smooth_stone_slab[type=bottom]");
		// [rule tall]: a mod block taller than a block reads hard: (none in the vanilla table: a fence gate stands 1.5 but is tagged)
		// [rule overhang]: a tram chain 7 over the street (GV-16)
		v.set(40, 72, 0, "chain[axis=x]");
		// [rule layer] GV-20: a fence + chain bracket 20 over a pavement (a town façade): the pavement is the surface
		v.set(42, 64, 0, "smooth_stone");
		v.set(42, 85, 0, "dark_oak_fence");
		v.set(42, 84, 0, "chain");
		// [rule built-road]: a coarse-dirt shoulder of a built road reads ROAD through the mask
		built.disc(50, 0, 0.5);
		v.set(50, 64, 0, "coarse_dirt");
		// [rule tunnel] GV-20: a bore under a hill — pavement at 64 (deck "first free" 65), hill 68..80 over it, bore 65..67 open; the
		// column 4 off the centreline is outside the built mask (half width + 0.5 = 2.5) but inside the hard width (4.5)
		deck.add(60, 0, 65);
		built.disc(60, 0, 2.5);
		for (int x = 56; x <= 64; x++) {
			v.set(x, 64, 0, x >= 58 && x <= 62 ? "dirt_path" : "grass_block");
			for (int y = 68; y <= 80; y++) v.set(x, y, 0, "stone");
		}
		// [rule tunnel] GV-20: a truss deck under its full-width cross beam 12 over it, a step slab on the low side of a grade (pavement
		// 64 + slab at 65: the sample's "first free" 65 is under the slab)
		deck.add(80, 0, 65);
		bridges.disc(80, 0, 4.5);
		for (int x = 76; x <= 84; x++)
			for (int z = -1; z <= 1; z++) {
				v.set(x, 64, z, "stone_bricks");
				v.set(x, 77, z, "waxed_cut_copper");
			}
		for (int z = -1; z <= 1; z++) v.set(80, 65, z, "mud_brick_slab");
		WorldClassify c = new WorldClassify(v, built, bridges, deck);
		col("grass", c, 0, 0, GroundCell.OPEN, 65.0);
		col("dirt-path", c, 10, 0, GroundCell.ROAD, 64.9375);
		col("sand", c, 12, 0, GroundCell.SOFT, 65.0);
		col("snow-6", c, 14, 0, GroundCell.SOFT, 65.625);
		col("water", c, 20, 0, GroundCell.WATER, 62.0);
		col("lava", c, 22, 0, GroundCell.LAVA, 65.0);
		col("magma", c, 24, 0, GroundCell.LAVA, 65.0);
		col("trunk", c, 26, 0, GroundCell.TREE, 65.0);
		col("low-leaves", c, 28, 0, GroundCell.TREE, 65.0);
		col("low-pot", c, 30, 0, GroundCell.SOLID, 65.0);
		col("fence-crush", c, 32, 10, GroundCell.CRUSH, 65.0);
		col("rail-wall", c, 34, 10, GroundCell.SOLID, 66.0);
		col("awning-2", c, 36, 20, GroundCell.SOLID, 68.0);
		col("tram-chain", c, 40, 0, GroundCell.OPEN, 65.0);
		col("hanging-fence", c, 42, 0, GroundCell.ROAD, 65.0);
		col("built-shoulder", c, 50, 0, GroundCell.ROAD, 65.0);
		col("tunnel-pavement", c, 60, 0, GroundCell.ROAD, 64.9375);
		col("tunnel-shoulder", c, 64, 0, GroundCell.OPEN, 65.0);
		col("truss-deck", c, 77, 0, GroundCell.ROAD, 65.0);
		col("truss-step-slab", c, 80, 0, GroundCell.ROAD, 65.5);
		col("street-slab-step", c, 90, 10, GroundCell.OPEN, 65.5);
		System.out.println(fails == 0 ? "CLASSIFY ALL PASS" : "CLASSIFY FAIL " + fails);
	}
}
