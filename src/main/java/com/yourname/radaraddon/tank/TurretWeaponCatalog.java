package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.bread.block.BreadHmgGun;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.bread.cannon.FlameLauncherOps;
import com.yourname.radaraddon.bread.cannon.MountableAaLauncher;
import com.yourname.radaraddon.bread.cannon.MountedRackContraption;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.turret.RingMountedCannon;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonCartridgeItem;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.munitions.autocannon.ammo_container.AutocannonAmmoContainerItem;

/**
 * Classifies and groups all weapons mounted on the active turret into:
 * <ul>
 *   <li><b>Upper Slot (Primary / LMB)</b>: CBC &amp; CBCMS big cannons, missiles, Light Lance, &gt;30mm heavy autocannons, giant cannons.</li>
 *   <li><b>Lower Slot (Secondary / RMB)</b>: &le;30mm rotary/autocannons, machine guns (12.7mm HMG / RCWS), flamethrowers.</li>
 * </ul>
 * Identical weapon types on the same turret are grouped with a count (e.g. twin CBC cannons &rarr; {@code x2}).
 * Also provides read-only inspection of the currently loaded shell in the breech (no FCS ammo switching).
 */
public final class TurretWeaponCatalog {

	public static final int ICON_CBC = 0;
	public static final int ICON_LANCE = 1;
	public static final int ICON_HEAVY_AUTO = 2;
	public static final int ICON_MISSILE = 3;
	public static final int ICON_ROTARY_AUTO = 4;
	public static final int ICON_HMG = 5;
	public static final int ICON_FLAME = 6;

	private TurretWeaponCatalog() {}

	/** Classify a live {@link RingMountedCannon} into a weapon group key. */
	public static String classifyKey(RingMountedCannon mc) {
		if (mc == null) {
			return "cbc_cannon";
		}
		if (mc.isLance) {
			return "light_lance";
		}
		var ent = mc.entity();
		if (ent != null && ent.getContraption() != null) {
			boolean hasFlame = false;
			boolean hasMissile = false;
			boolean hasHeavyAuto = false;
			boolean hasRotary = false;
			for (StructureBlockInfo info : ent.getContraption().getBlocks().values()) {
				Block blk = info.state().getBlock();
				if(blk instanceof com.yourname.radaraddon.cannon.AircraftCannonBlock) return "heavy_auto";
                if (FlameLauncherOps.isLauncher(blk)) {
					hasFlame = true;
				} else if (blk instanceof MountableAaLauncher || FarRocketOps.canAssemble(info.state())
						|| MountedRackContraption.canAssemble(info.state())
						) {
					hasMissile = true;
				} else if (mc.isAutocannon) {
					ResourceLocation rl = ForgeRegistries.BLOCKS.getKey(blk);
					String path = rl == null ? "" : rl.getPath().toLowerCase(Locale.ROOT);
					if (path.contains("40mm") || path.contains("57mm") || path.contains("75mm")
							|| path.contains("heavy") || path.contains("flak")) {
						hasHeavyAuto = true;
					} else if (path.contains("rotary")
							|| path.contains("30mm") || path.contains("20mm") || path.contains("25mm")) {
						hasRotary = true;
					}
				}
			}
			if (hasFlame) return "flame";
			if (hasMissile) return "missile";
			if (hasHeavyAuto) return "heavy_auto";
			if (hasRotary) return "rotary_auto";
		}
		if (mc.isAutocannon) {
			return "cbc_auto";
		}
		return "cbc_cannon";
	}

	public static boolean isPrimaryKey(String key) {
		return !("rotary_auto".equals(key) || "hmg".equals(key) || "rcws".equals(key) || "flame".equals(key));
	}

	private static String labelFor(String key) {
		return switch (key) {
			case "light_lance" -> "LIGHT LANCE";
			case "cbc_auto" -> "AUTOCANNON";
			case "heavy_auto" -> "HEAVY AUTO";
			case "missile" -> "MISSILE";
			case "rotary_auto" -> "30MM AUTO";
			case "hmg" -> "12.7MM HMG";
			case "rcws" -> "RCWS MG";
			case "flame" -> "FLAMER";
			default -> "MAIN CANNON";
		};
	}

	private static int iconFor(String key) {
		return switch (key) {
			case "light_lance" -> ICON_LANCE;
			case "cbc_auto", "heavy_auto" -> ICON_HEAVY_AUTO;
			case "missile" -> ICON_MISSILE;
			case "rotary_auto" -> ICON_ROTARY_AUTO;
			case "hmg", "rcws" -> ICON_HMG;
			case "flame" -> ICON_FLAME;
			default -> ICON_CBC;
		};
	}

