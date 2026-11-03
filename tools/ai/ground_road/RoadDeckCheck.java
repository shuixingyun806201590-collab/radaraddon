import com.yourname.radaraddon.campaign.road.RoadDeck;

/**
 * GV-16 unit checks of {@link RoadDeck}: the pavement height of the nearest built centerline sample within the road's half width, across
 * chunk edges. Kept out of tools/ai/ground_nav (the tac / chain / campaign benches compile that folder without campaign/road).
 * Prints one "COLUMN deck-name PASS|FAIL got=.. want=.." line per case; test_ground_nav.py requires every line PASS.
 */
public final class RoadDeckCheck {
	private RoadDeckCheck() {
	}

	public static void main(String[] args) {
		RoadDeck d = new RoadDeck();
		for (int x = 10; x <= 40; x++) d.add(x, 7, x < 25 ? 65 : 66);   // a road along z = 7 crossing the chunk edges at x = 16 and 32
		deck("on-centerline", d.y(12, 7, 4.5), 65);
		deck("edge-of-road", d.y(20, 11, 4.5), 65);
		deck("across-chunk-edge", d.y(16, 3, 4.5), 65);
		deck("nearest-sample-wins", d.y(30, 8, 4.5), 66);
		deck("off-road", d.y(20, 13, 4.5), RoadDeck.NONE);
	}

	static void deck(String name, int got, int want) {
		System.out.println("COLUMN deck-" + name + " " + (got == want ? "PASS" : "FAIL") + " got=" + got + " want=" + want);
	}
}
