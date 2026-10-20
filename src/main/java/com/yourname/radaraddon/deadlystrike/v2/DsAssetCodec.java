package com.yourname.radaraddon.deadlystrike.v2;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Canonical text. Key order does not change the hash. Arbitration order does. */
public final class DsAssetCodec {
	private DsAssetCodec() {
	}

	public static String encode(DsAiAsset asset) {
		StringBuilder sb = new StringBuilder();
		sb.append("schema=").append(asset.schema).append('\n');
		sb.append("id=").append(asset.ref.assetId).append('\n');
		sb.append("rev=").append(asset.ref.revision).append('\n');
		sb.append("name=").append(esc(asset.displayName)).append('\n');
		sb.append("kind=").append(asset.kind).append('\n');
		sb.append("hull=").append(asset.hullHash).append('\n');
		sb.append("airframe=").append(asset.brain.airframe.kind).append('\n');
		sb.append("speed=").append(asset.brain.airframe.maxSpeedMps).append('\n');
		sb.append("pitch=").append(asset.brain.airframe.maxPitchDeg).append('\n');
		sb.append("controller=").append(asset.brain.airframe.controllerId).append('\n');
		sb.append("main=").append(asset.brain.mainInstanceId).append('\n');
		List<DsModuleInstance> instances = new ArrayList<>(asset.brain.instances);
		instances.sort(Comparator.comparing(i -> i.instanceId));
		for (DsModuleInstance i : instances) {
			sb.append("mod=").append(i.instanceId).append('|').append(i.moduleId).append('@').append(i.moduleRevision)
					.append('|').append(i.enabled ? 1 : 0).append('|').append(i.role).append('|').append(i.priority)
					.append('|').append(i.blockedReason).append('\n');
			if (i.weapon != null) {
				sb.append("wep=").append(i.instanceId).append('|').append(esc(i.weapon.weaponGroup)).append('|')
						.append(esc(i.weapon.providerId)).append('|').append(esc(i.weapon.source)).append('\n');
			}
			List<String> keys = new ArrayList<>(i.params.keySet());
			keys.sort(Comparator.naturalOrder());
			for (String key : keys) {
				sb.append("par=").append(i.instanceId).append('|').append(esc(key)).append('|')
						.append(esc(i.params.get(key))).append('\n');
			}
		}
		for (DsAssetRef dep : asset.dependencies) {
			sb.append("dep=").append(dep.assetId).append('@').append(dep.revision).append('\n');
		}
		sb.append("order=");
		for (int n = 0; n < asset.brain.arbitrationOrder.size(); n++) {
			if (n > 0) {
				sb.append(',');
			}
			sb.append(asset.brain.arbitrationOrder.get(n));
		}
		sb.append('\n');
		return sb.toString();
	}

	public static String hash(String canonical) {
		try {
			byte[] dig = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
			StringBuilder sb = new StringBuilder();
			for (byte b : dig) {
				sb.append(String.format("%02x", b));
			}
			return sb.toString();
		} catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	public static String hashBrain(DsBrainSpec spec) {
		DsAiAsset temp = new DsAiAsset(DsAiAsset.SCHEMA, new DsAssetRef("hash", 1), "", spec, List.of(), "");
		return hash(encode(temp));
	}

	public static DsAiAsset decode(String text) {
        if (text == null || text.length() > 262144) return null;
        try { return decodeChecked(text); }
        catch (IllegalArgumentException | IndexOutOfBoundsException ex) { return null; }
    }

    private static DsAiAsset decodeChecked(String text) {
		if (text == null || text.isBlank()) {
			return null;
		}
		int schema = 0;
		String id = "";
		int rev = 0;
		String name = "";
		String packageKind = "PLAN";
		String hull = "";
		DsAirframeKind kind = null;
		double speed = 0;
		double pitch = 0;
		String controller = "";
		String main = "";
		List<DsModuleInstance> instances = new ArrayList<>();
		List<String> order = new ArrayList<>();
		Map<String, DsWeaponBinding> weapons = new LinkedHashMap<>();
		Map<String, Map<String, String>> params = new LinkedHashMap<>();
		List<DsAssetRef> deps = new ArrayList<>();
		for (String line : text.split("\n", -1)) {
			int eq = line.indexOf('=');
			if (eq < 1) {
				continue;
			}
			String key = line.substring(0, eq);
			String val = line.substring(eq + 1);
			switch (key) {
				case "schema" -> schema = Integer.parseInt(val);
				case "id" -> id = val;
				case "rev" -> rev = Integer.parseInt(val);
				case "name" -> name = unesc(val);
				case "kind" -> packageKind = val;
				case "hull" -> hull = val;
				case "airframe" -> kind = DsAirframeKind.parse(val);
				case "speed" -> speed = Double.parseDouble(val);
				case "pitch" -> pitch = Double.parseDouble(val);
				case "controller" -> controller = val;
				case "main" -> main = val;
				case "mod" -> instances.add(parseMod(val));
				case "wep" -> {
					String[] p = val.split("\\|", -1);
					if (p.length >= 4) {
						weapons.put(p[0], new DsWeaponBinding(unesc(p[1]), unesc(p[2]), unesc(p[3])));
					}
				}
				case "par" -> {
					String[] p = val.split("\\|", 3);
					if (p.length == 3) {
						params.computeIfAbsent(p[0], ignored -> new LinkedHashMap<>()).put(unesc(p[1]), unesc(p[2]));
					}
				}
				case "dep" -> {
					int at = val.lastIndexOf('@');
					if (at > 0) {
						deps.add(new DsAssetRef(val.substring(0, at), Integer.parseInt(val.substring(at + 1))));
					}
				}
				case "order" -> {
					if (!val.isBlank()) {
						for (String part : val.split(",")) {
							order.add(part);
						}
					}
				}
				default -> {
					return null;
				}
			}
		}
		if (schema != DsAiAsset.SCHEMA || kind == null || id.isBlank() || rev < 1) {
			return null;
		}
		List<DsModuleInstance> bound = new ArrayList<>();
		for (DsModuleInstance i : instances) {
			bound.add(new DsModuleInstance(i.instanceId, i.moduleId, i.moduleRevision, i.enabled, i.role,
					weapons.get(i.instanceId), i.priority, params.getOrDefault(i.instanceId, Map.of()), i.blockedReason));
		}
		DsBrainSpec brain = new DsBrainSpec(new DsAirframeProfile(kind, speed, pitch, controller), main, bound, order);
		return new DsAiAsset(schema, new DsAssetRef(id, rev), name, brain, deps, text, packageKind, hull);
	}

	private static DsModuleInstance parseMod(String val) {
		String[] p = val.split("\\|", -1);
		return new DsModuleInstance(p[0], p[1].substring(0, p[1].indexOf('@')),
				Integer.parseInt(p[1].substring(p[1].indexOf('@') + 1)), "1".equals(p[2]), p[3], null,
				Integer.parseInt(p[4]), java.util.Map.of(), p.length > 5 ? p[5] : "");
	}

	private static String esc(String s) {
		return s.replace("\\", "\\\\").replace("\n", "\\n");
	}

	private static String unesc(String s) {
		return s.replace("\\n", "\n").replace("\\\\", "\\");
	}
}
