package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rbasamoyai.createbigcannons.block_hit_effects.BackupBlockHitEffects;

/** SFX-HIT-1 card 3.2-10 / M8 (client): every playAt in CBC's backup hit effects (5.8.2: 9 calls in backupSolidEffect / backupFluidEffect) is skipped when ours replace it. */
@Mixin(value = BackupBlockHitEffects.class, remap = false)
public abstract class MixinBackupHitEffectSfxMute {
    @Unique private static Method radar$hsfxBackupMute;
    @Unique private static boolean radar$hsfxBackupLooked, radar$hsfxBackupWarned;

    @Redirect(require = 0, method = {"backupSolidEffect", "backupFluidEffect"}, remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/simibubi/create/AllSoundEvents$SoundEntry;playAt(Lnet/minecraft/world/level/Level;DDDFFZ)V"))
    private static void radar$hsfxBackupMaybePlay(com.simibubi.create.AllSoundEvents.SoundEntry sound, Level level, double x, double y, double z,
                                        float volume, float pitch, boolean fade) {
        if (!radar$hsfxBackupMuted()) sound.playAt(level, x, y, z, volume, pitch, fade);
    }

    @Unique
    private static boolean radar$hsfxBackupMuted() {
        try {
            if (!radar$hsfxBackupLooked) {
                radar$hsfxBackupLooked = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").info("[HITSFX] mute redirect BackupBlockHitEffects active (SFX-HIT-1; require = 0: absent line = not applied on this CBC)");
                Object mod = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon").orElseThrow().getMod();
                radar$hsfxBackupMute = Class.forName("com.yourname.radaraddon.client.HitSfxClient", true, mod.getClass().getClassLoader())
                        .getMethod("muteCbcHitSoundInContext");
            }
            return radar$hsfxBackupMute != null && Boolean.TRUE.equals(radar$hsfxBackupMute.invoke(null));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            if (!radar$hsfxBackupWarned) {
                radar$hsfxBackupWarned = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[HITSFX] mute bridge unavailable; CBC hit sounds play", ex);
            }
            return false;
        }
    }
}
