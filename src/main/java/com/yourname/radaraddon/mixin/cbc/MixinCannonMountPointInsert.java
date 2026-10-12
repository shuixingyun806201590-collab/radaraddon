package com.yourname.radaraddon.mixin.cbc;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint;
import com.simibubi.create.foundation.utility.VecHelper;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonMunitionBlock;

/**
 * CBC arm deposit on {@code cannon_mount} only loads big-cannon / autocannon.
 * After that miss, insert into our assembled pylon / AA launcher.
 * <p>
 * Also skip {@code loadCartridge}/{@code loadProjectile} when the mount's cannon BE is
 * missing — CBC casts {@code presentBlockEntities.get} to {@code IBigCannonBlockEntity}
 * with no null check (dedicated-server NPE).
 */
@Pseudo
@Mixin(targets = "rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.CannonMountPoint", remap = false)
public abstract class MixinCannonMountPointInsert {

	@Unique
	private static boolean radar$insertResolved;
	@Unique
	private static Method radar$tryInsertM;
	@Unique
	private static Method radar$insertMountM;
	@Unique
	private static Method radar$scaleReloadM;
	@Unique
	private static Method radar$navalM;
	@Unique
	private static Method radar$shipM;

	@Inject(method = "loadCartridge", at = @At("TAIL"), remap = false, require = 0)
	private static void radaraddon$stackCdAfterCartridge(
			ItemStack stack,
			BigCannonMunitionBlock munition,
			AbstractContraptionEntity entity,
			MountedBigCannonContraption cannon,
			CallbackInfo ci
	) {
		radaraddon$applyStackReloadCd(cannon, entity);
	}

	@Inject(method = "loadProjectile", at = @At("TAIL"), remap = false, require = 0)
	private static void radaraddon$stackCdAfterProjectile(
			ItemStack stack,
			BigCannonMunitionBlock munition,
			AbstractContraptionEntity entity,
			MountedBigCannonContraption cannon,
			CallbackInfo ci
	) {
		radaraddon$applyStackReloadCd(cannon, entity);
	}

	@Unique
	private static void radaraddon$applyStackReloadCd(MountedBigCannonContraption cannon, AbstractContraptionEntity entity) {
		if (cannon == null || cannon.presentBlockEntities == null || cannon.getStartPos() == null) {
			return;
		}
		Direction push = cannon.initialOrientation();
		if (push == null) {
			return;
		}
		BlockPos breechPos = cannon.getStartPos().relative(push.getOpposite());
		BlockEntity raw = cannon.presentBlockEntities.get(breechPos);
		if (!(raw instanceof QuickfiringBreechBlockEntity breech)) {
			return;
		}
		PitchOrientedContraptionEntity poce = entity instanceof PitchOrientedContraptionEntity p ? p : null;
		int base = 40;
		try {
			Object rawCd = CBCConfigs.SERVER.cannons.quickfiringBreechLoadingCooldown.get();
			if (rawCd instanceof Number n) {
				base = Math.max(1, n.intValue());
			}
		} catch (Throwable ignored) {
			base = 40;
		}
		breech.setLoadingCooldown(radar$scaleReload(poce, base));
	}

	@Redirect(
			method = "bigCannonInsert",
			at = @At(
					value = "INVOKE",
					target = "Lrbasamoyai/createbigcannons/cannons/big_cannons/breeches/quickfiring_breech/QuickfiringBreechBlockEntity;setLoadingCooldown(I)V"
			),
			remap = false,
			require = 0
	)
	private static void radaraddon$stackReloadCd(
			QuickfiringBreechBlockEntity breech,
			int cd,
			ItemStack stack,
			boolean simulate,
			MountedBigCannonContraption cannon,
			PitchOrientedContraptionEntity poce
	) {
		breech.setLoadingCooldown(radar$scaleReload(poce, cd));
	}

