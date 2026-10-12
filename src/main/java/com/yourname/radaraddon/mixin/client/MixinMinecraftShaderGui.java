package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 关掉本模组 GUI 时把 Oculus/BSL 主 RT / GL 状态钉回去，避免退出雷达后黑屏。
 * 独立顶层 mixin，禁止内部类型。
 */
@Mixin(Minecraft.class)
public abstract class MixinMinecraftShaderGui {

	@Inject(method = {"setScreen", "m_91152_"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$restoreShaderGui(Screen next, CallbackInfo ci) {
		Minecraft mc = (Minecraft) (Object) this;
		Screen old = mc.screen;
		if (old == null || old == next) return;
		if (!ours(old)) return;
		ShaderPipelineCompat.restoreAfterGui();
	}

	private static boolean ours(Screen screen) {
		String n = screen.getClass().getName();
		return n.startsWith("com.yourname.radaraddon.");
	}
}
