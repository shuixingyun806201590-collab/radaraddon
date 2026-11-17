package com.yourname.radaraddon.vehicle.tree;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * TC-1 碾树：只新增一个实体类型 {@code radaraddon:falling_tree}（一棵倒下的树 = 一个实体，带整棵树的方块快照）。不改已有 ID；
 * 实体存档键见 {@link FallingTreeEntity}；不加网络包（快照随实体生成包一次发完，落地走实体同步数据）。顶层类。
 */
public final class TreeFallRegistry {
	public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "radaraddon");
	/** 不动的实体（位置 = 支点），只在落地时同步一次数据：更新间隔放长；树高几十格，追踪距离放远。 */
	public static final RegistryObject<EntityType<FallingTreeEntity>> FALLING_TREE = ENTITIES.register("falling_tree",
			() -> EntityType.Builder.<FallingTreeEntity>of(FallingTreeEntity::new, MobCategory.MISC).sized(0.5F, 0.5F).fireImmune()
					.clientTrackingRange(12).updateInterval(20).build("radaraddon:falling_tree"));

	private TreeFallRegistry() {}

	public static void register(IEventBus bus) {
		ENTITIES.register(bus);
	}
}
