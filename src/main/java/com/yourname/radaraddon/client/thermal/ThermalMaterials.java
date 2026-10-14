package com.yourname.radaraddon.client.thermal;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.registries.ForgeRegistries;

/** Display temperatures only; acquisition remains the server's independent optical observation. */
public final class ThermalMaterials {
    private ThermalMaterials(){}
    public static int entity(Entity e) {
        if(e.isInvisible())return 0;
        if(e.isOnFire())return 250;
        if(e instanceof LivingEntity)return e.isAlive()?223:125;
        if(e instanceof Projectile)return 0;
        if(e instanceof Boat||e instanceof AbstractMinecart)return 152;
        return e.isAttackable()?166:0;
    }
    public static int block(BlockState s,boolean ship) {
        if(s.isAir())return 0;
        if(s.is(Blocks.FIRE)||s.is(Blocks.SOUL_FIRE)||s.is(Blocks.LAVA)||s.is(Blocks.MAGMA_BLOCK))return 250;
        if(s.hasProperty(BlockStateProperties.LIT)&&s.getValue(BlockStateProperties.LIT))return 242;
        // Cold ships still have surface contrast. Never replace a hull with its broadphase box.
        var key=ForgeRegistries.BLOCKS.getKey(s.getBlock());
        String name=key==null?"":key.getPath();
        // Engine rooms, stacks and propulsion read as hot spots, so a hull is not one flat grey slab.
        if(ship&&isPowerplant(name))return 218;
        return ship?142:0;
    }
    static boolean isPowerplant(String name){
        for(String part:POWERPLANT)if(name.contains(part))return true;
        return false;
    }
    private static final String[] POWERPLANT={"engine","motor","turbine","exhaust","thruster","jet","propeller","rotor",
            "boiler","burner","furnace","smokestack","funnel","chimney","generator","reactor","helm"};
}
