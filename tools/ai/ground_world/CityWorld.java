import com.yourname.radaraddon.campaign.city.CityNature;
import com.yourname.radaraddon.campaign.city.CityParams;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.city.CityPlanner;
import com.yourname.radaraddon.campaign.city.CitySiting;

/**
 * GV-20: a town (or the capital) as the campaign builds it — a {@code city-tests} scene (real 1.20.1 terrain samples "mc-*", the
 * synthetic plain / capital grounds), the real planner's plan on it ({@link CityPlanner#plan}, with the radius, province and seed
 * {@code CityChecks.run} gives that scene: {@link CitySiting#radius} for the real sites, {@link CityParams#CAPITAL_RADIUS} and its own seed for
 * the capital) and every block the plan writes laid over the scene's ground (grass top, dirt, stone, water up to the scene's water
 * level), as {@code CityPreview.blockAt} assembles it. A town has no campaign road mask: its streets read by their blocks.
 */
final class CityWorld {
	final CityChecks.Scene scene;
	final CityParams params;
	final CityPlan plan;
	final WorldVoxels voxels;

	CityWorld(String name) {
		CityChecks.Scene s = null;
		for (CityChecks.Scene c : CityChecks.scenes()) if (c.name.equals(name)) s = c;
		if (s == null) throw new IllegalArgumentException("no city scene " + name);
		scene = s;
		CityParams p = new CityParams();
		CityParams sp = p.copy();
		if (s.name.startsWith("mc-")) sp.radius = CitySiting.radius(s, s.cx, s.cz, p.radius);
		sp.province = CityChecks.PROVINCE.getOrDefault(s.name, -1);
		if (s.name.equals("capital")) {
			sp.radius = CityParams.CAPITAL_RADIUS;
			sp.capital = true;
		}
		sp.climate = CityNature.climate(s.name);   // TK-020: the town the city checks plan (its biome's nature too)
		params = sp;
		plan = CityPlanner.plan(s, sp, s.cx, s.cz, s.entry, CityChecks.seedOf(s.name));
		final CityChecks.Scene g = s;
		voxels = new WorldVoxels(new WorldVoxels.Base() {
			@Override
			public String at(int x, int y, int z) {
				int gr = g.ground(x, z);
				if (y > gr) return (y <= 63 && (g.wet(x, z) || gr < 63)) || (g.wet(x, z) && y <= g.water(x, z)) ? "water" : null;
				return y == gr ? "grass_block" : y > gr - 3 ? "dirt" : "stone";
			}

			@Override
			public int high(int x, int z) {
				return Math.max(g.ground(x, z), Math.max(63, g.water(x, z))) + 1;
			}
		});
		plan.forEach((x, y, z, id) -> voxels.set(x, y, z, id));
	}
}
