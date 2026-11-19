package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.network.CBCClientHandlers;
import rbasamoyai.createbigcannons.network.ClientboundPlayBlockHitEffectPacket;

/**
 * SFX-HIT-1 M8 (client): CBC's backup hit effects get no entity type, so the round's namespace is put in
 * HitSfxMuteContext for the duration of playBlockHitEffect (5.8.2 :179) and read by the two mute mixins.
 */
@Mixin(value = CBCClientHandlers.class, remap = false)
public abstract class MixinCbcHitEffectContext {
    @Unique private static Method radar$hsfxCtxEnter, radar$hsfxCtxExit;
    @Unique private static boolean radar$hsfxCtxLooked, radar$hsfxCtxWarned;

    @Inject(require = 0, method = "playBlockHitEffect", at = @At("HEAD"), remap = false)
    private static void radar$hsfxCtxEnter(ClientboundPlayBlockHitEffectPacket pkt, CallbackInfo ci) {
        if (!radar$hsfxCtxLook()) return;
        try {
            ResourceLocation id = pkt == null || pkt.entityType() == null ? null : BuiltInRegistries.ENTITY_TYPE.getKey(pkt.entityType());
            net.minecraft.world.level.block.state.BlockState bs = pkt == null ? null : pkt.blockState();
            boolean otherLiquid = bs != null && bs.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock
                    && !bs.getFluidState().is(net.minecraft.tags.FluidTags.WATER);
            radar$hsfxCtxEnter.invoke(null, id == null ? null : id.getNamespace(), !otherLiquid);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            radar$hsfxCtxWarn(ex);
        }
    }

    @Inject(require = 0, method = "playBlockHitEffect", at = @At("RETURN"), remap = false)
    private static void radar$hsfxCtxExit(ClientboundPlayBlockHitEffectPacket pkt, CallbackInfo ci) {
        if (!radar$hsfxCtxLook()) return;
        try {
            radar$hsfxCtxExit.invoke(null);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            radar$hsfxCtxWarn(ex);
        }
    }

    @Unique
    private static boolean radar$hsfxCtxLook() {
        if (!radar$hsfxCtxLooked) {
            radar$hsfxCtxLooked = true;
            org.slf4j.LoggerFactory.getLogger("radaraddon").info("[HITSFX] context inject CBCClientHandlers.playBlockHitEffect active (SFX-HIT-1; require = 0: absent line = not applied on this CBC)");
            try {
                Object mod = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon").orElseThrow().getMod();
                Class<?> c = Class.forName("com.yourname.radaraddon.sfx.hit.HitSfxMuteContext", true, mod.getClass().getClassLoader());
                radar$hsfxCtxEnter = c.getMethod("enter", String.class, boolean.class);
                radar$hsfxCtxExit = c.getMethod("exit");
            } catch (ReflectiveOperationException | RuntimeException ex) {
                radar$hsfxCtxWarn(ex);
            }
        }
        return radar$hsfxCtxEnter != null && !radar$hsfxCtxWarned;
    }

    @Unique
    private static void radar$hsfxCtxWarn(Exception ex) {
        if (!radar$hsfxCtxWarned) {
            radar$hsfxCtxWarned = true;
            org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[HITSFX] CBC hit-effect context unavailable; CBC hit sounds are not muted", ex);
        }
    }
}
