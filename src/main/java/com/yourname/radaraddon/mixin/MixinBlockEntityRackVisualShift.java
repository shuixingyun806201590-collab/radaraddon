package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.aam.RackVisualShift;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 挂架视觉平移：NBT 进缓存；换块后从 SavedData 写回。独立顶层类。
 */
@Mixin(BlockEntity.class)
public abstract class MixinBlockEntityRackVisualShift {

	@Inject(method = {"load", "m_142466_"}, at = @At("TAIL"), remap = false, require = 0)
	private void radar$rackShiftLoad(CompoundTag tag, CallbackInfo ci) {
		RackVisualShift.afterNbt((BlockEntity) (Object) this);
	}

	@Inject(method = {"setLevel", "m_142339_"}, at = @At("TAIL"), remap = false, require = 0)
	private void radar$rackShiftLevel(Level level, CallbackInfo ci) {
		RackVisualShift.afterLevel((BlockEntity) (Object) this);
	}

	@Inject(method = {"getUpdateTag", "m_5995_"}, at = @At("RETURN"), remap = false, require = 0)
	private void radar$rackShiftTag(CallbackInfoReturnable<CompoundTag> cir) {
		BlockEntity self = (BlockEntity) (Object) this;
		if (!RackVisualShift.isTunable(self.getBlockState())) {
			return;
		}
		CompoundTag tag = cir.getReturnValue();
		if (tag == null) {
			return;
		}
		int packed = RackVisualShift.readForge(self);
		if (packed == 0) {
			return;
		}
		CompoundTag forge = tag.contains("ForgeData") ? tag.getCompound("ForgeData") : new CompoundTag();
		forge.putByte(RackVisualShift.NBT_X, (byte) RackVisualShift.unpackX(packed));
		forge.putByte(RackVisualShift.NBT_Y, (byte) RackVisualShift.unpackY(packed));
		forge.putByte(RackVisualShift.NBT_Z, (byte) RackVisualShift.unpackZ(packed));
		tag.put("ForgeData", forge);
	}
}
