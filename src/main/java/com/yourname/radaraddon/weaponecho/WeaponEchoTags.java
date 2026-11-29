package com.yourname.radaraddon.weaponecho;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.registries.ForgeRegistries;

public final class WeaponEchoTags {
    public static final TagKey<EntityType<?>> VISIBLE=TagKey.create(Registries.ENTITY_TYPE,new ResourceLocation("radaraddon","far_visible_weapons"));
    public static final TagKey<EntityType<?>> EXEMPT=TagKey.create(Registries.ENTITY_TYPE,new ResourceLocation("radaraddon","far_visible_exempt"));
    public static final TagKey<EntityType<?>> FALL_WHISTLE=TagKey.create(Registries.ENTITY_TYPE,new ResourceLocation("radaraddon","fall_whistle_bombs"));
    private WeaponEchoTags(){}
    public static boolean visible(Entity e){return e!=null && e.getType().is(VISIBLE) && !e.getType().is(EXEMPT);}
    public static boolean firstParty(EntityType<?> type){
        ResourceLocation id=ForgeRegistries.ENTITY_TYPES.getKey(type);
        return id!=null&&id.getNamespace().equals("radaraddon");
    }
    public static boolean covered(EntityType<?> type){return type.is(VISIBLE)||type.is(EXEMPT);}
}
