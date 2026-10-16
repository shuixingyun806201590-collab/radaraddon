package com.yourname.radaraddon.mixin.cbc;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import java.lang.reflect.Method;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannons.CannonBehavior;

/**
 * 螺闩开合、焊枪、{@code onPlace} 都会 {@code setConnectedFace(true)}。
 * 巨炮对面是非法闩时直接取消，避免 CBC 钢速射闩接到身管上。
 * <p>
 * 织进 CBC 后禁止硬引用 radaraddon（CNF）：{@code NavalCannonJoin}/{@code VS2ReflectionHelper} 走 ClassLoader 反射；
 * 桥接失败或抛错一律按 CBC 原逻辑（不取消）。
 */
@Mixin(value = CannonBehavior.class, remap = false)
public abstract class MixinCannonBehaviorNavalJoin {

	@Unique
	private static volatile boolean radar$resolved;
	@Unique
	private static volatile long radar$retryAt;
	@Unique
	private static volatile Method radar$allows;
	@Unique
	private static volatile Method radar$liveLevel;

	@Inject(method = "setConnectedFace", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$navalJoin(Direction face, boolean isConnected, CallbackInfo ci) {
		if (!radaraddon$illegalNavalJoin(face, isConnected)) {
			return;
		}
		ci.cancel();
	}

	@Inject(method = "setWelded", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$navalWeld(Direction face, boolean welded, CallbackInfo ci) {
		if (!radaraddon$illegalNavalJoin(face, welded)) {
			return;
		}
		ci.cancel();
	}

	@Unique
	private boolean radaraddon$illegalNavalJoin(Direction face, boolean joining) {
		if (!joining || face == null) {
			return false;
		}
		try {
			CannonBehavior self = (CannonBehavior) (Object) this;
			SmartBlockEntity be = self.blockEntity;
			if (be == null) {
				return false;
			}
			Level level = be.getLevel();
			if (level == null) {
				return false;
			}
			radar$resolve();
			Method live = radar$liveLevel;
			Method allows = radar$allows;
			if (live == null || allows == null) {
				return false;
			}
			if (!Boolean.TRUE.equals(live.invoke(null, level))) {
				return false;
			}
			Block here = be.getBlockState().getBlock();
			Block other = level.getBlockState(be.getBlockPos().relative(face)).getBlock();
			return Boolean.FALSE.equals(allows.invoke(null, here, other));
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** 解析失败（模组还没构造完等）不永久放弃，5 秒后再试；期间按 CBC 原逻辑。 */
	@Unique
	private static void radar$resolve() {
		if (radar$resolved) {
			return;
		}
		long now = System.nanoTime();
		if (now < radar$retryAt) {
			return;
		}
		radar$retryAt = now + 5_000_000_000L;
		ClassLoader cl = radar$cl();
		Method allows = null;
		Method live = null;
		try {
			allows = Class.forName("com.yourname.radaraddon.cannon.naval.NavalCannonJoin", true, cl)
					.getMethod("allows", Block.class, Block.class);
			live = Class.forName("com.yourname.radaraddon.vs2.VS2ReflectionHelper", true, cl)
					.getMethod("isLiveMinecraftLevel", Level.class);
		} catch (Throwable ignored) {
			allows = null;
			live = null;
		}
		radar$allows = allows;
		radar$liveLevel = live;
		radar$resolved = allows != null && live != null;
	}

	@Unique
	private static ClassLoader radar$cl() {
		try {
			Object inst = net.minecraftforge.fml.ModList.get()
					.getModContainerById("radaraddon")
					.map(net.minecraftforge.fml.ModContainer::getMod)
					.orElse(null);
			if (inst != null) {
				return inst.getClass().getClassLoader();
			}
		} catch (Throwable ignored) {
		}
		return Thread.currentThread().getContextClassLoader();
	}
}
