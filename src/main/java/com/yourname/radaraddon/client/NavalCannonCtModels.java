package com.yourname.radaraddon.client;

import com.simibubi.create.foundation.block.connected.CTModel;
import com.simibubi.create.foundation.block.connected.CTSpriteShiftEntry;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import rbasamoyai.createbigcannons.cannons.big_cannons.BuiltUpCannonCTBehavior;
import rbasamoyai.createbigcannons.connected_textures.CBCCTSpriteShifter;
import rbasamoyai.createbigcannons.index.CBCCTTypes;

/**
 * CBC sprite shifts + vanilla {@link CTModel} / {@link BuiltUpCannonCTBehavior}.
 * Call {@link #ensure()} during client setup so Flywheel stitches the connected sheet.
 * Screw breech is not wrapped ({@code texturesCanConnect=false}).
 */
public final class NavalCannonCtModels {

	private static CTSpriteShiftEntry barrel;
	private static CTSpriteShiftEntry builtUpBarrel;
	private static CTSpriteShiftEntry builtUpChamber;

	public static void ensure() {
		if (barrel != null) {
			return;
		}
		barrel = shift("block/naval_cannon/barrel_side", 1);
		builtUpBarrel = shift("block/naval_cannon/built_up_barrel_side", 1);
		builtUpChamber = shift("block/naval_cannon/built_up_chamber_side", 2);
	}

	public static BakedModel wrap(Block block, BakedModel inner) {
		ensure();
		if (inner instanceof CTModel) {
			return inner;
		}
		CTSpriteShiftEntry shift = barrel;
		if (block == RadarAddonMod.NAVAL_BUILT_UP_CHAMBER_BLOCK.get()) {
			shift = builtUpChamber;
		} else if (block == RadarAddonMod.NAVAL_BUILT_UP_BARREL_BLOCK.get()) {
			shift = builtUpBarrel;
		}
		return new CTModel(inner, new BuiltUpCannonCTBehavior(shift));
	}

	private static CTSpriteShiftEntry shift(String path, int scale) {
		ResourceLocation side = new ResourceLocation(RadarAddonMod.MOD_ID, path);
		ResourceLocation connected = new ResourceLocation(RadarAddonMod.MOD_ID, path + "_connected");
		return CBCCTSpriteShifter.getCT(CBCCTTypes.CANNON, scale, side, connected);
	}

	private NavalCannonCtModels() {
	}
}