	private static void bump(Map<String, TankWeaponEntry> map, String key, String label, int icon) {
		TankWeaponEntry prev = map.get(key);
		if (prev == null) {
			map.put(key, new TankWeaponEntry(key, label, icon, 1));
		} else {
			map.put(key, new TankWeaponEntry(key, prev.label(), prev.icon(), prev.count() + 1));
		}
	}

	/** Scan all weapons belonging to the active turret (and hull fallback when no ring exists). */
	public static TankWeaponScan scan(ServerLevel level, TankTopology rig, boolean hasGun, boolean hasRing, int primaryIdx) {
		Map<String, TankWeaponEntry> prim = new LinkedHashMap<>();
		Map<String, TankWeaponEntry> sec = new LinkedHashMap<>();

		if(rig.standalone instanceof com.yourname.radaraddon.rcws.DualTurretEntity dual){
            if(!dual.quad())bump(prim,"dual","12.7MM",ICON_HMG);
            bump(dual.quad()?prim:sec,dual.quad()?"quad":"gl","40MM",ICON_HEAVY_AUTO);
            return new TankWeaponScan(List.copyOf(prim.values()),List.copyOf(sec.values()),dual.loadedLabel());
        }
        if(rig.standalone instanceof RcwsStationBlockEntity rc){
            bump(prim,"rcws","RCWS",ICON_HMG);
            return new TankWeaponScan(List.copyOf(prim.values()),List.of(),rc.gunAmmo()==0?"EMPTY":"READY");
        }
        if(rig.standalone!=null){
            bump(prim,"mount","CANNON",ICON_CBC);
            var load=com.yourname.radaraddon.firecontrol.MunitionProbe.probeMount(level,rig.standalone.getBlockPos());
            String shell=load==null?"":load.label();
            return new TankWeaponScan(List.copyOf(prim.values()),List.of(),shell==null?"":shell.substring(0,Math.min(shell.length(),32)));
        }
        if(hasRing)for(var group:rig.ring.groups()){
            bump(group.lower?sec:prim,"g/"+group.name,group.name,ICON_CBC);
        }
        if (hasGun && rig.gun != null && rig.ring.groupAt(rig.mount.getBlockPos())==null) {
			int cal = rig.gun.caliber();
			String k = "main_gun_" + cal;
			String lbl = cal > 0 ? (cal + "MM CANNON") : "MAIN CANNON";
			bump(prim, k, lbl, ICON_CBC);
		}
		if (hasRing && rig.ring != null) {
			for (RingMountedCannon mc : rig.ring.mountedCannonsView()) {
				if (mc.entity() == null) {
					continue;
				}
				if(group(rig.ring,mc)!=null)continue;
            String key = classifyKey(mc);
				if (isPrimaryKey(key)) {
					bump(prim, key, labelFor(key), iconFor(key));
				} else {
					bump(sec, key, labelFor(key), iconFor(key));
				}
			}
		}
		for (BlockEntity be : rig.secondaries) {
			if (!rig.valid(be) || !hasRing || rig.ring.groupAt(be.getBlockPos())!=null) {
				continue;
			}
			// Match the same ring filter as the secondary trigger.
			if (hasRing && rig.ring != null && TurretFrames.ringAt(level, be.getBlockPos()) != rig.ring) {
				continue;
			}
			if (be instanceof BreadHmgGun) {
				bump(sec, "hmg", "12.7MM HMG", ICON_HMG);
			} else if (be instanceof RcwsStationBlockEntity) {
				bump(sec, "rcws", "RCWS MG", ICON_HMG);
			}
		}
		var choices = new ArrayList<>(prim.values());
		var selected = primaryIdx<0 || primaryIdx>=choices.size()?null:choices.get(primaryIdx);
		String loadedShell = selected == null ? "" : readLoadedShell(rig, selected.key(), hasRing);
		return new TankWeaponScan(choices, new ArrayList<>(sec.values()), loadedShell);
	}

