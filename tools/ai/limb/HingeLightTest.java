import com.yourname.radaraddon.limb.art.LimbHingeModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;

/**
 * LIMB-14b offline: which side a limb base / hinge quad reads its light from when neighbours are solid
 * (LimbHingeModel#lightSide), and which quads lie flat on the cell's face (LimbHingeModel#onFace, dropped against a solid
 * neighbour). Run: javac -d out -sourcepath src/main/java -cp <mc classpath> tools/ai/limb/HingeLightTest.java; java ...
 */
public final class HingeLightTest {
	private static int pass, fail;

	private static void check(boolean ok, String what) {
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL " + what);
		}
	}

	private static int mask(Direction... ds) {
		int m = 0;
		for (Direction d : ds) {
			m |= 1 << d.get3DDataValue();
		}
		return m;
	}

	/** A quad with corners (block units) and the block vertex format's 8 ints a corner (x y z first). */
	private static BakedQuad quad(Direction d, float[][] c) {
		int[] v = new int[32];
		for (int i = 0; i < 4; i++) {
			v[i * 8] = Float.floatToRawIntBits(c[i][0]);
			v[i * 8 + 1] = Float.floatToRawIntBits(c[i][1]);
			v[i * 8 + 2] = Float.floatToRawIntBits(c[i][2]);
		}
		return new BakedQuad(v, -1, d, null, true);
	}

	public static void main(String[] args) {
		// a base set in a wall facing south: every neighbour solid but the front
		int wall = mask(Direction.UP, Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.WEST);
		check(LimbHingeModel.lightSide(Direction.SOUTH, wall) == Direction.SOUTH, "an open side keeps its own light");
		check(LimbHingeModel.lightSide(Direction.NORTH, wall) == Direction.SOUTH, "a face toward the wall reads the open opposite side (same shade)");
		check(LimbHingeModel.lightSide(Direction.EAST, wall) == Direction.SOUTH, "a face into the wall with its opposite solid too reads the open front");
		check(LimbHingeModel.lightSide(Direction.UP, wall) == Direction.SOUTH, "a face under a solid block reads the open front");
		check(LimbHingeModel.lightSide(Direction.DOWN, wall) == Direction.SOUTH, "a face over a solid block reads the open front");
		// on the ground: only below solid
		int ground = mask(Direction.DOWN);
		check(LimbHingeModel.lightSide(Direction.DOWN, ground) == Direction.UP, "a bottom face on the ground reads from above");
		check(LimbHingeModel.lightSide(Direction.EAST, ground) == Direction.EAST, "an open side face is left as it is");
		// solid east only: east reads west (east / west share a shade)
		check(LimbHingeModel.lightSide(Direction.EAST, mask(Direction.EAST)) == Direction.WEST, "east against a block reads west");
		// on the cell's face or not
		float[][] eastFace = {{1, 0, 0}, {1, 1, 0}, {1, 1, 1}, {1, 0, 1}};
		float[][] inside = {{0.7F, 0, 0}, {0.7F, 1, 0}, {0.7F, 1, 1}, {0.7F, 0, 1}};
		float[][] westFace = {{0, 0, 0}, {0, 1, 0}, {0, 1, 1}, {0, 0, 1}};
		check(LimbHingeModel.onFace(quad(Direction.EAST, eastFace), Direction.EAST), "a quad flat on the east face is on it");
		check(!LimbHingeModel.onFace(quad(Direction.EAST, inside), Direction.EAST), "a quad inside the cell facing east is not");
		check(LimbHingeModel.onFace(quad(Direction.WEST, westFace), Direction.WEST), "a quad flat on the west face is on it");
		check(!LimbHingeModel.onFace(quad(Direction.WEST, eastFace), Direction.WEST), "a west-facing quad on the east plane is not on the west face");
		System.out.println("hinge light: " + pass + "/" + (pass + fail) + " checks passed");
		if (fail > 0) {
			System.exit(1);
		}
	}
}
