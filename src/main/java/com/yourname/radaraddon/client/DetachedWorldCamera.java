package com.yourname.radaraddon.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 独立世界镜头（光电 / 潜望 / 弹头 / 武器站取景）生效时，VS 坐垫相机必须让路。
 * VS {@code setupCameraWithMountedShip} 会在 {@code Camera.setup} 之后
 * 把镜头钉回玩家座位，表现为「进了光电还在自己身上」。
 */
@OnlyIn(Dist.CLIENT)
public final class DetachedWorldCamera {

	private DetachedWorldCamera() {}

	public static boolean skipVsShipMountedCamera() {
		return CameraOwnership.detachedWorldCamera();
	}
}
