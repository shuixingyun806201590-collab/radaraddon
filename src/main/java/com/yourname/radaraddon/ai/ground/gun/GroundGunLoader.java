package com.yourname.radaraddon.ai.ground.gun;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.BlockItem;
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
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedProjectileBlock;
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
	/** GV-21 (user 11-13 "打墙压制"): HE for persons and the cover they hide behind, with CBC's impact fuze in the shell's block-entity tag. */
	public static final ResourceLocation HE_SHELL = new ResourceLocation("createbigcannons", "he_shell");
	public static final ResourceLocation IMPACT_FUZE = new ResourceLocation("createbigcannons", "impact_fuze");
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
		return insert(cannon, poce, cartridge, false);
	}

	/** GV-21: {@code he} = a fuzed HE shell instead of the AP shot (falls back to AP if CBC's HE shell or impact fuze is missing). */
	public static boolean insert(@Nullable MountedBigCannonContraption cannon, @Nullable PitchOrientedContraptionEntity poce,
			boolean cartridge, boolean he) {
		if (cannon == null || poce == null || !poce.isAlive()) {
			return false;
		}
		ItemStack stack = cartridge ? BigCartridgeBlockItem.getWithPower(CARTRIDGE_POWER) : he ? heShell() : shot();
		if (!cartridge && he && stack.isEmpty()) stack = shot();
		if (stack.isEmpty()) {
			return false;
		}
		return insertStack(cannon, poce, stack, false) != stack;
	}

	/**
	 * CREW-P3: one given round / cartridge through the QF breech. bigCannonInsert returns the very same stack when it refuses;
	 * anything else (the rest, or the spent cartridge it pulled out to make room) means the round went in - the AI drops that,
	 * the crew port keeps it (real ammo).
	 */
	public static ItemStack insertStack(@Nullable MountedBigCannonContraption cannon, @Nullable PitchOrientedContraptionEntity poce, ItemStack stack,
			boolean simulate) {
		if (cannon == null || poce == null || !poce.isAlive() || stack == null || stack.isEmpty()) {
			return stack;
		}
		return CannonMountPoint.bigCannonInsert(stack, simulate, cannon, poce);
	}

	/** An old failed launch can leave one projectile far down an otherwise empty tube.
	 * Never clear a charged, open, manually loaded or ambiguous assembly. */
	static boolean clearStuckRound(MountedBigCannonContraption cannon, PitchOrientedContraptionEntity poce) {
		if (!poce.isAlive() || bore(cannon) != GroundTurretPort.BORE_EMPTY) return false;
		BlockPos start = cannon.getStartPos();
		Direction push = cannon.initialOrientation();
		BlockPos stuck = null;
		for (int i = 2; i < 64; i++) {
			BlockPos pos = start.relative(push, i);
			StructureBlockInfo info = contained(cannon, pos);
			if (info == null) break;
			if (info.state().isAir()) continue;
			if (stuck != null || !(info.state().getBlock() instanceof ProjectileBlock)) return false;
			stuck = pos;
		}
		if (stuck == null || !(cannon.presentBlockEntities.get(stuck) instanceof IBigCannonBlockEntity be)) return false;
		Object raw = be.cannonBehavior();
		if (!(raw instanceof BigCannonBehavior behavior)) return false;
		behavior.removeBlock();
		rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock.writeAndSyncMultipleBlockData(
				java.util.Set.of(stuck), poce, cannon);
		return true;
	}

	/** A CBC HE shell with an impact fuze (BlockEntityTag.Fuze, as CBC's FuzedProjectileBlockItem reads it); empty if either is missing. */
	private static ItemStack heShell() {
		Item shell = ForgeRegistries.ITEMS.getValue(HE_SHELL), fuze = ForgeRegistries.ITEMS.getValue(IMPACT_FUZE);
		if (shell == null || fuze == null || shell == net.minecraft.world.item.Items.AIR || fuze == net.minecraft.world.item.Items.AIR) return ItemStack.EMPTY;
		if (!(shell instanceof BlockItem item) || !(item.getBlock() instanceof FuzedProjectileBlock<?, ?> block)) return ItemStack.EMPTY;
		ItemStack stack = new ItemStack(shell);
		// CBC reconstructs the block with BlockEntity.loadStatic. A tag without the type id only works in the tooltip.
		CompoundTag data = new CompoundTag();
		data.put("Fuze", new ItemStack(fuze).save(new CompoundTag()));
		BlockItem.setBlockEntityData(stack, block.getBlockEntityType(), data);
		return stack;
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
