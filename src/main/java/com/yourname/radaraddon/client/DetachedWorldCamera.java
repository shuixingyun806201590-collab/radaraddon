package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.perf.WorldRenderWindow;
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

    private static final StackWalker CALLER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

    // VS 2.3 calls the same lookup from preRender, the dispatcher and its camera wrapper.
    // Keep the compatibility walk only when the version-gated cull hook never ran.
    public static boolean mountedCameraLookup(net.minecraft.world.entity.Entity passenger,Float partialTicks) {
        if (com.yourname.radaraddon.client.director.DirectorClient.ownsCamera()) return true;
        if(!(passenger.getVehicle() instanceof com.yourname.radaraddon.bread.entity.Seat2Entity))return true;
        if(partialTicks==null || !WorldRenderWindow.mayPrepare())return false;
        if(WorldRenderWindow.verified()) return WorldRenderWindow.consumeCamera();
        return CALLER.walk(frames -> frames.limit(7).anyMatch(f ->
            f.getDeclaringClass() == net.minecraft.client.renderer.GameRenderer.class
                && f.getMethodName().contains("setupCameraWithMountedShip")));
    }

	public static boolean skipVsShipMountedCamera() {
		return CameraOwnership.detachedWorldCamera();
	}
}
