package com.yourname.radaraddon.mixin.cbc;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import java.lang.reflect.Method;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior;

/**
 * 巨炮弹、发射药只能进巨炮身管或螺闩；钩锁炮的钩弹只能进钩锁炮管或炮闩（GRP-1，规则在桥的 {@code refusesHook}）。
 * 普通 CBC 炮的装填都走 {@code canLoadBlock}。
 */
@Mixin(value = BigCannonBehavior.class, remap = false)
public abstract class MixinBigCannonNavalMunition {

	@Unique
	private static volatile Method radar$navalMunition;

	@Unique
	private static volatile Method radar$navalBlock;

	@Unique
	private static volatile Method radar$hookRule;

	@Unique
	private static volatile boolean radar$navalLooked;

	@Unique
	private static volatile long radar$retryAt;

	@Inject(method = "canLoadBlock", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$navalMunitionOnly(
			StructureTemplate.StructureBlockInfo info,
			CallbackInfoReturnable<Boolean> cir
	) {
		try {
			if (info == null) {
				return;
			}
			BigCannonBehavior self = (BigCannonBehavior) (Object) this;
			SmartBlockEntity be = self.blockEntity;
			Block host = be == null ? null : be.getBlockState().getBlock();
			if (radar$reject(info.state().getBlock(), host)) {
				cir.setReturnValue(false);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static boolean radar$reject(Block munition, Block host) {
		if (radar$refusesHook(munition, host)) {
			return true;
		}
		if (!radar$isNavalMunition(munition)) {
			return false;
		}
		return !radar$isNavalBlock(host);
	}

	@Unique
	private static boolean radar$isNavalMunition(Block block) {
		Method method = radar$method("isNavalMunition");
		if (method == null || block == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(method.invoke(null, block));
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** GRP-1：钩弹单独判，宿主不是钩锁炮管/炮闩就拒绝（海军炮管也拒绝）。 */
	@Unique
	private static boolean radar$refusesHook(Block munition, Block host) {
		Method method = radar$method("refusesHook");
		if (method == null || munition == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(method.invoke(null, munition, host));
		} catch (Throwable ignored) {
			return false;
		}
	}

	@Unique
	private static boolean radar$isNavalBlock(Block block) {
		Method method = radar$method("isNavalBlock");
		if (method == null || block == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(method.invoke(null, block));
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** 只反射 {@code NavalCbcBridge}；解析失败 5 秒后重试，期间按 CBC 原逻辑（不拒绝装填）。 */
	@Unique
	private static Method radar$method(String name) {
		if (!radar$navalLooked) {
			long now = System.nanoTime();
			if (now >= radar$retryAt) {
				radar$retryAt = now + 5_000_000_000L;
				try {
					Class<?> bridge = Class.forName(
							"com.yourname.radaraddon.cannon.naval.NavalCbcBridge",
							true,
							radar$cl()
					);
					radar$navalMunition = bridge.getMethod("isNavalMunition", Block.class);
					radar$navalBlock = bridge.getMethod("isNavalBlock", Block.class);
					radar$hookRule = bridge.getMethod("refusesHook", Block.class, Block.class);
					radar$navalLooked = true;
				} catch (Throwable ignored) {
					radar$navalMunition = null;
					radar$navalBlock = null;
					radar$hookRule = null;
				}
			}
		}
		if ("isNavalMunition".equals(name)) {
			return radar$navalMunition;
		}
		if ("refusesHook".equals(name)) {
			return radar$hookRule;
		}
		return radar$navalBlock;
	}

	@Unique
	private static ClassLoader radar$cl() {
		try {
			Object inst = ModList.get()
					.getModContainerById("radaraddon")
					.map(ModContainer::getMod)
					.orElse(null);
			if (inst != null) {
				return inst.getClass().getClassLoader();
			}
		} catch (Throwable ignored) {
		}
		return MixinBigCannonNavalMunition.class.getClassLoader();
	}
}
