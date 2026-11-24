package com.yourname.radaraddon.bread.hardkill;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BREAD-B2A acceptance 2 (offline): production BreadApsEligibility against the real tag JSON files.
 * --bread swaps in bread 2.7.0's rule ("a projectile not in no_effect_by_aps / bomb") as the regression check: the CBC
 * shell and the anti-air missile lines must then fail.
 */
public final class BreadApsEligibleTest {
	private static int pass, fail;

	private static Set<String> tag(Path root, String name) throws Exception {
		String s = Files.readString(root.resolve("src/main/resources/data/radaraddon/tags/entity_types/" + name + ".json"));
		Set<String> out = new HashSet<>();
		Matcher m = Pattern.compile("\"(?:id\"\\s*:\\s*\")?([a-z0-9_]+:[a-z0-9_/]+)\"").matcher(s);
		while (m.find()) out.add(m.group(1));
		return out;
	}

	public static void main(String[] args) throws Exception {
		boolean bread = args.length > 0 && args[0].equals("--bread");
		Path root = Path.of(System.getProperty("repo", "."));
		Map<String, Set<String>> tags = Map.of(BreadApsEligibility.TARGETS, tag(root, "aps_hardkill_targets"),
				BreadApsEligibility.NO_EFFECT, tag(root, "no_effect_by_aps"), BreadApsEligibility.BOMB, tag(root, "bomb"));
		BiPredicate<String, String> inTag = (t, id) -> tags.get(t).contains(id);
		// every id below is a Projectile in game (bread's rule needs that fact; the production rule does not use it)
		String[][] cases = {
				{"radaraddon:portableantitankrockettanshe", "yes"}, {"radaraddon:portableantitankrockettanshe_2", "yes"},
				{"radaraddon:antitankmissile_5tanshe", "yes"}, {"radaraddon:farrocketexplosiontanshe", "yes"},
				{"radaraddon:agm_1tanshe", "yes"}, {"radaraddon:vikhr_missile", "yes"},
				{"radaraddon:antiairmissiletanshe", "no"}, {"radaraddon:cruisemissiletanshe", "no"}, {"radaraddon:shrapnel", "no"},
				{"radaraddon:autocannontanshe", "no"}, {"createbigcannons:he_shell", "no"}, {"createbigcannons:ap_autocannon", "no"},
				{"minecraft:arrow", "no"}, {"minecraft:snowball", "no"}};
		for (String[] c : cases) {
			boolean got = bread ? !inTag.test(BreadApsEligibility.NO_EFFECT, c[0]) && !inTag.test(BreadApsEligibility.BOMB, c[0])
					: BreadApsEligibility.eligible(c[0], inTag);
			boolean want = c[1].equals("yes");
			if (got == want) { pass++; System.out.println("PASS " + c[0] + (want ? " may be shot" : " is left alone")); }
			else { fail++; System.out.println("FAIL " + c[0] + " want " + (want ? "shoot" : "leave") + " got " + (got ? "shoot" : "leave")); }
		}
		System.out.println("APS_ELIGIBLE" + (bread ? " (bread rule)" : "") + " done: " + pass + " pass, " + fail + " fail");
		if (fail > 0) System.exit(1);
	}
}
