import com.yourname.radaraddon.airc.AircGrid;

import java.util.ArrayList;
import java.util.List;

/**
 * AIRC test hulls shared by the checks and the benchmarks: a curved warship hull with a known list of doorway and hatch cells (the
 * ground truth for the room segmentation).
 */
public final class AircTestShips {
	public final AircGrid grid;
	/** Block positions {x, y, z} of every doorway and hatch cell (free cells in a bulkhead, a deck or the deckhouse wall). */
	public final List<int[]> openings = new ArrayList<>();

	private AircTestShips(AircGrid grid) {
		this.grid = grid;
	}

	/**
	 * A hull L long (x), D deep (y), B wide (z): one-cell plating on a curved form, an inner bottom, two decks with hatches, transverse
	 * bulkheads with doors above the lower deck, a deckhouse with a door.
	 */
	public static AircTestShips ship(int L, int D, int B, int bulkheads) {
		int top = D + Math.max(4, D / 5);
		AircTestShips ship = new AircTestShips(AircGrid.ofBounds(0, 0, 0, L - 1, top - 1, B - 1));
		AircGrid g = ship.grid;
		boolean[] in = new boolean[L * D * B];
		for (int y = 0; y < D; y++) {
			double section = Math.pow(Math.min(1.0, (y + 1) / (0.3 * D)), 0.5);
			for (int x = 0; x < L; x++) {
				double plan = 1 - Math.pow(Math.abs(2 * (x + 0.5) / L - 1), 2.5);
				double half = 0.5 * B * Math.pow(Math.max(0, plan), 0.7) * section;
				if (half < 0.5) continue;
				for (int z = 0; z < B; z++) if (Math.abs(z + 0.5 - 0.5 * B) <= half) in[x + L * (z + B * y)] = true;
			}
		}
		int innerBottom = Math.max(2, D / 13), deck1 = (int) (0.35 * D), deck2 = (int) (0.65 * D), mid = B / 2;
		int spacing = L / (bulkheads + 1);
		for (int y = 0; y < D; y++) for (int z = 0; z < B; z++) for (int x = 0; x < L; x++) {
			if (!in[x + L * (z + B * y)]) continue;
			boolean edge = y == D - 1 || y == 0 || x == 0 || x == L - 1 || z == 0 || z == B - 1 || !in[x - 1 + L * (z + B * y)] || !in[x + 1 + L * (z + B * y)]
					|| !in[x + L * (z - 1 + B * y)] || !in[x + L * (z + 1 + B * y)] || !in[x + L * (z + B * (y - 1))];
			boolean plate = edge || y == innerBottom;
			boolean opening = false;
			if (y == deck1 || y == deck2) {
				boolean hatch = x % 25 == 12 && (z == mid || z == mid + 1);
				plate |= !hatch;
				opening |= hatch;
			}
			if (x % spacing == spacing / 2 && x / spacing < bulkheads) {
				boolean door = z == mid && ((y > deck1 && y <= deck1 + 2) || (y > deck2 && y <= deck2 + 2));
				plate |= !door;
				opening |= door;
			}
			if (plate) g.setBlock(x, y, z, true);
			else if (opening) ship.openings.add(new int[]{x, y, z});
		}
		// deckhouse: a shell on the main deck with a 1x2 door
		int hx0 = L / 2 - L / 10, hx1 = L / 2 + L / 10, hz0 = mid - B / 5, hz1 = mid + B / 5;
		for (int y = D; y < top; y++) for (int z = hz0; z < hz1; z++) for (int x = hx0; x < hx1; x++) {
			boolean wall = y == top - 1 || x == hx0 || x == hx1 - 1 || z == hz0 || z == hz1 - 1;
			boolean door = x == hx0 && z == mid && y < D + 2;
			if (wall && !door) g.setBlock(x, y, z, true);
			else if (door) ship.openings.add(new int[]{x, y, z});
		}
		return ship;
	}
}
