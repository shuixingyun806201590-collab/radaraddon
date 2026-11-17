package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rbasamoyai.createbigcannons.block_hit_effects.BlockHitEffect;
import rbasamoyai.createbigcannons.block_hit_effects.ProjectileHitEffect;

/** SFX-HIT-1 card 3.2-10 (client): CBC's data-driven hit sound (BlockHitEffect.playEffect :95) is skipped when ours replace it. */
@Mixin(value = BlockHitEffect.class, remap = false)
public abstract class MixinBlockHitEffectSfxMute {
    @Unique private static Method radar$hsfxMuteMute;
    @Unique private static boolean radar$hsfxMuteLooked, radar$hsfxMuteWarned;

    @Redirect(require = 0, method = "playEffect", remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lrbasamoyai/createbigcannons/block_hit_effects/BlockHitEffect$HitSound;playSound(Lnet/minecraft/world/level/Level;DDDDDDLrbasamoyai/createbigcannons/block_hit_effects/ProjectileHitEffect;)V"))
    private void radar$hsfxMuteMaybePlay(BlockHitEffect.HitSound sound, Level level, double x, double y, double z, double dx, double dy, double dz,
                                 ProjectileHitEffect effect) {
        if (!radar$hsfxMuteMuted()) sound.playSound(level, x, y, z, dx, dy, dz, effect);
    }

    @Unique
    private static boolean radar$hsfxMuteMuted() {
        try {
            if (!radar$hsfxMuteLooked) {
                radar$hsfxMuteLooked = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").info("[HITSFX] mute redirect BlockHitEffect.playEffect active (SFX-HIT-1; require = 0: absent line = not applied on this CBC)");
                Object mod = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon").orElseThrow().getMod();
                radar$hsfxMuteMute = Class.forName("com.yourname.radaraddon.client.HitSfxClient", true, mod.getClass().getClassLoader())
                        .getMethod("muteCbcHitSoundInContext");
            }
            return radar$hsfxMuteMute != null && Boolean.TRUE.equals(radar$hsfxMuteMute.invoke(null));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            if (!radar$hsfxMuteWarned) {
                radar$hsfxMuteWarned = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[HITSFX] mute bridge unavailable; CBC hit sounds play", ex);
            }
            return false;
        }
    }
}
