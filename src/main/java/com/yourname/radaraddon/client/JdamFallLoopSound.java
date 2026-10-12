package com.yourname.radaraddon.client;

import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.HashMap;
import java.util.Map;

/**
 * 航弹下落尖啸。跟着客户端看见的弹走，音高保持录音原样。
 * 独立顶层类，不挂事件总线。
 */
@OnlyIn(Dist.CLIENT)
public final class JdamFallLoopSound extends AbstractTickableSoundInstance {

	// UUID logical identities cannot collide with vanilla's reusable numeric entity IDs.
	private static final Map<Object, JdamFallLoopSound> LIVE = new HashMap<>();
	private static final double HEAR = 640.0;

	private final int entityId;
	private final Entity source;
	private final boolean logical;
	private final Object key;

	private JdamFallLoopSound(Entity bomb, boolean logical) {
		super(ModSounds.JDAM_FALL.get(), SoundSource.WEATHER, SoundInstance.createUnseededRandom());
		this.entityId = bomb.getId();
		this.source = bomb;
		this.logical = logical;
		this.key = logical ? bomb.getUUID() : bomb.getId();
		this.looping = true;
		this.delay = 0;
		this.attenuation = Attenuation.NONE;
		this.relative = false;
		this.volume = 0.55f;
		this.pitch = 1.0f;
		this.x = bomb.getX();
		this.y = bomb.getY();
		this.z = bomb.getZ();
	}

	public static void ensure(Entity bomb) {
		if (bomb != null && MunitionDisplay.tracked(bomb.getUUID())) return;
		ensure(bomb, false);
	}

	/** Detached snapshot proxy, never registered in ClientLevel. */
	static void ensureLogical(Entity bomb) {
		ensure(bomb, true);
	}

	private static void ensure(Entity bomb, boolean logical) {
		if (bomb == null || bomb.level() == null || !bomb.level().isClientSide()) return;
		if (!bomb.isAlive()) return;
		Object key = logical ? bomb.getUUID() : bomb.getId();
		JdamFallLoopSound live = LIVE.get(key);
		if (live != null && live.source == bomb && !live.isStopped()) return;
		if (live != null) stopSound(live);
		JdamFallLoopSound next = new JdamFallLoopSound(bomb, logical);
		LIVE.put(key, next);
		Minecraft.getInstance().getSoundManager().play(next);
	}

	static void stopForEntity(Entity entity) {
		if (entity == null) return;
		stopBound(entity.getId(), entity);
	}

	static void stopLogical(Entity proxy) {
		if (proxy != null) stopBound(proxy.getUUID(), proxy);
	}

	private static void stopBound(Object key, Entity source) {
		JdamFallLoopSound sound = LIVE.get(key);
		if (sound != null && sound.source == source) {
			LIVE.remove(key, sound);
			stopSound(sound);
		}
	}

	private static void stopSound(JdamFallLoopSound sound) {
		sound.stop();
		Minecraft.getInstance().getSoundManager().stop(sound);
	}

	/** Sound engine may stop ticking on disconnect; release source/world references explicitly. */
	static void clear() {
		LIVE.values().forEach(JdamFallLoopSound::stopSound);
		LIVE.clear();
	}

	@Override
	public void tick() {
		Minecraft mc = Minecraft.getInstance();
		Entity bomb = logical ? source : mc.level == null ? null : mc.level.getEntity(entityId);
		if (bomb != source || mc.level != source.level() || !source.isAlive()
				|| (logical ? !MunitionDisplay.effectActive(source) : bomb.isInWater() || bomb.isUnderWater())) {
			LIVE.remove(key, this);
			stop();
			return;
		}
		this.x = bomb.getX();
		this.y = bomb.getY();
		this.z = bomb.getZ();
		Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
		double dist = ear.distanceTo(new Vec3(this.x, this.y, this.z));
		if (dist > HEAR) {
			this.volume = 0.0f;
		} else {
			this.volume = (float) Mth.clamp(1.2 - dist / 560.0, 0.45, 1.0);
		}
		this.pitch = 1.0f;
	}
}
