package com.yourname.radaraddon.munitions.kg;

import java.util.EnumMap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * ART-INT-1 registry entries (all new, appended): kg_bomb_rack (empty pylon, item), &lt;id&gt;_bomb (item + entity),
 * &lt;id&gt;_bomb_rack (loaded pylon, no item), &lt;id&gt;_bomb_bay + BE + &lt;id&gt;_bomb_compact entity for marks with a bay.
 */
public final class KgBombRegistry {
    private KgBombRegistry() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "radaraddon");
    public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");

    public static final RegistryObject<Block> RACK = BLOCKS.register("kg_bomb_rack", KgRackBlock::new);
    public static final RegistryObject<Item> RACK_ITEM = ITEMS.register("kg_bomb_rack", () -> new BlockItem(RACK.get(), new Item.Properties()));

    public static final EnumMap<KgBombType, RegistryObject<Item>> BOMBS = new EnumMap<>(KgBombType.class);
    public static final EnumMap<KgBombType, RegistryObject<Block>> LOADED = new EnumMap<>(KgBombType.class);
    public static final EnumMap<KgBombType, RegistryObject<EntityType<KgBombtansheEntity>>> ENTITIES = new EnumMap<>(KgBombType.class);
    public static final EnumMap<KgBombType, RegistryObject<EntityType<KgFireBombtansheEntity>>> FIRE_ENTITIES = new EnumMap<>(KgBombType.class);
    public static final EnumMap<KgBombType, RegistryObject<EntityType<KgClusterBombtansheEntity>>> CLUSTER_ENTITIES = new EnumMap<>(KgBombType.class);
    public static final EnumMap<KgBombType, RegistryObject<Block>> BAYS = new EnumMap<>(KgBombType.class);
    public static final EnumMap<KgBombType, RegistryObject<Item>> BAY_ITEMS = new EnumMap<>(KgBombType.class);
    public static final EnumMap<KgBombType, RegistryObject<EntityType<KgBombtansheEntity>>> COMPACT = new EnumMap<>(KgBombType.class);

    static {
        for (KgBombType t : KgBombType.values()) {
            String id = t.id + "_bomb";
            BOMBS.put(t, ITEMS.register(id, () -> new KgBombItem(t)));
            LOADED.put(t, BLOCKS.register(id + "_rack", () -> new KgLoadedRackBlock(t)));
            if (t.fire()) FIRE_ENTITIES.put(t, ENTITY_TYPES.register(id, () -> EntityType.Builder.<KgFireBombtansheEntity>of(KgFireBombtansheEntity::new, MobCategory.MISC)
                    .setShouldReceiveVelocityUpdates(true).setTrackingRange(512).setUpdateInterval(1).sized(.5f,.5f).build(id)));
            else if (t.cluster()) CLUSTER_ENTITIES.put(t, ENTITY_TYPES.register(id, () -> EntityType.Builder.<KgClusterBombtansheEntity>of(KgClusterBombtansheEntity::new, MobCategory.MISC)
                    .setShouldReceiveVelocityUpdates(true).setTrackingRange(512).setUpdateInterval(1).sized(.5f,.5f).build(id)));
            else ENTITIES.put(t, entity(id));
            if (t.bay) {
                RegistryObject<Block> bay = BLOCKS.register(id + "_bay", () -> new KgBayBlock(t));
                BAYS.put(t, bay);
                BAY_ITEMS.put(t, ITEMS.register(id + "_bay", () -> new BlockItem(bay.get(), new Item.Properties())));
                COMPACT.put(t, entity(id + "_compact"));
            }
        }
    }

    public static final RegistryObject<Block> BAY_PART = BLOCKS.register("kg_bomb_bay_part", KgBayPartBlock::new);

    /** Same tracking as the bread bombtanshe (range 512, interval 1, velocity updates). */
    private static RegistryObject<EntityType<KgBombtansheEntity>> entity(String id) {
        return ENTITY_TYPES.register(id, () -> EntityType.Builder.<KgBombtansheEntity>of(KgBombtansheEntity::new, MobCategory.MISC)
                .setShouldReceiveVelocityUpdates(true).setTrackingRange(512).setUpdateInterval(1).sized(0.5f, 0.5f).build(id));
    }

    public static final RegistryObject<BlockEntityType<KgBayBlockEntity>> BAY_BE = BES.register("kg110_bomb_bay",
            () -> BlockEntityType.Builder.of(KgBayBlockEntity::new, BAYS.values().stream().map(RegistryObject::get).toArray(Block[]::new)).build(null));

    public static KgBombType typeOf(EntityType<?> type) {
        for (KgBombType t : KgBombType.values()) {
            if (entityType(t) == type) return t;
            RegistryObject<EntityType<KgBombtansheEntity>> c = COMPACT.get(t);
            if (c != null && c.get() == type) return t;
        }
        return KgBombType.KG110;
    }

    public static boolean isCompact(EntityType<?> type) {
        for (RegistryObject<EntityType<KgBombtansheEntity>> c : COMPACT.values()) if (c.get() == type) return true;
        return false;
    }

    public static EntityType<? extends net.minecraft.world.entity.projectile.AbstractArrow> entityType(KgBombType t) {
        if (t.fire()) return FIRE_ENTITIES.get(t).get();
        if (t.cluster()) return CLUSTER_ENTITIES.get(t).get();
        return ENTITIES.get(t).get();
    }

    public static net.minecraft.world.entity.projectile.AbstractArrow create(KgBombType t, net.minecraft.world.level.Level level) {
        return entityType(t).create(level);
    }

    /** The existing bread items remain usable as 500-class ammunition on KG racks. */
    public static KgBombType itemType(Item item) {
        if (item instanceof KgBombItem kg) return kg.type;
        if (item == com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems.FIRE_BOMBITEM.get()) return KgBombType.FIRE500;
        if (item == com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems.CLUSTERBOMBITEM.get()) return KgBombType.CLUSTER500;
        return null;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITY_TYPES.register(bus);
        BES.register(bus);
    }
}
