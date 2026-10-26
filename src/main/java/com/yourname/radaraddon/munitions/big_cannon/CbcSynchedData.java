package com.yourname.radaraddon.munitions.big_cannon;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * 巨炮炮弹（HE/AP/核、实心弹、登陆舱）共用的 CBC {@code defineSynchedData} 挂钩。顶层类，禁止内部类型。
 * <p>
 * 先挂 {@link AbstractBigCannonProjectile} 的实现（含 TRACER），找不到再挂 {@link AbstractCannonProjectile}；
 * 都挂不上时手动 define 质量（FLOAT）与 TRACER，保证 CBC 读这两个键不炸。
 * {@code unreflectSpecial} 要调用方自己的 Lookup，所以子类把 {@code MethodHandles.lookup()} 传进来。
 */
public final class CbcSynchedData {

	private static final EntityDataAccessor<Byte> FLAGS =
			findAccessor(AbstractCannonProjectile.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Float> MASS =
			findAccessor(AbstractCannonProjectile.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<ItemStack> TRACER =
			findAccessor(AbstractBigCannonProjectile.class, EntityDataSerializers.ITEM_STACK);

	private CbcSynchedData() {}

	/** 在子类静态块里调用：{@code CbcSynchedData.hook(MethodHandles.lookup(), Foo.class, "舰炮榴弹")}。 */
	@Nullable
	public static MethodHandle hook(MethodHandles.Lookup lookup, Class<?> caller, String who) {
		Class<?>[] hosts = { AbstractBigCannonProjectile.class, AbstractCannonProjectile.class };
		String[] names = { "defineSynchedData", "m_8097_" };
		for (Class<?> host : hosts) {
			for (String name : names) {
				try {
					Method m = host.getDeclaredMethod(name);
					m.setAccessible(true);
					return lookup.unreflectSpecial(m, caller);
				} catch (Throwable ignored) {
				}
			}
		}
		System.err.println("[雷达附属] " + who + "无法挂钩 CBC defineSynchedData，改为手动登记质量/曳光键");
		return null;
	}

	/**
	 * 子类 {@code defineSynchedData()} 里调用。父实现登记过的键再 define 会抛 IllegalArgumentException（重复），
	 * 吞掉即可；父实现缺的键（挂到了 AbstractCannonProjectile 少 TRACER，或完全没挂上）在这里补齐。
	 */
	public static void define(@Nullable MethodHandle parent, Entity self, SynchedEntityData data) {
		if (parent != null) {
			try {
				parent.invoke(self);
			} catch (Throwable ignored) {
			}
		}
		defineIfMissing(data, FLAGS, (byte) 0);
		defineIfMissing(data, MASS, 0.0F);
		defineIfMissing(data, TRACER, ItemStack.EMPTY);
	}

	private static <T> void defineIfMissing(SynchedEntityData data, @Nullable EntityDataAccessor<T> key, T value) {
		if (key == null) {
			return;
		}
		try {
			data.define(key, value);
		} catch (IllegalArgumentException ignored) {
		}
	}

	@Nullable
	public static EntityDataAccessor<ItemStack> tracer() {
		return TRACER;
	}

	@SuppressWarnings("unchecked")
	@Nullable
	private static <T> EntityDataAccessor<T> findAccessor(Class<?> host, Object serializer) {
		try {
			for (Field f : host.getDeclaredFields()) {
				if (!Modifier.isStatic(f.getModifiers()) || f.getType() != EntityDataAccessor.class) {
					continue;
				}
				f.setAccessible(true);
				EntityDataAccessor<?> accessor = (EntityDataAccessor<?>) f.get(null);
				if (accessor == null) {
					continue;
				}
				if (accessor.getSerializer() == serializer) {
					return (EntityDataAccessor<T>) accessor;
				}
			}
		} catch (Exception ignored) {
		}
		return null;
	}
}
