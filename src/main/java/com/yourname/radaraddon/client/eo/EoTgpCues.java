package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.eo.net.EoStatePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Vanilla lock/laser cue sounds. Edges only; same state does not repeat. */
@OnlyIn(Dist.CLIENT)
public final class EoTgpCues {
	private static String lastTrack = "";
	private static boolean lastLaser;
	private static boolean primed;

	private EoTgpCues() {}

	public static void reset() {
		lastTrack = "";
		lastLaser = false;
		primed = false;
	}

	public static void tick() {
		EoStatePacket s = EoClientSession.state();
		String track = s == null || s.trackState == null ? "" : s.trackState;
		boolean laser = s != null && s.laser;
		if (!primed) {
			lastTrack = track;
			lastLaser = laser;
			primed = true;
			return;
		}
		if (EoTgpClientConfig.cues()) {
			if ("TRACKING".equals(track) && !"TRACKING".equals(lastTrack)) {
				play(1.55f, true);
			}
			if (("MEMORY".equals(track) || "LOST".equals(track)) && "TRACKING".equals(lastTrack)) {
				play(0.55f, false);
			}
			if (laser && !lastLaser) {
				click(1.35f);
			} else if (!laser && lastLaser) {
				click(0.70f);
			}
		}
		lastTrack = track;
		lastLaser = laser;
	}

	private static void play(float pitch, boolean lock) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		mc.player.playNotifySound(
				lock ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.NOTE_BLOCK_BASS.get(),
				SoundSource.PLAYERS,
				0.35f,
				pitch);
	}

	private static void click(float pitch) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		mc.player.playNotifySound(SoundEvents.UI_BUTTON_CLICK.get(), SoundSource.PLAYERS, 0.28f, pitch);
	}
}
