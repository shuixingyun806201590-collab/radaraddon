package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.lang.ref.WeakReference;

/**
 * 转台上的 CBC 炮座结构控制器。炸膛时只拆这门炮，不拆一级转台。
 */
public final class OrdinanceTelCbcControl implements ControlPitchContraption {

	/** Weak: value of a WeakHashMap keyed by this entity (OrdinanceTelNestOps.CBC); a strong link would pin dead mounts. */
	private WeakReference<PitchOrientedContraptionEntity> poce = new WeakReference<>(null);
	private final BlockPos dummyPos;

	public OrdinanceTelCbcControl(BlockPos dummyPos) {
		this.dummyPos = dummyPos == null ? BlockPos.ZERO : dummyPos.immutable();
	}

	public void bind(PitchOrientedContraptionEntity entity) {
		if (poce.get() != entity) {
			this.poce = new WeakReference<>(entity);
		}
	}

	@Override
	public boolean isAttachedTo(AbstractContraptionEntity entity) {
		return entity != null && poce.get() == entity;
	}

	@Override
	public void attach(PitchOrientedContraptionEntity contraption) {
		bind(contraption);
	}

	@Override
	public void onStall() {
	}

	@Override
	public void disassemble() {
		PitchOrientedContraptionEntity ent = poce.get();
		poce = new WeakReference<>(null);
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
