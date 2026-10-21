package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;

/**
 * Launch presentation for campaign missiles (Tor, coastal ASM): ejection smoke and the launch sound. These used the
 * small-explosion spectacle, which read as the launcher blowing itself up (user 10-21). FX only, no damage.
 */
public final class CampaignLaunchFx {
    private CampaignLaunchFx() {}

    static void coldLaunch(ServerLevel l, double x, double y, double z) {
        l.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y, z, 10, .5, .3, .5, .03);
        l.sendParticles(ParticleTypes.CLOUD, x, y, z, 8, .4, .2, .4, .05);
        var spark = MianbaosModernwarfareModParticleTypes.SPARK.get();
        if (spark != null) l.sendParticles(spark, x, y, z, 4, .2, .2, .2, .05);
        l.playSound(null, x, y, z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.HOSTILE, 4f, .95f + l.random.nextFloat() * .1f);
    }
}
