package com.yourname.radaraddon.client;

import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 旧尾烟渲染已删。飞行尾烟只走 {@code OrdinanceTrail} 客户端 addParticle。
 * 保留本类以免旧引用 CNF。
 */
@OnlyIn(Dist.CLIENT)
public final class OrdinanceExhaust {

	private OrdinanceExhaust() {}

	public static void onRender(OrdinanceMissileEntity missile) {
	}

	public static void tick(OrdinanceMissileEntity missile) {
	}
}
