import com.yourname.radaraddon.ai.ground.nav.GroundColumnFloor;

/**
 * GV-16 unit checks of {@link GroundColumnFloor#depth}: the town tram wires (chain 7 above each track, 8 above the street across it) must
 * not be the ground; slab roads, low thin roofs, full-block bridge decks and lantern-topped masts keep their top. Prints one
 * "COLUMN name PASS|FAIL got=.. want=.." line per case; test_ground_nav.py requires every line PASS.
 */
public final class ColumnFloorCheck {
	static final int A = GroundColumnFloor.AIR, T = GroundColumnFloor.THIN, S = GroundColumnFloor.SOLID, F = GroundColumnFloor.FLUID;

	private ColumnFloorCheck() {
	}

	public static void main(String[] args) {
		check("contact-wire-7-over-track", new int[] {T, A, A, A, A, A, A, S}, 3, 7);
		check("span-wire-8-across-street", new int[] {T, A, A, A, A, A, A, A, S}, 3, 8);
		check("two-thin-layer", new int[] {T, T, A, A, A, A, S}, 3, 6);
		check("wire-over-water", new int[] {T, A, A, A, A, A, F}, 3, 6);
		check("slab-road-keeps-top", new int[] {T, S}, 3, 0);
		check("low-thin-roof-is-obstacle", new int[] {T, A, A, S}, 3, 0);
		check("full-bridge-deck-keeps-top", new int[] {S, A, A, A, A, A, F}, 3, 0);
		check("lantern-on-mast-keeps-top", new int[] {T, S, S, S, S}, 3, 0);
		check("three-thin-too-thick", new int[] {T, T, T, A, A, A, A, S}, 3, 0);
		check("no-floor-within-scan", new int[] {T, A, A, A, A, A, A, A, A, A, A, A, A, A, A, A}, 3, 0);
		check("headroom-exact", new int[] {T, A, A, A, S}, 3, 4);
		// GV-16 road tunnels: GroundColumnFloor.roadSurface(top, deckFree, headroom, boreOpen)
		road("tunnel-under-hill", 90, 65, 3, true, 64);
		road("open-road-keeps-top", 64, 65, 3, true, 64);
		road("lamp-on-shoulder-keeps-top", 67, 65, 3, true, 67);
		road("rock-beside-bore-keeps-top", 90, 65, 3, false, 90);
		road("no-deck-keeps-top", 90, GroundColumnFloor.NO_DECK, 3, true, 90);
		road("just-over-headroom", 68, 65, 3, true, 64);
	}

	static void road(String name, int top, int deckFree, int headroom, boolean boreOpen, int want) {
		int got = GroundColumnFloor.roadSurface(top, deckFree, headroom, boreOpen);
		System.out.println("COLUMN road-" + name + " " + (got == want ? "PASS" : "FAIL") + " got=" + got + " want=" + want);
	}

	static void check(String name, int[] kinds, int headroom, int want) {
		int got = GroundColumnFloor.depth(kinds, kinds.length, headroom, GroundColumnFloor.THIN_MAX);
		System.out.println("COLUMN " + name + " " + (got == want ? "PASS" : "FAIL") + " got=" + got + " want=" + want);
	}
}
