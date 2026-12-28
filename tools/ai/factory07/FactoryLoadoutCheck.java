package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.company.tech.HeavyRecipes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Exercise the real factory key, aircraft variant and primary ammunition selection without a world. */
public final class FactoryLoadoutCheck {
    private static void verify(String recipe, String key, int variant, String ammo) {
        String model=HeavyRecipes.unitKey(recipe);
        int kind=HeliRoster.kind(model);
        var rack=new HeliRack(BlockPos.ZERO,kind,Direction.NORTH,1);
        if (!key.equals(model) || kind!=variant || rack.capacity!=1 || !ammo.equals(rack.item()))
            throw new AssertionError(recipe+" mapped to "+model+" / "+kind+" / "+rack.item());
    }
    public static void main(String[] args) {
        verify("unit_rseji_tv","rseji-tv",HeliPlanner.KIND_TV,"radaraddon:spike_nlos");
        verify("unit_rseji_kh38","rseji-kh38",HeliPlanner.KIND_KH,"radaraddon:kh38mt");
        System.out.println("PASS distinct Spike and KH-38MT factory keys, roster variants and primary rack ammunition");
    }
}
