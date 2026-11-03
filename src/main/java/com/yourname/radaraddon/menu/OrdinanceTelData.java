package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.ContainerData;

/**
 * 转台 GUI 同步。必须顶层类，禁止挂到 Menu 上的匿名 ContainerData。
 */
public final class OrdinanceTelData implements ContainerData {

	public static final int COUNT = 9;
	public static final int CURRENT = 0;
	public static final int TARGET = 1;
	public static final int SLEW = 2;
	public static final int MIN = 3;
	public static final int MAX = 4;
	public static final int ASSEMBLED = 5;
	public static final int YAW_AXIS = 6;
	/** KD-1: 1 while a shaft drives this turret (then the GUI shows the shaft speed instead of a target / speed). */
	public static final int KINETIC = 7;
	/** KD-1: shaft speed, RPM x 10 (signed). */
	public static final int RPM = 8;

	private final OrdinanceTelBlockEntity tel;

	public OrdinanceTelData(OrdinanceTelBlockEntity tel) {
		this.tel = tel;
	}

	@Override
	public int get(int index) {
		if (tel == null) {
			return 0;
		}
		return switch (index) {
			case CURRENT -> enc(tel.currentAngle());
			case TARGET -> enc(tel.targetAngle());
			case SLEW -> Math.round(tel.slewDegPerSec() * 10.0F);
			case MIN -> enc(tel.minAngle());
			case MAX -> enc(tel.maxAngle());
			case ASSEMBLED -> tel.taov$isAssembled() ? 1 : 0;
			case YAW_AXIS -> tel.yawAxis() ? 1 : 0;
			case KINETIC -> tel.kineticDrive() ? 1 : 0;
			case RPM -> Math.round(tel.shaftRpm() * 10.0F);
			default -> 0;
		};
	}

	@Override
	public void set(int index, int value) {
	}

	@Override
	public int getCount() {
		return COUNT;
	}

	public static int enc(float deg) {
		return Math.round(Mth.clamp(deg, -180.0F, 180.0F) * 10.0F);
	}

	public static float dec(int raw) {
		return raw / 10.0F;
	}
}
