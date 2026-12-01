package com.yourname.radaraddon.bread.entity;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * BREAD-HMG-2 card 4, offline 1-2: {@code java HmgBulletOffline <java src root>}. The rules are checked through the compiled
 * {@link BreadHmgBulletRules}; the names, the fire procedure and the old class through the source text under the given root.
 */
public final class HmgBulletOffline {
	private static int fails;

	public static void main(String[] args) throws Exception {
		Path src = Path.of(args[0]);
		rules();
		sources(src);
		if (fails != 0) {
			System.err.println("FAIL " + fails);
			System.exit(1);
		}
		System.out.println("ok");
	}

	private static void rules() {
		is("chips(-1)", !BreadHmgBulletRules.chips(-1.0F));
		is("chips(0)", BreadHmgBulletRules.chips(0.0F));
		is("chips(2.0)", BreadHmgBulletRules.chips(2.0F));
		is("chips(2.01)", !BreadHmgBulletRules.chips(2.01F));
		is("passesOwnHull(0,0)", !BreadHmgBulletRules.passesOwnHull(0L, 0L));
		is("passesOwnHull(7,7)", BreadHmgBulletRules.passesOwnHull(7L, 7L));
		is("passesOwnHull(7,8)", !BreadHmgBulletRules.passesOwnHull(7L, 8L));
		is("expired(150)", !BreadHmgBulletRules.expired(150));
		is("expired(151)", BreadHmgBulletRules.expired(151));
		is("muzzleGuarded(1,1)", BreadHmgBulletRules.muzzleGuarded(1, 1.0));
		is("muzzleGuarded(3,1)", !BreadHmgBulletRules.muzzleGuarded(3, 1.0));
		is("muzzleGuarded(1,25)", !BreadHmgBulletRules.muzzleGuarded(1, 25.0));
	}

	private static void sources(Path src) throws Exception {
		Path pkg = src.resolve("com/yourname/radaraddon/bread");
		is("class name not munition", !BreadHmgBulletRules.namedLikeMunition("breadhmgbulletentity"));
		is("bread_hmg_bullet not munition", !BreadHmgBulletRules.namedLikeMunition("bread_hmg_bullet"));
		is("gun_turrettanshe is munition (old name did hit)", BreadHmgBulletRules.namedLikeMunition("gun_turrettanshe"));
		String entities = read(pkg.resolve("init/MianbaosModernwarfareModEntities.java"));
		Matcher m = Pattern.compile("register\\(\"([^\"]+)\",\\s*EntityType\\.Builder\\.<[\\w.]*BreadHmgBulletEntity>").matcher(entities);
		boolean found = m.find();
		is("BreadHmgBulletEntity registered", found);
		if (found) {
			is("registry name " + m.group(1) + " is bread_hmg_bullet", "bread_hmg_bullet".equals(m.group(1)));
			is("registry name " + m.group(1) + " not munition", !BreadHmgBulletRules.namedLikeMunition(m.group(1).toLowerCase()));
		}
		is("gun_turrettanshe no longer registered", !entities.contains("\"gun_turrettanshe\""));
		String fire = read(pkg.resolve("block/BreadHmgFire.java"));
		is("no ParticleTypes.POOF in BreadHmgFire", !fire.contains("ParticleTypes.POOF"));
		is("no ParticleTypes.FLAME in BreadHmgFire", !fire.contains("ParticleTypes.FLAME"));
		// user 11-23 option B: the gun fires CBC autocannon rounds; BreadHmgBulletEntity stays registered for old saves only
		is("BreadHmgFire fires through BreadHmgCbcRound", fire.contains("BreadHmgCbcRound.fire(") && !fire.contains("new BreadHmgBulletEntity("));
		String cbc = read(pkg.resolve("block/BreadHmgCbcRound.java"));
		is("CBC round refused when the own hull is in the line", cbc.contains("hullInLine(level, ownShip, ship, from, u)) return Result.BLOCKED"));
		is("CBC round: tracer on, host ship stamped", cbc.contains("setTracer(true)") && cbc.contains("NBT_HOST_SHIP"));
		is("BreadHmgFire spends belt ammunition only after FIRED", fire.indexOf("if (shot != BreadHmgCbcRound.Result.FIRED) {") >= 0
				&& fire.indexOf("if (shot != BreadHmgCbcRound.Result.FIRED) {") < fire.indexOf("gun.setBelt(gun.belt() - 1)"));
		try (Stream<Path> all = Files.walk(src)) {
			long old = all.filter(p -> p.getFileName().toString().startsWith("GunTurrettanshe")).count();
			is("no GunTurrettanshe class left", old == 0);
		}
		try (Stream<Path> all = Files.walk(src)) {
			long refs = all.filter(p -> p.toString().endsWith(".java")).filter(p -> read(p).contains("GunTurrettanshe")).count();
			is("no GunTurrettanshe reference left", refs == 0);
		}
		String map = read(pkg.resolve("MianbaoMissingMappings.java"));
		is("old name mapped", map.contains("\"gun_turrettanshe\"") && map.contains("\"bread_hmg_bullet\"")
				&& map.contains("getMappings(ForgeRegistries.Keys.ENTITY_TYPES, RadarAddonMod.MOD_ID)"));
	}

	private static String read(Path p) {
		try {
			return Files.readString(p, StandardCharsets.UTF_8);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private static void is(String what, boolean ok) {
		if (!ok) {
			fails++;
			System.err.println("FAIL " + what);
		}
	}
}
