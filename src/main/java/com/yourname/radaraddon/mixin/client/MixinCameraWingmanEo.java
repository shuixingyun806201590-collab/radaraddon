package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.display.RcwsFeedCapture;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Camera.setup 会按 cameraEntity 把镜头放回玩家。光电 / 武器站取景必须在 setup 之后钉回枪口。
 * 顶层类，禁止做成内部类。
 * <p>
 * 优先级低于默认 1000：RETURN 注入后于坐垫/家具 mixin 执行，避免椅子把镜头再钉回头顶。
 */
@Mixin(value = Camera.class, priority = 50)
public abstract class MixinCameraWingmanEo {

	@Inject(
			method = {
					"setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V",
					"m_90575_(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V"
			},
			at = @At("RETURN"),
			remap = false,
			require = 0
	)
	private void radaraddon$forceEoTip(BlockGetter level, Entity entity, boolean detached,
			boolean reverse, float partialTick, CallbackInfo ci) {
		LaserPodClientController.forceCameraToPod((Camera) (Object) this);
		RcwsFeedCapture.pinAfterCameraSetup((Camera) (Object) this);
	}
}