	/** Read-only inspection of the shell currently loaded in the breech (no ammo switching). */
	static com.yourname.radaraddon.turret.PitchGroup group(com.yourname.radaraddon.turret.TurretRingBlockEntity ring,RingMountedCannon rc){
        for(var g:ring.groups())if(ring.inGroup(rc,g))return g;
        return null;
    }
    static String key(com.yourname.radaraddon.turret.TurretRingBlockEntity ring,RingMountedCannon rc){
        var g=group(ring,rc);
        return g==null?classifyKey(rc):"g/"+g.name;
    }
    private static String readLoadedShell(TankTopology rig, String key, boolean hasRing) {
		if (rig.gun != null && (key.startsWith("main_gun_") || rig.ring.groupAt(rig.mount.getBlockPos())!=null && key.equals("g/"+rig.ring.groupAt(rig.mount.getBlockPos()).name))) {
			var snap = rig.gun.getReloadSnapshot();
			if (snap != null && snap.chambered() != null) {
				return snap.chambered().name();
			}
			return "EMPTY";
		}
		if (hasRing && rig.ring != null) {
			boolean anyBig = false;
			boolean anyLance = false;
			for (RingMountedCannon mc : rig.ring.mountedCannonsView()) {
				if (!key.equals(key(rig.ring,mc))) continue;
				if (mc.isLance) {
					anyLance = true;
					continue;
				}
				var ent = mc.entity();
				if (ent == null || ent.getContraption() == null) continue;
				if (!mc.isAutocannon) anyBig = true;
				for (var be : ent.getContraption().presentBlockEntities.values()) {
					if (be instanceof rbasamoyai.createbigcannons.cannons.autocannon.breech.AbstractAutocannonBreechBlockEntity breech) {
						for (var round : breech.getInputBuffer()) {
							if (round.isEmpty()) continue;
							return roundLabel(round);
						}
						var magazine = breech.getMagazine();
						if (!(magazine.getItem() instanceof AutocannonAmmoContainerItem)) return "EMPTY";
						var main = AutocannonAmmoContainerItem.getMainAmmoStack(magazine);
						var tracer = AutocannonAmmoContainerItem.getTracerAmmoStack(magazine);
						if (!tracer.isEmpty() && (main.isEmpty() || AutocannonAmmoContainerItem.shouldPullTracer(magazine)))
							return roundLabel(tracer);
						return roundLabel(main);
					}
					if (!(be instanceof rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity bore)) continue;
					Object raw = bore.cannonBehavior();
					if (!(raw instanceof rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior tube)) continue;
					StructureBlockInfo info = tube.block();
					if (info == null || info.state().isAir()) continue;
					Block blk = info.state().getBlock();
					ResourceLocation rl = ForgeRegistries.BLOCKS.getKey(blk);
					if (rl == null) continue;
					String path = rl.getPath().toLowerCase(Locale.ROOT);
					if (path.contains("shell") || path.contains("shot") || path.contains("apfsds")
							|| path.contains("heat") || path.contains("sabot") || path.contains("shrapnel")
							|| path.contains("grapeshot") || path.contains("smoke_shell") || path.contains("fluid_shell")
							|| path.contains("mortar_stone")) {
						return formatShellName(path);
					}
				}
			}
			if (anyBig) return "EMPTY";
			if (anyLance) return "BEAM CAP";
		}
		return "";
	}

	private static String roundLabel(ItemStack round) {
		if (round.getItem() instanceof AutocannonCartridgeItem) round = AutocannonCartridgeItem.getProjectileStack(round);
		if (round.isEmpty()) return "EMPTY";
		ResourceLocation id = ForgeRegistries.ITEMS.getKey(round.getItem());
		return id == null ? "" : formatShellName(id.getPath().replace("_autocannon_round", ""));
	}

	private static String formatShellName(String path) {
		if (path.contains("apfsds") || path.contains("sabot")) return "APFSDS";
		if (path.contains("heat")) return "HEAT";
		if (path.contains("ap_shell") || path.contains("ap_shot")) return "AP";
		if (path.contains("he_shell") || path.contains("he_shot")) return "HE";
		if (path.contains("shrapnel")) return "SHRAPNEL";
		if (path.contains("fluid")) return "FLUID";
		if (path.contains("smoke")) return "SMOKE";
		if (path.contains("solid_shot")) return "SOLID";
		if (path.contains("mortar")) return "MORTAR";
		String clean = path.replace("_", " ").toUpperCase(Locale.ROOT);
		return clean.length() > 12 ? clean.substring(0, 12) : clean;
	}

	@Nullable
	public static TankWeaponEntry pick(List<TankWeaponEntry> list, int idx) {
		if (list == null || list.isEmpty()) return null;
		int clamped = ((idx % list.size()) + list.size()) % list.size();
		return list.get(clamped);
	}
}