	@Inject(method = "loadCartridge", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void radaraddon$guardCartridge(
			ItemStack stack,
			BigCannonMunitionBlock munition,
			AbstractContraptionEntity entity,
			MountedBigCannonContraption cannon,
			CallbackInfo ci
	) {
		if (!radaraddon$canLoadCartridge(cannon)) {
			ci.cancel();
		}
	}

	@Inject(method = "loadProjectile", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void radaraddon$guardProjectile(
			ItemStack stack,
			BigCannonMunitionBlock munition,
			AbstractContraptionEntity entity,
			MountedBigCannonContraption cannon,
			CallbackInfo ci
	) {
		if (!radaraddon$cannonBeAtStart(cannon)) {
			ci.cancel();
		}
	}

	@Inject(method = "bigCannonInsert", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void radaraddon$guardInsert(
			ItemStack stack,
			boolean simulate,
			MountedBigCannonContraption cannon,
			PitchOrientedContraptionEntity poce,
			CallbackInfoReturnable<ItemStack> cir
	) {
		if (stack == null || cannon == null || cannon.presentBlockEntities == null || cannon.getStartPos() == null) {
			cir.setReturnValue(stack == null ? ItemStack.EMPTY : stack);
			return;
		}
		if (radar$isNaval(cannon)) {
			cir.setReturnValue(stack);
		}
	}

	@Inject(
			method = "bigCannonInsert",
			at = @At(
					value = "INVOKE",
					target = "Lrbasamoyai/createbigcannons/cannons/big_cannons/breeches/quickfiring_breech/CannonMountPoint;loadCartridge(Lnet/minecraft/world/item/ItemStack;Lrbasamoyai/createbigcannons/munitions/big_cannon/BigCannonMunitionBlock;Lcom/simibubi/create/content/contraptions/AbstractContraptionEntity;Lrbasamoyai/createbigcannons/cannon_control/contraption/MountedBigCannonContraption;)V"
			),
			cancellable = true,
			remap = false,
			require = 0
	)
	private static void radaraddon$skipUnsafeCartridge(
			ItemStack stack,
			boolean simulate,
			MountedBigCannonContraption cannon,
			PitchOrientedContraptionEntity poce,
			CallbackInfoReturnable<ItemStack> cir
	) {
		if (!radaraddon$canLoadCartridge(cannon)) {
			cir.setReturnValue(stack);
		}
	}

	@Unique
	private static boolean radaraddon$cannonBeAtStart(MountedBigCannonContraption cannon) {
		if (cannon == null || cannon.presentBlockEntities == null) {
			return false;
		}
		BlockPos start = cannon.getStartPos();
		return start != null && cannon.presentBlockEntities.get(start) instanceof IBigCannonBlockEntity;
	}

	@Unique
	private static boolean radaraddon$canLoadCartridge(MountedBigCannonContraption cannon) {
		if (!radaraddon$cannonBeAtStart(cannon)) {
			return false;
		}
		BlockPos start = cannon.getStartPos();
		Object be = cannon.presentBlockEntities.get(start);
		if (!(be instanceof IBigCannonBlockEntity cbe)) {
			return false;
		}
		try {
			Object raw = cbe.cannonBehavior();
			if (!(raw instanceof BigCannonBehavior)) {
				return false;
			}
			BigCannonBehavior bb = (BigCannonBehavior) raw;
			StructureTemplate.StructureBlockInfo loaded = bb.block();
			if (loaded != null && loaded.state() != null && !loaded.state().isAir()) {
				Direction dir = cannon.initialOrientation();
				if (dir == null) {
					return false;
				}
				return cannon.presentBlockEntities.get(start.relative(dir)) instanceof IBigCannonBlockEntity;
			}
			return true;
		} catch (RuntimeException e) {
			return false;
		}
	}

	/**
	 * CBC {@code fixed_cannon_mount} returns {@code poce.toGlobalVector} (ocean WORLD).
	 * Create arm IK is in shipyard space, so the claw never arrives. Yaw {@code cannon_mount}
	 * already falls through to block center because CBC pops the world vec.
	 */
	@Inject(method = "getInteractionPositionVector", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radar$shipyardArmReach(CallbackInfoReturnable<Vec3> cir) {
		ArmInteractionPoint self = (ArmInteractionPoint) (Object) this;
		Level level = self.getLevel();
		BlockPos pos = self.getPos();
		if (level == null || pos == null) {
			return;
		}
		if (!radar$onShip(level, pos)) {
			return;
		}
		cir.setReturnValue(VecHelper.getCenterOf(pos));
	}

	@Inject(
			method = "getInsertedResultAndDoSomething",
			at = @At("RETURN"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radar$insertRack(
			ItemStack stack,
			boolean simulate,
			AbstractMountedCannonContraption contraption,
			PitchOrientedContraptionEntity poce,
			CallbackInfoReturnable<ItemStack> cir
	) {
		if (stack == null || stack.isEmpty() || poce == null) {
			return;
		}
		ItemStack left = cir.getReturnValue();
		if (left != null && left.getCount() < stack.getCount()) {
			return;
		}
		try {
			radar$resolveInsert();
			if (radar$tryInsertM == null) {
				return;
			}
			Object ours = radar$tryInsertM.invoke(null, poce, stack, simulate);
			if (ours instanceof ItemStack out && out.getCount() < stack.getCount()) {
				cir.setReturnValue(out);
			}
		} catch (Throwable ignored) {
		}
	}

	/**
	 * CBC Forge mixin implements {@code insert}; if that path skipped our rack
	 * (null POCE on VS, etc.), still try the mount BE.
	 */
	@Inject(
			method = "insert(Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/item/ItemStack;",
			at = @At("RETURN"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radar$insertViaMount(ItemStack stack, boolean simulate, CallbackInfoReturnable<ItemStack> cir) {
		if (stack == null || stack.isEmpty()) {
			return;
		}
		ItemStack left = cir.getReturnValue();
		if (left != null && left.getCount() < stack.getCount()) {
			return;
		}
		ArmInteractionPoint self = (ArmInteractionPoint) (Object) this;
		Level level = self.getLevel();
		BlockPos pos = self.getPos();
		if (level == null || pos == null) {
			return;
		}
		try {
			radar$resolveInsert();
			if (radar$insertMountM == null) {
				return;
			}
			BlockEntity be = level.getBlockEntity(pos);
			Object ours = radar$insertMountM.invoke(null, be, stack, simulate);
			if (ours instanceof ItemStack out && out.getCount() < stack.getCount()) {
				cir.setReturnValue(out);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static void radar$resolveInsert() {
		if (radar$insertResolved) {
			return;
		}
		radar$insertResolved = true;
		ClassLoader cl = radar$cl();
		try {
			radar$tryInsertM = Class.forName("com.yourname.radaraddon.bread.cannon.ContraptionRackAccess", true, cl)
					.getMethod("tryInsert", AbstractContraptionEntity.class, ItemStack.class, boolean.class);
		} catch (Throwable ignored) {
		}
		try {
			radar$insertMountM = Class.forName("com.yourname.radaraddon.bread.cannon.MountReload", true, cl)
					.getMethod("insertAtMount", BlockEntity.class, ItemStack.class, boolean.class);
		} catch (Throwable ignored) {
		}
		try {
			radar$scaleReloadM = Class.forName("com.yourname.radaraddon.cannon.CannonStackPenalty", true, cl)
					.getMethod("scaleReloadFromPoce", PitchOrientedContraptionEntity.class, int.class);
		} catch (Throwable ignored) {
		}
		try {
			radar$navalM = Class.forName("com.yourname.radaraddon.cannon.naval.NavalCannonIds", true, cl)
					.getMethod("isNavalContraption", MountedBigCannonContraption.class);
		} catch (Throwable ignored) {
		}
		try {
			radar$shipM = Class.forName("com.yourname.radaraddon.vs2.VS2ReflectionHelper", true, cl)
					.getMethod("getShipManagingPos", Level.class, BlockPos.class);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static int radar$scaleReload(PitchOrientedContraptionEntity poce, int ticks) {
		try {
			radar$resolveInsert();
			if (radar$scaleReloadM != null) {
				Object v = radar$scaleReloadM.invoke(null, poce, ticks);
				if (v instanceof Number n) {
					return n.intValue();
				}
			}
		} catch (Throwable ignored) {
		}
		return ticks;
	}

	@Unique
	private static boolean radar$isNaval(MountedBigCannonContraption cannon) {
		try {
			radar$resolveInsert();
			return radar$navalM != null && Boolean.TRUE.equals(radar$navalM.invoke(null, cannon));
		} catch (Throwable ignored) {
			return false;
		}
	}

	@Unique
	private static boolean radar$onShip(Level level, BlockPos pos) {
		try {
			radar$resolveInsert();
			return radar$shipM != null && radar$shipM.invoke(null, level, pos) != null;
		} catch (Throwable ignored) {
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
		return MixinCannonMountPointInsert.class.getClassLoader();
	}
}
