package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * 场外支援远距开火音：倒计时一开始按轮播，音源在来袭生成点。顶层类，禁止内部类型。
 */
public final class MiluStrikeVolleyAudio {

    /** 固定听距（格）；衰减拉得很开，音量走 {@link #PLAY_VOLUME}，不要贴脸。 */
    public static final float HEAR_RANGE = 2000f;
    private static final float PLAY_VOLUME = 0.78F;

    private MiluStrikeVolleyAudio() {}

    public static void playFar(@Nullable ServerLevel level, @Nullable MiluStrikeJob job, @Nullable Vec3 spawn) {
        if (level == null || job == null || spawn == null) {
            return;
        }
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return;
        }
        if (!Double.isFinite(spawn.x) || !Double.isFinite(spawn.y) || !Double.isFinite(spawn.z)) {
            return;
        }
        SoundEvent snd = soundFor(job.kind, job.ammo);
        if (snd == null) {
            return;
        }
        float pitch = 0.94F + level.random.nextFloat() * 0.08F;
        level.playSound(null, spawn.x, spawn.y, spawn.z, snd, SoundSource.WEATHER, PLAY_VOLUME, pitch);
    }

    @Nullable
    public static SoundEvent soundFor(byte kind, byte ammoId) {
        if (kind == MiluStrikeCatalog.KIND_MORTAR) {
            return ModSounds.MILU_VOLLEY_MORTAR.get();
        }
        if (kind == MiluStrikeCatalog.KIND_ROCKET) {
            return ModSounds.MILU_VOLLEY_ROCKET.get();
        }
        if (kind == MiluStrikeCatalog.KIND_BOMB) {
            return null;
        }
        if (kind == MiluStrikeCatalog.KIND_MISSILE) {
            return MiluStrikeCatalog.missileLaunchSound(ammoId) ? ModSounds.MILU_VOLLEY_MISSILE.get() : null;
        }
        if (kind == MiluStrikeCatalog.KIND_CANNON) {
            return ammoId == MiluStrikeCatalog.AMMO_NAVAL_HE
                    ? ModSounds.MILU_VOLLEY_HEAVY.get()
                    : ModSounds.MILU_VOLLEY_CANNON.get();
        }
        return null;
    }
}
