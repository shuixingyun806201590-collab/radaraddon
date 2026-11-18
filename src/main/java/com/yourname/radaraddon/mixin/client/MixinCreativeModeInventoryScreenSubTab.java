package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.ctab.CreativeSubTabState;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * CTAB-1: forwards to {@link CreativeSubTabState}; no logic here. Independent top-level mixin, no inner types.
 * SRG names checked with javap on 1.20.1 / Forge 47.2.0: selectTab m_98560_ (one RETURN),
 * refreshCurrentTabContents m_257687_, hasClickedOutside m_7467_.
 * require = 0 everywhere: a missing target only switches the feature off (card §3.8).
 */
@Mixin(CreativeModeInventoryScreen.class)
public abstract class MixinCreativeModeInventoryScreenSubTab {

	@Inject(method = {"selectTab", "m_98560_"}, at = @At("TAIL"), remap = false, require = 0)
	private void radaraddon$ctabSelectTab(CreativeModeTab tab, CallbackInfo ci) {
		CreativeSubTabState.onSelectTab((CreativeModeInventoryScreen) (Object) this, tab);
	}

	@Inject(method = {"refreshCurrentTabContents", "m_257687_"}, at = @At("TAIL"), remap = false, require = 0)
	private void radaraddon$ctabRefresh(java.util.Collection<?> items, CallbackInfo ci) {
		CreativeSubTabState.onRefreshContents((CreativeModeInventoryScreen) (Object) this);
	}

	@Inject(method = {"hasClickedOutside", "m_7467_"}, at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radaraddon$ctabOutside(double mx, double my, int left, int top, int button,
			CallbackInfoReturnable<Boolean> cir) {
		CreativeSubTabState.noteOutsideHook();
		if (cir.getReturnValueZ() && CreativeSubTabState.insideVisibleButton(mx, my)) {
			cir.setReturnValue(false);
		}
	}
}
