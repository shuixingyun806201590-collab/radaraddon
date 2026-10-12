package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * 转台上的 CBC 炮座结构控制器。炸膛时只拆这门炮，不拆一级转台。
 */
public final class OrdinanceTelCbcControl implements ControlPitchContraption {

	private PitchOrientedContraptionEntity poce;
	private final BlockPos dummyPos;

	public OrdinanceTelCbcControl(BlockPos dummyPos) {
		this.dummyPos = dummyPos == null ? BlockPos.ZERO : dummyPos.immutable();
	}

	public void bind(PitchOrientedContraptionEntity entity) {
		this.poce = entity;
	}

	@Override
	public boolean isAttachedTo(AbstractContraptionEntity entity) {
		return poce == entity;
	}

	@Override
	public void attach(PitchOrientedContraptionEntity contraption) {
		this.poce = contraption;
	}

	@Override
	public void onStall() {
	}

	@Override
	public void disassemble() {
		PitchOrientedContraptionEntity ent = poce;
		poce = null;
		if (ent != null && ent.isAlive()) {
			ent.disassemble();
		}
	}

	@Override
	public BlockPos getDismountPositionForContraption(PitchOrientedContraptionEntity entity) {
		return dummyPos;
	}

	@Override
	public BlockState getControllerState() {
		return Blocks.AIR.defaultBlockState();
	}

	@Override
	@Nullable
	public ResourceLocation getTypeId() {
		return new ResourceLocation("radaraddon", "ordinance_tel_cbc");
	}
}
