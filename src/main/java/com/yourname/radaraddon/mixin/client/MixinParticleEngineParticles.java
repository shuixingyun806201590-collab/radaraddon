package com.yourname.radaraddon.mixin.client;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Queue;

/**
 * 不再织进 {@code ParticleEngine}。{@code @Accessor("particles")} 在 official 下能编、
 * 运行时字段是 {@code f_107289_}，remap 对不上会直接崩客户端。
 * 水面大烟改这里反射读队列。
 */
public final class MixinParticleEngineParticles {

	private static volatile Field cache;
	private static volatile boolean resolved;

	private MixinParticleEngineParticles() {}

	@SuppressWarnings("unchecked")
	public static Map<ParticleRenderType, Queue<Particle>> queues(ParticleEngine engine) {
		if (engine == null) return null;
		Field f = field();
		if (f == null) return null;
		try {
			Object v = f.get(engine);
			if (v instanceof Map<?, ?> m) {
				return (Map<ParticleRenderType, Queue<Particle>>) m;
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

	private static Field field() {
		if (resolved) return cache;
		synchronized (MixinParticleEngineParticles.class) {
			if (resolved) return cache;
			for (String n : new String[]{"f_107289_", "particles"}) {
				try {
					Field f = ParticleEngine.class.getDeclaredField(n);
					f.setAccessible(true);
					cache = f;
					break;
				} catch (NoSuchFieldException ignored) {
				}
			}
			resolved = true;
			return cache;
		}
	}
}
