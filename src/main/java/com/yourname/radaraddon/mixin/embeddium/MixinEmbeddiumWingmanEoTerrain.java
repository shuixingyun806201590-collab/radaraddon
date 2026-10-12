package com.yourname.radaraddon.mixin.embeddium;

import com.yourname.radaraddon.client.WingmanEoChunkAnchor;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager;
import me.jellysquid.mods.sodium.client.render.viewport.Viewport;
import me.jellysquid.mods.sodium.client.render.viewport.ViewportProvider;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Embeddium {@code update} 会把 Camera 位置存成绘制原点。
 * 只换 Viewport（编译中心在玩家），镜头立刻设回吊舱，禁止跨过 {@code update} 身体钉相机。
 * sodium 类型只出现在本 mixin 文件里。
 */
@Mixin(value = RenderSectionManager.class, remap = false, priority = 800)
public abstract class MixinEmbeddiumWingmanEoTerrain {

	@ModifyVariable(method = "update", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0)
	private Viewport radaraddon$playerViewport(Viewport incoming) {
		if (!WingmanEoChunkAnchor.shouldPin()) return incoming;
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.gameRenderer == null) return incoming;
		Camera camera = mc.gameRenderer.getMainCamera();
		if (camera == null) return incoming;
		Vec3 origin = WingmanEoChunkAnchor.compileOrigin();
		if (origin == null) return incoming;
		Vec3 pod = camera.getPosition();
		WingmanEoChunkAnchor.setWorldPos(camera, origin.x, origin.y, origin.z);
		Viewport made = null;
		try {
			if (camera instanceof ViewportProvider provider) {
				made = provider.sodium$createViewport();
			}
		} catch (Throwable ignored) {
		}
		WingmanEoChunkAnchor.setWorldPos(camera, pod.x, pod.y, pod.z);
		return made != null ? made : incoming;
	}
}
