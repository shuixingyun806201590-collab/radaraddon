package com.yourname.radaraddon.tankgun;

import com.simibubi.create.AllShapes;
import com.simibubi.create.foundation.utility.VoxelShaper;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonTubeBlock;
import rbasamoyai.createbigcannons.crafting.casting.CannonCastShape;

/**
 * TKG-1 tank gun barrel: a CBC tube of material {@link TankGunMaterial} in outer forms ({@link #SECTION}: tapering
 * root, thermal sleeve, fume evacuator, muzzle - M256 style, PL-032 9.1), all joining each other. Models are CBC: Modern Warfare's
 * medium-cannon barrel (8 px), recoil barrel (10 px) and flanged barrel (user 11-24: build on CBC / cbcms models);
 * the outline follows each form (card 3.1: collision = the model's outer size). Sneak + empty hand on a placed barrel
 * (not assembled) cycles the form. Model drawn along +y, turned by FACING as CBC's tubes. Its own block entity type
 * (CBC's tube type lists only CBC's blocks). Top-level class.
 */
public class TankGunBarrelBlock extends BigCannonTubeBlock {
	public static final EnumProperty<TankGunSection> SECTION = EnumProperty.create("section", TankGunSection.class);
	private static final VoxelShaper THIN = new AllShapes.Builder(Block.box(4, 0, 4, 12, 16, 12)).forDirectional();
	private static final VoxelShaper FAT = new AllShapes.Builder(Block.box(3, 0, 3, 13, 16, 13)).forDirectional();

	public TankGunBarrelBlock(BlockBehaviour.Properties properties) {
		super(properties, TankGunMaterial.get(), () -> CannonCastShape.MEDIUM, Block.box(4, 0, 4, 12, 16, 12));
		this.registerDefaultState(this.defaultBlockState().setValue(SECTION, TankGunSection.SLEEVE));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(SECTION);
	}

	private static VoxelShape outline(BlockState state) {
		VoxelShaper s = state.getValue(SECTION) == TankGunSection.EVACUATOR || state.getValue(SECTION) == TankGunSection.ROOT ? FAT : THIN;
		return s.get(state.getValue(BlockStateProperties.FACING));
	}

	@SuppressWarnings("deprecation")
	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return outline(state);
	}

	@SuppressWarnings("deprecation")
	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return outline(state);
	}

	@SuppressWarnings("deprecation")
	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty()) {
			if (!level.isClientSide()) {
				TankGunSection next = state.getValue(SECTION).next();
				level.setBlock(pos, state.setValue(SECTION, next), 3);
				player.displayClientMessage(Component.translatable("message.radaraddon.tank_gun.section." + next.getSerializedName()), true);
			}
			return InteractionResult.sidedSuccess(level.isClientSide());
		}
		return super.use(state, level, pos, player, hand, hit);
	}

	@Override
	public BlockEntityType<? extends BigCannonBlockEntity> getBlockEntityType() {
		return RadarAddonMod.TANK_GUN_BARREL_BE.get();
	}
}
