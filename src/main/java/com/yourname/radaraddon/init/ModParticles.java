package com.yourname.radaraddon.init;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES = 
        DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, RadarAddonMod.MOD_ID);
    
    public static final RegistryObject<SimpleParticleType> MISSILE_TRAIL = 
        PARTICLE_TYPES.register("missile_trail", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> SHELL_TRAIL = 
        PARTICLE_TYPES.register("shell_trail", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> CLUSTER_BURST = 
        PARTICLE_TYPES.register("cluster_burst", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> EMP_BLAST = 
        PARTICLE_TYPES.register("emp_blast", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> EXPLOSION_LARGE = 
        PARTICLE_TYPES.register("explosion_large", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> EXPLOSION_SMALL = 
        PARTICLE_TYPES.register("explosion_small", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> ILLUMINATION_FLARE = 
        PARTICLE_TYPES.register("illumination_flare", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> FIRE_SMOKE = 
        PARTICLE_TYPES.register("fire_smoke", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> FIRE_SPARK = 
        PARTICLE_TYPES.register("fire_spark", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> ROTOR_DUST =
        PARTICLE_TYPES.register("rotor_dust", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> ROTOR_SAND =
        PARTICLE_TYPES.register("rotor_sand", () -> new SimpleParticleType(true));

    public static final RegistryObject<SimpleParticleType> WARIUM_SHOCK_RING =
        PARTICLE_TYPES.register("warium_shock_ring", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> WARIUM_FRAG =
        PARTICLE_TYPES.register("warium_frag", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> WARIUM_SMOKE_SHRAPNEL =
        PARTICLE_TYPES.register("warium_smoke_shrapnel", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> WARIUM_FIRE_EXPLOSION =
        PARTICLE_TYPES.register("warium_fire_explosion", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> WARIUM_FIRE_EXPLOSION_2 =
        PARTICLE_TYPES.register("warium_fire_explosion_2", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> WARIUM_FIRE_EXPLOSION_3 =
        PARTICLE_TYPES.register("warium_fire_explosion_3", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> WARIUM_LARGE_SMOKE =
        PARTICLE_TYPES.register("warium_large_smoke", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> WARIUM_LARGE_SMOKE_2 =
        PARTICLE_TYPES.register("warium_large_smoke_2", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> WARIUM_LARGE_SMOKE_3 =
        PARTICLE_TYPES.register("warium_large_smoke_3", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> SONIC_BOOM_VAPOR =
        PARTICLE_TYPES.register("sonic_boom_vapor", () -> new SimpleParticleType(true));
    /** OP-01 backface chips: cone of hot fragments behind a stopped hit. */
    public static final RegistryObject<SimpleParticleType> BACKFACE_CHIP =
        PARTICLE_TYPES.register("backface_chip", () -> new SimpleParticleType(true));
    /** VFX-HIT-1: streak (sparks, embers, chips, deflected tracer) and soft billboard (flash, glow, hot spot, fire, dust). */
    public static final RegistryObject<SimpleParticleType> HIT_SPARK =
        PARTICLE_TYPES.register("hit_spark", () -> new SimpleParticleType(true));
    public static final RegistryObject<SimpleParticleType> HIT_GLOW =
        PARTICLE_TYPES.register("hit_glow", () -> new SimpleParticleType(true));
    /** VFX-HIT-2: mark lying on a struck block face (scrape, dent, hole, chip, splinter; hot layer). */
    public static final RegistryObject<SimpleParticleType> HIT_DECAL =
        PARTICLE_TYPES.register("hit_decal", () -> new SimpleParticleType(true));
}
