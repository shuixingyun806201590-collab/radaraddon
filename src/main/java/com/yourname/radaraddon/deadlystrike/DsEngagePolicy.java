package com.yourname.radaraddon.deadlystrike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

/**
 * 玩家/GUI 可写的 AI 交战策略。难度 1–5，细项也可单独改。
 */
public final class DsEngagePolicy {

	public int difficulty = 2;
	public int lockTicks = 40;
	public int cooldownTicks = 40;
	public int salvo = 1;
	public double minRange = 80.0;
	public double maxRange = 1600.0;
	public boolean allowRack = true;
	public boolean allowOrdinance = true;
	public boolean allowAam = true;
	public boolean allowSam = true;
	public boolean allowAgm = true;
	public boolean noseOn = true;

	public static DsEngagePolicy fromDifficulty(int difficulty) {
		DsEngagePolicy p = new DsEngagePolicy();
		p.difficulty = Mth.clamp(difficulty, 1, 5);
		switch (p.difficulty) {
			case 1 -> {
				p.lockTicks = 80;
				p.cooldownTicks = 80;
				p.salvo = 1;
				p.maxRange = 700.0;
			}
			case 3 -> {
				p.lockTicks = 20;
				p.cooldownTicks = 20;
				p.salvo = 2;
				p.maxRange = 2400.0;
			}
			case 4 -> {
				p.lockTicks = 10;
				p.cooldownTicks = 12;
				p.salvo = 3;
				p.maxRange = 4000.0;
			}
			case 5 -> {
				p.lockTicks = 4;
				p.cooldownTicks = 8;
				p.salvo = 4;
				p.maxRange = 8000.0;
			}
			default -> {
				p.lockTicks = 40;
				p.cooldownTicks = 40;
				p.salvo = 1;
				p.maxRange = 1600.0;
			}
		}
		return p;
	}

	public CompoundTag save() {
		CompoundTag n = new CompoundTag();
		n.putInt("diff", difficulty);
		n.putInt("lock", lockTicks);
		n.putInt("cd", cooldownTicks);
		n.putInt("salvo", salvo);
		n.putDouble("min", minRange);
		n.putDouble("max", maxRange);
		n.putBoolean("rack", allowRack);
		n.putBoolean("ord", allowOrdinance);
		n.putBoolean("aam", allowAam);
		n.putBoolean("sam", allowSam);
		n.putBoolean("agm", allowAgm);
		n.putBoolean("nose", noseOn);
		return n;
	}

	public static DsEngagePolicy load(CompoundTag n) {
		DsEngagePolicy p = fromDifficulty(n != null ? n.getInt("diff") : 2);
		if (n == null) {
			return p;
		}
		if (n.contains("lock")) p.lockTicks = Math.max(1, n.getInt("lock"));
		if (n.contains("cd")) p.cooldownTicks = Math.max(1, n.getInt("cd"));
		if (n.contains("salvo")) p.salvo = Mth.clamp(n.getInt("salvo"), 1, 8);
		if (n.contains("min")) p.minRange = n.getDouble("min");
		if (n.contains("max")) p.maxRange = n.getDouble("max");
		if (n.contains("rack")) p.allowRack = n.getBoolean("rack");
		if (n.contains("ord")) p.allowOrdinance = n.getBoolean("ord");
		if (n.contains("aam")) p.allowAam = n.getBoolean("aam");
		if (n.contains("sam")) p.allowSam = n.getBoolean("sam");
		if (n.contains("agm")) p.allowAgm = n.getBoolean("agm");
		if (n.contains("nose")) p.noseOn = n.getBoolean("nose");
		return p;
	}

	public boolean allows(DsWeaponSlot slot) {
		if (slot == null) {
			return false;
		}
		if (slot.channel == DsWeaponChannel.RACK && !allowRack) {
			return false;
		}
		if (slot.channel == DsWeaponChannel.ORDINANCE && !allowOrdinance) {
			return false;
		}
		if (slot.airToAir() && !allowAam) {
			return false;
		}
		if (slot.samLike() && !allowSam) {
			return false;
		}
		if (slot.channel == DsWeaponChannel.ORDINANCE && !allowAgm && !allowSam) {
			return false;
		}
		if (slot.channel == DsWeaponChannel.RACK && !slot.airToAir() && !slot.samLike() && !allowAgm) {
			return false;
		}
		return slot.loaded;
	}

	public float[] toTune() {
		float[] t = new float[12];
		t[0] = difficulty;
		t[1] = lockTicks;
		t[2] = cooldownTicks;
		t[3] = salvo;
		t[4] = (float) minRange;
		t[5] = (float) maxRange;
		t[6] = allowRack ? 1.0f : 0.0f;
		t[7] = allowOrdinance ? 1.0f : 0.0f;
		t[8] = allowAam ? 1.0f : 0.0f;
		t[9] = allowSam ? 1.0f : 0.0f;
		t[10] = allowAgm ? 1.0f : 0.0f;
		t[11] = noseOn ? 1.0f : 0.0f;
		return t;
	}

	public static DsEngagePolicy fromTune(float[] t) {
		DsEngagePolicy p = fromDifficulty(2);
		if (t == null || t.length < 6) {
			return p;
		}
		p.difficulty = Mth.clamp(Math.round(t[0]), 1, 5);
		p.lockTicks = Mth.clamp(Math.round(t[1]), 1, 200);
		p.cooldownTicks = Mth.clamp(Math.round(t[2]), 1, 200);
		p.salvo = Mth.clamp(Math.round(t[3]), 1, 8);
		p.minRange = t[4];
		p.maxRange = t[5];
		if (!Double.isFinite(p.minRange)) {
			p.minRange = 80.0;
		}
		if (!Double.isFinite(p.maxRange)) {
			p.maxRange = 1600.0;
		}
		p.minRange = Mth.clamp(p.minRange, 0.0, 8000.0);
		p.maxRange = Mth.clamp(p.maxRange, p.minRange, 16000.0);
		if (t.length > 6) {
			p.allowRack = t[6] >= 0.5f;
		}
		if (t.length > 7) {
			p.allowOrdinance = t[7] >= 0.5f;
		}
		if (t.length > 8) {
			p.allowAam = t[8] >= 0.5f;
		}
		if (t.length > 9) {
			p.allowSam = t[9] >= 0.5f;
		}
		if (t.length > 10) {
			p.allowAgm = t[10] >= 0.5f;
		}
		if (t.length > 11) {
			p.noseOn = t[11] >= 0.5f;
		}
		return p;
	}

	public static DsEngagePolicy fromProgram(DsGraphProgram program, DsEngagePolicy fallback) {
		if (program == null) {
			return fallback == null ? fromDifficulty(2) : fallback;
		}
		for (DsGraphNode node : program.copyNodes()) {
			if (node != null && node.kind == DsNodeKind.CFG_POLICY) {
				node.ensureTune();
				return fromTune(node.tune);
			}
		}
		return fallback == null ? fromDifficulty(2) : fallback;
	}
}
