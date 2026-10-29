import com.yourname.radaraddon.ai.ground.nav.GroundCell;
import com.yourname.radaraddon.ai.ground.nav.GroundNavStatus;

import java.util.ArrayList;
import java.util.List;

/** The scenario library of the GV-2 harness (card section 4): ≥ 30 synthetic voxel maps with their gates. */
final class ScenarioLib {
	static final double EAST = Math.PI / 2, WEST = -Math.PI / 2, NORTH = 0.0, SOUTH = Math.PI;
	static final double FORD = 1.0;

	static SynthTerrain std() {
		return new SynthTerrain(-64, -96, 320, 320, FORD);
	}

	/** Standard west -> east run across the 320 x 320 map. */
	static Scenario we(String name, SynthTerrain t) {
		Scenario s = new Scenario(name);
		s.terrain = t;
		s.vehicle(-30, 60, EAST, 230, 60);
		return s;
	}

	/** Flattens a disc (vehicle spawn / goal pads) to the height at its centre. */
	static void pad(SynthTerrain t, double cx, double cz, double r) {
		double hc = t.trueHeight(cx, cz);
		double blend = 12.0;
		for (int z = (int) Math.floor(cz - r - blend); z <= cz + r + blend; z++) for (int x = (int) Math.floor(cx - r - blend); x <= cx + r + blend; x++) {
			if (!t.inside(x, z)) continue;
			double d = Math.hypot(x + 0.5 - cx, z + 0.5 - cz);
			if (d <= r) t.hgt[t.idx(x, z)] = (float) hc;
			else if (d < r + blend) {
				// ramp from the pad height to the terrain over the blend band (no cliff around the pad)
				double f = (d - r) / blend;
				int i = t.idx(x, z);
				t.hgt[i] = (float) Math.round(hc + (t.hgt[i] - hc) * f);
			}
		}
	}

	static void houses(SynthTerrain t, int ax, int az, int bx, int bz, int size, int pitch) {
		t.fill(ax - 6, az - 6, bx + 6, bz + 6, GroundCell.ROAD);
		for (int z = az; z + size <= bz; z += pitch) for (int x = ax; x + size <= bx; x += pitch) t.fill(x, z, x + size, z + size, GroundCell.SOLID);
	}

