package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.TrackBeltSpeed;
import com.yourname.radaraddon.vehicle.wheel.TrackGearbox;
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
 * （{@link TrackDriveFx#audible}）就停。TR-5 R1 {@code interior} = 坐在这辆车上听的车内录音：贴着听者（relative、不衰减、立体声）；
 * 发动机拆成两条录音：{@link #ENGINE} = 怠速、{@link #THROTTLE} = 高转，按 {@link #throttleMix} 等功率交叉混。顶层类，不用枚举。
 */
@OnlyIn(Dist.CLIENT)
public class TrackLoopSound extends AbstractTickableSoundInstance implements com.yourname.radaraddon.audio.FrameSound {
	public static final int ENGINE = 0, CLATTER = 1, THROTTLE = 2;
	private final TrackDriveState state;
	private final int mode;
	private final boolean interior;
	private float mixed = 0.01f;
	private final org.joml.Vector3d world = new org.joml.Vector3d();

	public TrackLoopSound(SoundEvent sound, TrackDriveState state, int mode) {
		this(sound, state, mode, false);
	}

	public TrackLoopSound(SoundEvent sound, TrackDriveState state, int mode, boolean interior) {
		super(sound, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
		this.state = state;
		this.mode = mode;
		this.interior = interior;
		this.looping = true;
		this.delay = 0;
		this.attenuation = interior ? Attenuation.NONE : Attenuation.LINEAR;
		this.relative = interior;
		this.x = interior ? 0.0 : state.anchor.x;
		this.y = interior ? 0.0 : state.anchor.y;
		this.z = interior ? 0.0 : state.anchor.z;
		// Playback range uses the starting gain. Fade each layer in from its own quiet mix.
		this.volume = !interior && state.giant ? 1.6f : mixed;
		this.pitch = (mode == CLATTER ? 0.8f : 1.0f) * (state.giant ? TrackDriveFx.GIANT_PITCH : 1.0f);
	}

	/**
	 * TR-5 R1 高转那条占多少（0 = 全怠速、1 = 全高转）：转速比离开怠速 r（0..1）与负荷一起推，起步吃力时怠速转速也已经是轰油门的声。
	 */
	static double throttleMix(double engine, double load) {
		double r = Mth.clamp((engine - TrackGearbox.IDLE) / (1.0 - TrackGearbox.IDLE), 0.0, 1.0);
		return Mth.clamp(0.7 * r + 0.6 * Mth.clamp(load, 0.0, 1.0), 0.0, 1.0);
	}

	@Override
	public void tick() {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		long now = mc.level == null ? 0 : mc.level.getGameTime();
		if (mc.level == null || now < state.seen || now - state.seen > 40 || !TrackDriveFx.inRange(mc, state) || !TrackDriveFx.audible(state, now, mode)) {
			stop();
			return;
		}
		if (!interior) {
			x = state.anchor.x;
			y = state.anchor.y;
			z = state.anchor.z;
		}
		float vol, pit;
		if (mode == ENGINE || mode == THROTTLE) {
			// 怠速录音在怠速转速是原调、转速上去升到 1.45 倍；高转录音在中高转速附近是原调；两条按 throttleMix 等功率交叉混，
			// 总音量随负荷；换档时转速一掉一回
			double e = state.engine - (state.shifting ? 0.12 : 0.0);
			double r = Mth.clamp((e - TrackGearbox.IDLE) / (1.0 - TrackGearbox.IDLE), 0.0, 1.0);
			double x = throttleMix(e, state.load), level = 0.55 + 0.35 * Mth.clamp(state.load, 0.0, 1.0) + 0.1 * r;
			pit = (float) (mode == ENGINE ? 1.0 + 0.45 * r : 0.75 + 0.4 * r);
			vol = (float) (level * (mode == ENGINE ? Math.cos(x * Math.PI / 2) : Math.sin(x * Math.PI / 2)));
		} else {
			// S1 音量按整排带速开方（TrackBeltSpeed.clatterVolume）：原来线性 v / 6，低速被发动机录音盖住
			vol = (float) TrackBeltSpeed.clatterVolume(state.speed);
			pit = (float) TrackBeltSpeed.clatterPitch(state.speed);
		}
		if (state.giant) pit *= TrackDriveFx.GIANT_PITCH;   // GT-1 R6 巨型履带：同一套录音整体压低
		if (!interior && state.giant) vol *= 1.35f;
		volume = mixed = Mth.lerp(0.15f, mixed, vol);
		pitch = Mth.lerp(0.2f, pitch, pit);
	}

    @Override public void sampleFrame(float partial) {
        if (interior || state.localAnchor == null) return;
        var level = net.minecraft.client.Minecraft.getInstance().level;
        var ship = com.yourname.radaraddon.vs2.VsPhysics.clientShip(level, state.id);
        if (ship == null) return;
        if (!com.yourname.radaraddon.vs2.VsPhysics.renderPointToWorld(ship, state.localAnchor, world)) return;
        x = world.x;
        y = world.y;
        z = world.z;
    }

    public void requestStop() {
		stop();
	}
}
