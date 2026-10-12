package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 雷达 / GPS 地图 GUI：开画前记下光影 FBO，画完写回去。
 * 点按钮只复位 blend/scissor，不 bind 主 RT、不抢光影程序。
 * 独立顶层 mixin，禁止内部类型。
 */
@Mixin(Screen.class)
public abstract class MixinScreenShaderGui {

	@Inject(method = {"mouseClicked", "m_6375_"}, at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$afterGuiClick(double mx, double my, int button, CallbackInfoReturnable<Boolean> cir) {
		if (!ours()) return;
		ShaderPipelineCompat.restoreWhileGuiOpen();
	}

	@Inject(method = {"render", "m_88315_"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$beforeGuiRender(GuiGraphics g, int mx, int my, float pt, CallbackInfo ci) {
		if (!ours()) return;
		ShaderPipelineCompat.pushPipeline();
	}

	@Inject(method = {"render", "m_88315_"}, at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$afterGuiRender(GuiGraphics g, int mx, int my, float pt, CallbackInfo ci) {
		if (!ours()) return;
		ShaderPipelineCompat.popPipeline();
		ShaderPipelineCompat.restoreWhileGuiOpen();
	}

	private boolean ours() {
		return ((Screen) (Object) this).getClass().getName().startsWith("com.yourname.radaraddon.");
	}
}
