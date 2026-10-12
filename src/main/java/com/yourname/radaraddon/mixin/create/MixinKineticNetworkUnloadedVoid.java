package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.util.ConcurrentModificationException;
import java.util.Map;

/**
 * 修 Create 应力网「虚空消耗」+ 船上隔空并网。
 * 不 implements radaraddon 接口（会写进 KineticNetwork 常量池 → Create CL CNF）。
 * 织进 Create 后禁止硬引用 radaraddon，走 ModList ClassLoader 反射。
 */
@Mixin(value = KineticNetwork.class, remap = false)
public abstract class MixinKineticNetworkUnloadedVoid {

	@Shadow
	private float unloadedCapacity;
	@Shadow
	private float unloadedStress;
	@Shadow
	private int unloadedMembers;
	@Shadow
	private float currentCapacity;
	@Shadow
	private float currentStress;
	@Shadow
	public Map<KineticBlockEntity, Float> members;

	@Shadow
	public abstract void updateNetwork();

	@Shadow
	public abstract int getSize();

	@Unique
	private int radaraddon$stablePeriods;
	@Unique
	private int radaraddon$lastMemberCount = Integer.MIN_VALUE;
	@Unique
	private long radaraddon$lastPeriod = Long.MIN_VALUE;
	@Unique
	private long radaraddon$lastSplitAt = Long.MIN_VALUE;
	@Unique
	private static Method radar$onShip;
	@Unique
	private static Method radar$split;

	@Inject(method = "sync", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$syncSnapshot(CallbackInfo ci) {
		ci.cancel();
		if (members == null || members.isEmpty()) {
			return;
		}
		KineticBlockEntity[] copy;
		try {
			copy = members.keySet().toArray(new KineticBlockEntity[0]);
		} catch (ConcurrentModificationException ignored) {
			return;
		}
		for (KineticBlockEntity be : copy) {
			if (be == null || be.isRemoved() || !members.containsKey(be)) {
				continue;
			}
			try {
				be.updateFromNetwork(currentCapacity, currentStress, getSize());
			} catch (ConcurrentModificationException ignored) {
			}
		}
	}

	@Inject(method = "addSilently", at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$clearVoidAfterJoin(KineticBlockEntity be, float lastCapacity, float lastStress, CallbackInfo ci) {
		if (!radaraddon$anyLiveMemberOnShip()) {
			return;
		}
		radaraddon$clearVoidIfFullyLoaded();
		radaraddon$dropUnloadedIfShipFullyLoaded();
	}

	@Inject(method = "calculateStress", at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$clearVoidBeforeStress(CallbackInfoReturnable<Float> cir) {
		if (!radaraddon$anyLiveMemberOnShip()) {
			return;
		}
		radaraddon$clearVoidIfFullyLoaded();
		radaraddon$dropUnloadedIfShipFullyLoaded();
	}

	@Inject(method = "calculateCapacity", at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$clearVoidBeforeCapacity(CallbackInfoReturnable<Float> cir) {
		if (!radaraddon$anyLiveMemberOnShip()) {
			return;
		}
		radaraddon$clearVoidIfFullyLoaded();
		radaraddon$dropUnloadedIfShipFullyLoaded();
	}

	@Unique
	public void radaraddon$scrubUnloadedVoid(long gameTime) {
		radaraddon$clearVoidIfFullyLoaded();
		boolean shipDrop = radaraddon$dropUnloadedIfShipFullyLoaded();
		if (unloadedMembers > 0) {
			long period = gameTime / 40L;
			if (period != radaraddon$lastPeriod) {
				radaraddon$lastPeriod = period;
				int size = members == null ? 0 : members.size();
				if (size == radaraddon$lastMemberCount) {
					radaraddon$stablePeriods++;
				} else {
					radaraddon$stablePeriods = 0;
					radaraddon$lastMemberCount = size;
				}
				int need = radaraddon$anyLiveMemberOnShip() ? 2 : 8;
				if (radaraddon$stablePeriods >= need) {
					unloadedMembers = 0;
					unloadedStress = 0.0F;
					unloadedCapacity = 0.0F;
					shipDrop = true;
				}
			}
		}
		if (shipDrop) {
			updateNetwork();
		}
		radaraddon$splitWifiIfNeeded(gameTime);
	}

	@Unique
	private void radaraddon$splitWifiIfNeeded(long gameTime) {
		if (members == null || members.size() < 2) {
			return;
		}
		if (gameTime - radaraddon$lastSplitAt < 40L) {
			return;
		}
		if (radaraddon$splitWifi(members.keySet())) {
			radaraddon$lastSplitAt = gameTime;
			unloadedMembers = 0;
			unloadedStress = 0.0F;
			unloadedCapacity = 0.0F;
		}
	}

	@Unique
	private void radaraddon$clearVoidIfFullyLoaded() {
		if (unloadedMembers > 0) {
			return;
		}
		unloadedMembers = 0;
		unloadedStress = 0.0F;
		unloadedCapacity = 0.0F;
	}

	@Unique
	private boolean radaraddon$dropUnloadedIfShipFullyLoaded() {
		if (unloadedMembers <= 0 && unloadedStress == 0.0F && unloadedCapacity == 0.0F) {
			return false;
		}
		if (!radaraddon$allLiveMembersOnLoadedShip()) {
			return false;
		}
		unloadedMembers = 0;
		unloadedStress = 0.0F;
		unloadedCapacity = 0.0F;
		return true;
	}

	@Unique
	private boolean radaraddon$allLiveMembersOnLoadedShip() {
		if (members == null || members.isEmpty()) {
			return false;
		}
		for (KineticBlockEntity m : members.keySet()) {
			if (m == null || m.isRemoved()) {
				return false;
			}
			if (m.getLevel() == null || m.getLevel().isClientSide || m.getBlockPos() == null
					|| !m.getLevel().isLoaded(m.getBlockPos())) {
				return false;
			}
			if (!radaraddon$memberOnShip(m)) {
				return false;
			}
		}
		return true;
	}

	@Unique
	private boolean radaraddon$anyLiveMemberOnShip() {
		if (members == null || members.isEmpty()) {
			return false;
		}
		for (KineticBlockEntity m : members.keySet()) {
			if (m == null || m.isRemoved()) {
				continue;
			}
			BlockPos p = m.getBlockPos();
			if (p != null && radaraddon$memberOnShip(m)) {
				return true;
			}
		}
		return false;
	}

	@Unique
	private static boolean radaraddon$memberOnShip(KineticBlockEntity m) {
		try {
			if (radar$onShip == null) {
				radar$onShip = Class.forName(
						"com.yourname.radaraddon.compat.create.CreateKineticMixinBridge",
						true, radar$cl())
						.getMethod("isOnShip", Object.class);
			}
			Object v = radar$onShip.invoke(null, m);
			return v instanceof Boolean b && b;
		} catch (Throwable t) {
			return false;
		}
	}

	@Unique
	private static boolean radaraddon$splitWifi(Object members) {
		try {
			if (radar$split == null) {
				radar$split = Class.forName(
						"com.yourname.radaraddon.compat.create.CreateKineticMixinBridge",
						true, radar$cl())
						.getMethod("splitIfWifiMerged", Object.class);
			}
			Object v = radar$split.invoke(null, members);
			return v instanceof Boolean b && b;
		} catch (Throwable t) {
			return false;
		}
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
