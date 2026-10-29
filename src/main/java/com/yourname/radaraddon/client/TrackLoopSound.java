package com.yourname.radaraddon.client;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * TR-4 履带车循环声（一辆车各一份）：{@link #ENGINE} 发动机（转速比 → 音调、负荷 → 音量，换档时转速一掉一回）、
 * {@link #CLATTER} 履带哗啦声（地速 → 音量 / 音调）。位置跟着车（{@link TrackDriveState#anchor}）；车 2 s 没报到、或没人开了
 * （{@link TrackDriveFx#audible}）就停。顶层类，不用枚举。
 */
@OnlyIn(Dist.CLIENT)
public class TrackLoopSound extends AbstractTickableSoundInstance {
	public static final int ENGINE = 0, CLATTER = 1;
	private final TrackDriveState state;
	private final int mode;

	public TrackLoopSound(SoundEvent sound, TrackDriveState state, int mode) {
		super(sound, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
		this.state = state;
		this.mode = mode;
		this.looping = true;
		this.delay = 0;
		this.attenuation = Attenuation.LINEAR;
		this.relative = false;
		this.x = state.anchor.x;
		this.y = state.anchor.y;
		this.z = state.anchor.z;
		this.volume = 0.01f;
		this.pitch = mode == ENGINE ? 0.6f : 0.8f;
	}

	@Override
	public void tick() {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		long now = mc.level == null ? 0 : mc.level.getGameTime();
		if (mc.level == null || now - state.seen > 40 || !TrackDriveFx.audible(state, now, mode)) {
			stop();
			return;
		}
		x = state.anchor.x;
		y = state.anchor.y;
		z = state.anchor.z;
		float vol, pit;
		if (mode == ENGINE) {
			double e = state.engine - (state.shifting ? 0.12 : 0.0);
			pit = (float) (0.55 + 0.8 * Mth.clamp(e, 0.0, 1.0));
			vol = (float) (0.35 + 0.55 * Mth.clamp(state.load, 0.0, 1.0) + 0.1 * Mth.clamp(e, 0.0, 1.0));
		} else {
			double v = state.speed;
			vol = (float) Mth.clamp(v / 6.0, 0.0, 1.0) * 0.9f;
			pit = (float) Mth.clamp(0.7 + v * 0.05, 0.7, 1.35);
		}
		volume = Mth.lerp(0.15f, volume, vol);
		pitch = Mth.lerp(0.2f, pitch, pit);
	}

	public void requestStop() {
		stop();
	}
}
