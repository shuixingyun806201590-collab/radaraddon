package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.FireBlock;
import com.yourname.radaraddon.fire.WeakFireNerf;
import com.yourname.radaraddon.munitions.AiCombatMass;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.CreateBigCannons;

import java.util.Random;

/**
 * 弱火：贴着实心块。着火期间按 {@link WeakFireNerf} 降 CBC 装甲/防爆；
 * 烧透（heat=1）后走 CBC 裂纹；打满后优先拆掉，少数才先焦化再拆。
 */
public class FireBlockEntity extends BlockEntity {

	private static final Random RANDOM = new Random();
	private static final float IDLE_HEAT = 0.006f;
	private static final float FEED_HEAT = 0.012f;
	private static final int CRACK_ADDED = 4;
	private static final int FORCE_CHAR_TICKS = 40;

	private static final Block SCORCHEDSTONE;
	private static final Block[] PRODUCTS;

	static {
		Block scorched = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("radaraddon", "scorchedstone"));
		Block scorched2 = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("radaraddon", "scorchedstone_2"));
		SCORCHEDSTONE = scorched != null ? scorched : Blocks.BLACKSTONE;
		PRODUCTS = new Block[]{
				Blocks.BLACKSTONE,
				Blocks.PACKED_MUD,
				SCORCHEDSTONE,
				scorched2 != null ? scorched2 : SCORCHEDSTONE
		};
	}

	private float heat = 0.2f;
	private BlockPos burnTargetPos = null;
	private BlockPos publishedPos = null;
	private boolean charred = false;
	private long lastFeedTick = Long.MIN_VALUE;
	private int cookTicks = 0;

	public FireBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.FIRE_ENTITY.get(), pos, state);
	}

	public void setBurnTarget(BlockPos target) {
		if (this.burnTargetPos != null && (target == null || !this.burnTargetPos.equals(target))) {
			if (this.level instanceof ServerLevel sl) {
				WeakFireNerf.clear(sl, this.burnTargetPos);
			}
			this.publishedPos = null;
		}
		this.burnTargetPos = target == null ? null : target.immutable();
		this.publishNerf();
	}

	/** 喷火持续命中加快「烧透」；同一 tick 只吃一次。 */
	public void feed(int ticks) {
		if (ticks <= 0) {
			return;
		}
		if (this.level != null) {
			long t = this.level.getGameTime();
			if (this.lastFeedTick == t) {
				return;
			}
			this.lastFeedTick = t;
		}
		this.heat = Math.min(1.0f, this.heat + ticks * FEED_HEAT);
		this.publishNerf();
		if (this.heat >= 1.0f && this.level instanceof ServerLevel sl && this.burnTargetPos != null) {
			this.crackFuel(sl, this.burnTargetPos, sl.getBlockState(this.burnTargetPos));
		}
		this.setChanged();
	}

	public static boolean isFuel(BlockState state) {
		if (state == null || state.isAir()) {
			return false;
		}
		Block b = state.getBlock();
		if (b == Blocks.BEDROCK || b == Blocks.BARRIER || b == Blocks.COMMAND_BLOCK
				|| b == Blocks.CHAIN_COMMAND_BLOCK || b == Blocks.REPEATING_COMMAND_BLOCK
				|| b == Blocks.STRUCTURE_BLOCK || b == Blocks.JIGSAW) {
			return false;
		}
		if (b.defaultDestroyTime() < 0.0F || b.getExplosionResistance() >= 1200.0F) {
			return false;
		}
		if (b == Blocks.FIRE || b == Blocks.SOUL_FIRE || b instanceof FireBlock) {
			return false;
		}
		if (RadarAddonMod.FIRE_BLOCK.isPresent() && state.is(RadarAddonMod.FIRE_BLOCK.get())) {
			return false;
		}
		return true;
	}

	public static boolean isScorchedProduct(BlockState state) {
		if (state == null) {
			return false;
		}
		Block b = state.getBlock();
		if (b == Blocks.BLACKSTONE || b == Blocks.PACKED_MUD || b == SCORCHEDSTONE) {
			return true;
		}
		var id = ForgeRegistries.BLOCKS.getKey(b);
		return id != null && (id.getPath().startsWith("scorched") || "packed_mud".equals(id.getPath()));
	}

	public static void tick(Level level, BlockPos pos, BlockState state, FireBlockEntity entity) {
		if (level.isClientSide || !(level instanceof ServerLevel sl)) {
			return;
		}

		BlockPos fuel = entity.resolveFuel(level, pos);
		if (sl.getGameTime() % 10 == 0) com.yourname.radaraddon.eo.OpticalObscurants.fire(sl, pos);
		if (fuel == null) {
			entity.extinguish(level, pos);
			return;
		}

		if (entity.shouldExtinguish(level, pos)) {
			entity.extinguish(level, pos);
			return;
		}

		entity.heat = Math.min(1.0f, entity.heat + IDLE_HEAT);
		entity.publishNerf();

		int stage = Math.min(3, (int) (entity.heat * 4.0f));
		if (state.hasProperty(FireBlock.STAGE) && state.getValue(FireBlock.STAGE) != stage) {
			level.setBlock(pos, state.setValue(FireBlock.STAGE, stage), 3);
		}

		AiCombatMass.onSustainedHeat(
				level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, null);

		if (entity.heat >= 1.0f) {
			entity.crackFuel(sl, fuel, level.getBlockState(fuel));
			entity.cookTicks++;
			if (entity.cookTicks >= FORCE_CHAR_TICKS) {
				entity.fallbackReplaceOrBreak(sl, fuel, level.getBlockState(fuel));
				entity.cookTicks = 0;
			}
		} else {
			entity.cookTicks = 0;
		}

		entity.setChanged();
	}

	private void crackFuel(ServerLevel sl, BlockPos fuel, BlockState fuelState) {
		if (!isFuel(fuelState)) {
			return;
		}
		int added = CRACK_ADDED;
		try {
			double toughness = rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler
					.getProperties(fuelState)
					.toughness(sl, fuelState, fuel, true);
			if (Double.isFinite(toughness) && toughness > 0.0) {
				added = Math.max(CRACK_ADDED, (int) Math.ceil(toughness));
			}
		} catch (Throwable ignored) {
			float hard = fuelState.getDestroySpeed(sl, fuel);
			if (hard > 0.0f) {
				added = Math.max(CRACK_ADDED, Math.round(hard));
			}
		}
		try {
			CreateBigCannons.BLOCK_DAMAGE.damageBlock(fuel, added, fuelState, sl, this::onArmorFail);
		} catch (Throwable ignored) {
			this.fallbackReplaceOrBreak(sl, fuel, fuelState);
		}
	}

	private void onArmorFail(Level lvl, BlockPos p) {
		this.fallbackReplaceOrBreak(lvl, p, lvl.getBlockState(p));
	}

	private void fallbackReplaceOrBreak(Level level, BlockPos pos, BlockState oldState) {
		if (!isFuel(oldState)) {
			return;
		}
		boolean alreadyChar = this.charred || isScorchedProduct(oldState);
		if (alreadyChar || RANDOM.nextFloat() < 0.82f) {
			if (level instanceof ServerLevel sl) {
				WeakFireNerf.clear(sl, pos);
			}
			level.removeBlock(pos, false);
			this.charred = false;
			this.heat = 0.35f;
			this.publishedPos = null;
			puff(level, pos);
			return;
		}
		Block product = PRODUCTS[RANDOM.nextInt(PRODUCTS.length)];
		level.setBlock(pos, product.defaultBlockState(), 3);
		this.charred = true;
		this.heat = 1.0f;
		this.publishNerf();
		puff(level, pos);
	}

	private void publishNerf() {
		if (!(this.level instanceof ServerLevel sl) || this.burnTargetPos == null) {
			return;
		}
		if (this.publishedPos != null && !this.publishedPos.equals(this.burnTargetPos)) {
			WeakFireNerf.clear(sl, this.publishedPos);
		}
		WeakFireNerf.publish(sl, this.burnTargetPos, this.heat);
		this.publishedPos = this.burnTargetPos;
	}

	private BlockPos resolveFuel(Level level, BlockPos firePos) {
		if (this.burnTargetPos != null && isFuel(level.getBlockState(this.burnTargetPos))
				&& isAdjacentOrSelf(firePos, this.burnTargetPos)) {
			if (isScorchedProduct(level.getBlockState(this.burnTargetPos))) {
				this.charred = true;
			}
			return this.burnTargetPos;
		}
		BlockPos found = findFuel(level, firePos);
		if (found == null) {
			return null;
		}
		this.setBurnTarget(found);
		this.charred = isScorchedProduct(level.getBlockState(found));
		if (this.heat < 0.2f) {
			this.heat = 0.2f;
		}
		return found;
	}

	private static BlockPos findFuel(Level level, BlockPos firePos) {
		BlockPos below = firePos.below();
		if (isFuel(level.getBlockState(below))) {
			return below;
		}
		for (Direction d : Direction.values()) {
			BlockPos p = firePos.relative(d);
			if (isFuel(level.getBlockState(p))) {
				return p;
			}
		}
		return null;
	}

	private static boolean isAdjacentOrSelf(BlockPos fire, BlockPos fuel) {
		return fire.equals(fuel) || fire.distManhattan(fuel) == 1;
	}

	private static void puff(Level level, BlockPos pos) {
		if (level instanceof ServerLevel sl) {
			sl.sendParticles(
					net.minecraft.core.particles.ParticleTypes.SMOKE,
					pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
					5, 0.4, 0.4, 0.4, 0.01);
		}
	}

	private boolean shouldExtinguish(Level level, BlockPos pos) {
		if (level.getFluidState(pos).is(Fluids.WATER) || level.getFluidState(pos.below()).is(Fluids.WATER)) {
			return true;
		}
		return level.isRainingAt(pos) && RANDOM.nextFloat() < 0.05f;
	}

	private void extinguish(Level level, BlockPos pos) {
		if (level instanceof ServerLevel sl) {
			if (this.burnTargetPos != null) {
				WeakFireNerf.clear(sl, this.burnTargetPos);
			}
			if (this.publishedPos != null) {
				WeakFireNerf.clear(sl, this.publishedPos);
			}
		}
		this.publishedPos = null;
		level.removeBlock(pos, false);
		if (level instanceof ServerLevel sl) {
			sl.sendParticles(
					net.minecraft.core.particles.ParticleTypes.SMOKE,
					pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
					8, 0.3, 0.3, 0.3, 0.01);
		}
	}

	@Override
	public void setRemoved() {
		if (this.level instanceof ServerLevel sl) {
			if (this.burnTargetPos != null) {
				WeakFireNerf.clear(sl, this.burnTargetPos);
			}
			if (this.publishedPos != null) {
				WeakFireNerf.clear(sl, this.publishedPos);
			}
		}
		super.setRemoved();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putFloat("heat", this.heat);
		tag.putBoolean("charred", this.charred);
		if (this.burnTargetPos != null) {
			tag.putLong("burn_target", this.burnTargetPos.asLong());
		}
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		if (tag.contains("heat")) {
			this.heat = tag.getFloat("heat");
		} else if (tag.contains("burn_progress") && tag.contains("burn_total")) {
			int total = Math.max(1, tag.getInt("burn_total"));
			this.heat = Math.min(1.0f, tag.getInt("burn_progress") / (float) total);
		}
		this.charred = tag.getBoolean("charred");
		if (tag.contains("burn_target")) {
			this.burnTargetPos = BlockPos.of(tag.getLong("burn_target"));
		}
	}
}
