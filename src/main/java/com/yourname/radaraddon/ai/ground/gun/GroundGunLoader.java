package com.yourname.radaraddon.ai.ground.gun;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.CannonMountPoint;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlockItem;

/**
 * GV-3 virtual magazine → real CBC loading. The AI tank's gun is a steel quick-firing big cannon; rounds go in through
 * CBC's own automatic loading entry {@link CannonMountPoint#bigCannonInsert} (what a mechanical arm uses on an assembled
 * mount): an AP shot first, then a full big cartridge (power 4 = 8 blocks/tick), each followed by CBC's loading cooldown.
 * The spent cartridge CBC hands back when the next shot goes in is dropped (the magazine is virtual). Top-level class.
 */
public final class GroundGunLoader {
	public static final ResourceLocation SHOT = new ResourceLocation("createbigcannons", "ap_shot");
	public static final int CARTRIDGE_POWER = 4;

	private GroundGunLoader() {}

	/** {@link GroundTurretPort} bore state of the mounted gun. */
	public static int bore(@Nullable MountedBigCannonContraption cannon) {
		if (cannon == null || cannon.presentBlockEntities == null || cannon.getStartPos() == null) {
			return GroundTurretPort.BORE_UNKNOWN;
		}
		Direction push = cannon.initialOrientation();
		BlockPos start = cannon.getStartPos();
		if (push == null) {
			return GroundTurretPort.BORE_UNKNOWN;
		}
		Object breech = cannon.presentBlockEntities.get(start.relative(push.getOpposite()));
		if (!(breech instanceof QuickfiringBreechBlockEntity qf) || qf.isOpen()) {
			return GroundTurretPort.BORE_UNKNOWN;
		}
		StructureBlockInfo first = contained(cannon, start);
		StructureBlockInfo second = contained(cannon, start.relative(push));
		if (first == null || second == null) {
			return GroundTurretPort.BORE_UNKNOWN;
		}
		Block a = first.state().getBlock(), b = second.state().getBlock();
		boolean spent = a instanceof BigCartridgeBlock && BigCartridgeBlock.getPowerFromData(first) <= 0.0F;
		if ((first.state().isAir() || spent) && second.state().isAir()) {
			return GroundTurretPort.BORE_EMPTY;
		}
		if (a instanceof ProjectileBlock && second.state().isAir()) {
			return GroundTurretPort.BORE_SHOT;
		}
		if (a instanceof BigCartridgeBlock && !spent && b instanceof ProjectileBlock) {
			return GroundTurretPort.BORE_READY;
		}
		return GroundTurretPort.BORE_UNKNOWN;
	}

	/** One AP shot or one full cartridge through the QF breech; false = CBC did not take it now (cooldown, wrong order). */
	public static boolean insert(@Nullable MountedBigCannonContraption cannon, @Nullable PitchOrientedContraptionEntity poce,
			boolean cartridge) {
		if (cannon == null || poce == null || !poce.isAlive()) {
			return false;
		}
		ItemStack stack = cartridge ? BigCartridgeBlockItem.getWithPower(CARTRIDGE_POWER) : shot();
		if (stack.isEmpty()) {
			return false;
		}
		// bigCannonInsert returns the very same stack when it refuses; anything else (the rest, or the spent cartridge it
		// pulled out to make room) means the round went in.
		ItemStack left = CannonMountPoint.bigCannonInsert(stack, false, cannon, poce);
		return left != stack;
	}

	private static ItemStack shot() {
		Item item = ForgeRegistries.ITEMS.getValue(SHOT);
		return item == null ? ItemStack.EMPTY : new ItemStack(item);
	}

	@Nullable
	private static StructureBlockInfo contained(MountedBigCannonContraption cannon, BlockPos pos) {
		Object be = cannon.presentBlockEntities.get(pos);
		if (!(be instanceof IBigCannonBlockEntity cbe)) {
			return null;
		}
		Object raw = cbe.cannonBehavior();
		return raw instanceof BigCannonBehavior behavior ? behavior.block() : null;
	}
}
