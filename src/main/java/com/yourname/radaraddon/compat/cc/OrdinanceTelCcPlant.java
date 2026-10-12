package com.yourname.radaraddon.compat.cc;

import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;

/**
 * 控制学 Cimulink：目标角 / 转速 / 限位 / 组装 / 开火。
 */
public final class OrdinanceTelCcPlant extends Plant {

	public OrdinanceTelCcPlant(OrdinanceTelBlockEntity tel) {
		super(new Plant.builder()
				.in("target", tel::plantTarget)
				.in("speed", tel::plantSpeed)
				.in("min", tel::plantMin)
				.in("max", tel::plantMax)
				.in("assemble", tel::plantAssemble)
				.in("fire", tel::plantFire)
				.out("angle", tel::plantOutAngle)
				.out("target", tel::plantOutTarget)
				.out("assembled", tel::plantOutAssembled));
	}
}
