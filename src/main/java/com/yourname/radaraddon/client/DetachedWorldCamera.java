package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.display.DesignatorFeedCapture;
import com.yourname.radaraddon.client.display.FcrBarrelFeedCapture;
import com.yourname.radaraddon.client.display.MissileChaseFeedCapture;
import com.yourname.radaraddon.client.display.PeriscopeFeedCapture;
import com.yourname.radaraddon.client.display.RcwsFeedCapture;
import com.yourname.radaraddon.client.display.WingmanEoFeedCapture;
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
		if (com.yourname.radaraddon.client.observer.ObserverController.active()) return true;
		if (LaserPodClientController.isActive()) return true;
		if (MissileChaseCamController.isActive()) return true;
		if (PeriscopeClientController.isActive && !PeriscopeClientController.isExiting()) return true;
		if (RcwsFeedCapture.isCapturing()) return true;
		if (DesignatorFeedCapture.isCapturing()) return true;
		if (FcrBarrelFeedCapture.isCapturing()) return true;
		if (WingmanEoFeedCapture.isCapturing()) return true;
		if (PeriscopeFeedCapture.isCapturing()) return true;
		return MissileChaseFeedCapture.isCapturing();
	}
}