	static List<Scenario> all() {
		List<Scenario> l = new ArrayList<>();
		Scenario s;

		l.add(we("flat", std()));

		l.add(we("hills_gentle", std().hills(8, 60, 1)));

		s = we("hills_steep", std().hills(12, 110, 2));
		pad(s.terrain, -30, 60, 10);
		pad(s.terrain, 230, 60, 10);
		s.maxRatio = 1.4;
		l.add(s);

		s = we("ridge_climb", std().smoothHills(2, 50, 11).ridgeX(100, 10, 12));
		s.crestX = 100;
		s.maxCrestSpeedFraction = 0.7;
		l.add(s);

		s = new Scenario("ridge_diag");
		s.terrain = std().ridgeX(100, 11, 12);
		s.vehicle(0, -60, EAST, 200, 180);
		l.add(s);

		// hillside: a 23° slope band (steeper than the 20° side limit) between two flats; the straight line would traverse it across
		s = new Scenario("hillside");
		s.terrain = std();
		for (int z = -96; z < 224; z++) for (int x = -64; x < 256; x++) {
			double zz = z + 0.5;
			double hh = zz < 40 ? 64 : zz > 120 ? 64 + 0.42 * 80 : 64 + 0.42 * (zz - 40);
			s.terrain.hgt[s.terrain.idx(x, z)] = (float) (Math.round(hh * 4) / 4.0);
		}
		s.vehicle(-30, 20, EAST, 230, 150);
		s.maxRatio = 1.6;
		l.add(s);

		s = we("cliff_terrace", std().raise(100, -96, 256, 224, 3));
		for (int i = 0; i < 9; i++) s.terrain.setHeight(76 + i * 3, 150, 79 + i * 3, 170, 64 + (i + 1) * 3.0 / 9.0);
		s.terrain.setHeight(76, 150, 100, 170, 64);
		for (int i = 1; i <= 3; i++) s.terrain.setHeight(76 + i * 8, 150, 100, 170, 64 + i);
		l.add(s);

		// ledge: a 1.5-block step across the map (the gradient window reads it as tan 0.5, under the climb limit) with a ramp far south;
		// only the step rule (maxStep 1) sends the route round by the ramp
		s = we("ledge", std().raise(100, -96, 256, 224, 1.5));
		for (int i = 0; i < 6; i++) s.terrain.setHeight(94 + i, 150, 95 + i, 170, 64 + (i + 1) * 1.5 / 6.0);
		l.add(s);

		s = we("canyon", std().raise(95, -96, 106, -70, 0).raise(95, -70, 106, 224, -10));
		l.add(s);

		s = we("river_bridge", std().water(90, -96, 110, 224, 3));
		s.terrain.setHeight(90, 20, 110, 26, 64).fill(90, 20, 110, 26, GroundCell.ROAD);
		for (int x = 90; x < 110; x++) for (int z = 20; z < 26; z++) s.terrain.depth[s.terrain.idx(x, z)] = 0;
		l.add(s);

		s = we("river_ford", std().water(90, -96, 110, 224, 3));
		for (int x = 90; x < 110; x++) for (int z = 120; z < 140; z++) {
			int i = s.terrain.idx(x, z);
			s.terrain.depth[i] = 3;
			s.terrain.hgt[i] = 64 - 0.75f;
		}
		l.add(s);

		s = we("shallows", std().water(70, -96, 130, 224, 0.75));
		l.add(s);

		s = we("forest", std().forest(0.6, 3, -40, 40, -20, 80).forest(0.0, 0, 0, 0, 0, 0));
		s.terrain.disc(230, 60, 6, GroundCell.OPEN);
		s.terrain.disc(-30, 60, 6, GroundCell.OPEN);
		s.maxRatio = 1.4;
		l.add(s);

		s = we("forest_road", std().forest(1.4, 4, -40, 40, -20, 80));
		s.terrain.fill(-64, 56, 256, 64, GroundCell.ROAD);
		s.terrain.disc(230, 60, 6, GroundCell.OPEN);
		s.minRoadFraction = 0.7;
		l.add(s);

		s = we("village", std());
		houses(s.terrain, 40, -20, 180, 140, 10, 22);
		l.add(s);

		s = we("road_preference", std().fill(-64, -96, 256, 224, GroundCell.SOFT));
		for (int x = -64; x < 60; x++) s.terrain.fill(x, 56, x + 1, 64, GroundCell.ROAD);
		for (int i = 0; i <= 80; i++) {
			double a = Math.PI * i / 80.0;
			double cx = 100 + 40 * -Math.cos(a), cz = 60 + 30 * Math.sin(a);
			s.terrain.disc(cx, cz, 4, GroundCell.ROAD);
		}
		for (int x = 140; x < 256; x++) s.terrain.fill(x, 56, x + 1, 64, GroundCell.ROAD);
		s.minRoadFraction = 0.85;
		s.maxRatio = 1.4;
		l.add(s);

		s = we("craters", std());
		for (int i = 0; i < 24; i++) {
			double cx = 40 + (SynthTerrain.lattice(i, 5, 9) + 1) * 0.5 * 150, cz = -10 + (SynthTerrain.lattice(i, 6, 9) + 1) * 0.5 * 140;
			s.terrain.crater(cx, cz, 7, 4);
		}
		s.maxRatio = 1.4;
		l.add(s);

		s = we("crater_dynamic", std());
		s.edit(6.0, new Scenario.Edit() {
			public void apply(SynthTerrain t) {
				t.crater(100, 60, 8, 4);
				t.crater(118, 56, 8, 4);
				t.crater(100, 76, 7, 4);
				t.crater(100, 44, 7, 4);
			}
		});
		s.maxRatio = -1;
		s.expectReplan = true;
		l.add(s);

		s = we("maze", std());
		s.terrain.fill(60, -96, 61, 170, GroundCell.SOLID).fill(100, -40, 101, 224, GroundCell.SOLID).fill(140, -96, 141, 170, GroundCell.SOLID)
				.fill(180, -40, 181, 224, GroundCell.SOLID);
		s.timeLimit = 400;
		l.add(s);

		s = we("narrow_gate", std().fill(100, -96, 101, 60, GroundCell.SOLID).fill(100, 65, 101, 224, GroundCell.SOLID));
		l.add(s);

		s = we("gate_too_narrow", std().fill(100, -96, 101, 60, GroundCell.SOLID).fill(100, 64, 101, 200, GroundCell.SOLID));
		s.maxRatio = 1.3;
		l.add(s);

		s = we("dead_end", std().fill(80, 20, 160, 21, GroundCell.SOLID).fill(80, 100, 160, 101, GroundCell.SOLID).fill(160, 20, 161, 101, GroundCell.SOLID));
		l.add(s);

		s = we("unknown_block", std().unknownRect(80, 0, 130, 120));
		l.add(s);

		s = we("unknown_goal", std().loadedRect(-64, -96, 150, 224));
		s.expectStatus = GroundNavStatus.PARTIAL;
		s.maxRatio = -1;
		s.note = "final x >= 120";
		l.add(s);

		s = we("dynamic_wall", std().fill(-64, 56, 256, 64, GroundCell.ROAD));
		s.edit(8.0, new Scenario.Edit() {
			public void apply(SynthTerrain t) {
				t.fill(120, -96, 121, 200, GroundCell.SOLID);
			}
		});
		s.maxRatio = -1;
		s.expectReplan = true;
		l.add(s);

		s = we("player_crossing", std().fill(-64, 56, 256, 64, GroundCell.ROAD));
		s.mover(new Mover("player", 0.6, 1.5, 3.0, 80, 40, 80, 80));
		l.add(s);

		s = we("ship_crossing", std());
		s.mover(new Mover("ship", 10, 3.0, 0.0, 120, 0, 120, 160));
		s.maxRatio = 1.5;
		l.add(s);

		s = we("head_on", std().fill(-64, 54, 256, 66, GroundCell.ROAD));
		s.vehicle(230, 60, WEST, -30, 60);
		s.maxRatio = 1.4;
		l.add(s);

		s = we("crossing", std());
		s.vehicle(100, -60, NORTH, 100, 180);
		s.maxRatio = 1.4;
		l.add(s);

		s = new Scenario("bridge_meeting");
		s.terrain = std().water(90, -96, 110, 224, 3);
		s.terrain.setHeight(90, 56, 110, 62, 64).fill(90, 56, 110, 62, GroundCell.ROAD);
		for (int x = 90; x < 110; x++) for (int z = 56; z < 62; z++) s.terrain.depth[s.terrain.idx(x, z)] = 0;
		s.vehicle(-20, 59, EAST, 220, 59);
		s.vehicle(220, 59, WEST, -20, 59);
		s.maxRatio = 1.5;
		s.timeLimit = 300;
		l.add(s);

		s = new Scenario("platoon_open");
		s.terrain = new SynthTerrain(-128, -96, 384, 320, FORD);
		s.vehicle(-30, 60, EAST, 230, 60);
		s.vehicle(-45, 60, EAST, Double.NaN, Double.NaN);
		s.vehicle(-60, 60, EAST, Double.NaN, Double.NaN);
		s.vehicle(-75, 60, EAST, Double.NaN, Double.NaN);
		s.platoon = 3;
		s.maxFormationMedian = 4.0;
		s.maxRatio = -1;
		l.add(s);

		s = new Scenario("platoon_bridge");
		s.terrain = new SynthTerrain(-128, -96, 384, 320, FORD).water(90, -96, 110, 224, 3);
		s.terrain.setHeight(90, 56, 110, 64, 64).fill(90, 56, 110, 64, GroundCell.ROAD);
		for (int x = 90; x < 110; x++) for (int z = 56; z < 64; z++) s.terrain.depth[s.terrain.idx(x, z)] = 0;
		s.vehicle(-30, 60, EAST, 230, 60);
		s.vehicle(-45, 60, EAST, Double.NaN, Double.NaN);
		s.vehicle(-60, 60, EAST, Double.NaN, Double.NaN);
		s.vehicle(-75, 60, EAST, Double.NaN, Double.NaN);
		s.platoon = 3;
		s.respreadWithin = 40;
		s.maxRatio = -1;
		s.timeLimit = 300;
		l.add(s);

		s = new Scenario("platoon_forest_road");
		s.terrain = new SynthTerrain(-128, -96, 384, 320, FORD).forest(1.4, 4, -100, 40, -20, 80);
		s.terrain.fill(-128, 56, 256, 64, GroundCell.ROAD).disc(230, 60, 8, GroundCell.OPEN);
		s.vehicle(-30, 60, EAST, 230, 60);
		s.vehicle(-45, 60, EAST, Double.NaN, Double.NaN);
		s.vehicle(-60, 60, EAST, Double.NaN, Double.NaN);
		s.vehicle(-75, 60, EAST, Double.NaN, Double.NaN);
		s.platoon = 3;
		s.maxRatio = -1;
		s.timeLimit = 300;
		l.add(s);

		s = new Scenario("platoon_village");
		s.terrain = new SynthTerrain(-128, -96, 384, 320, FORD);
		houses(s.terrain, 40, -20, 180, 140, 10, 22);
		s.vehicle(-30, 60, EAST, 230, 60);
		s.vehicle(-45, 60, EAST, Double.NaN, Double.NaN);
		s.vehicle(-60, 60, EAST, Double.NaN, Double.NaN);
		s.platoon = 2;
		s.maxRatio = -1;
		s.timeLimit = 300;
		l.add(s);

		s = new Scenario("large_map");
		s.terrain = new SynthTerrain(-512, -512, 1024, 1024, FORD).hills(10, 90, 5).forest(0.25, 6, -500, -500, -460, -460);
		s.terrain.disc(480, 480, 10, GroundCell.OPEN);
		pad(s.terrain, -480, -480, 10);
		pad(s.terrain, 480, 480, 10);
		s.terrain.water(-100, -300, -40, 100, 3).water(150, 100, 300, 160, 3);
		s.vehicle(-480, -480, EAST, 480, 480);
		s.timeLimit = 420;
		s.maxPlanTicks = 200;
		s.maxRatio = 1.4;
		l.add(s);

		s = we("stuck_trap", std());
		for (int x = 100; x < 104; x++) for (int z = 40; z < 80; z++) s.terrain.trap[s.terrain.idx(x, z)] = true;
		s.expectStuckEvent = true;
		s.maxRatio = -1;
		l.add(s);

		s = we("stairs", std().raise(100, -96, 256, 224, 4));
		for (int i = 0; i < 4; i++) s.terrain.setHeight(96 + i, -96, 97 + i, 224, 64 + i + 1);
		s.terrain.setHeight(85, 140, 100, 160, 64);
		for (int i = 1; i <= 4; i++) s.terrain.setHeight(85 + i * 3, 140, 100, 160, 64 + i);
		l.add(s);

		s = new Scenario("goal_in_wall");
		s.terrain = std().fill(180, 50, 190, 70, GroundCell.SOLID);
		s.vehicle(-30, 60, EAST, 185, 60);
		s.expectStatus = GroundNavStatus.FOUND;
		s.maxRatio = -1;
		s.note = "arrive at the snapped goal";
		l.add(s);

		s = we("lava_pool", std().disc(100, 60, 25, GroundCell.LAVA));
		l.add(s);

		s = new Scenario("memory_cap");
		s.terrain = new SynthTerrain(-320, -320, 640, 640, FORD).hills(8, 60, 7);
		pad(s.terrain, -300, -300, 10);
		pad(s.terrain, 300, 300, 10);
		s.vehicle(-300, -300, EAST, 300, 300);
		s.maxChunks = 1000;
		s.timeLimit = 400;
		s.maxRatio = 1.4;
		s.note = "evictions > 0";
		l.add(s);

		s = new Scenario("eight_vehicles");
		s.terrain = std().hills(8, 60, 1);
		for (int i = 0; i < 8; i++) {
			pad(s.terrain, -30, -70 + i * 36, 8);
			pad(s.terrain, 230, -70 + i * 36, 8);
			s.vehicle(-30, -70 + i * 36, EAST, 230, -70 + i * 36);
		}
		s.maxRatio = 1.4;
		l.add(s);

		return l;
	}
}
