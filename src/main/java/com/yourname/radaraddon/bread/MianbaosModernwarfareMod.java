package com.yourname.radaraddon.bread;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.util.thread.SidedThreadGroups;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMenus;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Bread munitions + racks hosted inside radaraddon (verbatim port).
 * Not a separate @Mod — registries are attached from RadarAddonMod.
 */
public class MianbaosModernwarfareMod {
	public static final Logger LOGGER = LogManager.getLogger("radaraddon-bread");
	public static final String MODID = "radaraddon";

	private static boolean hooked;

	public static void hook(IEventBus modBus) {
		if (hooked) {
			return;
		}
		hooked = true;
		// BREAD-B1: the generated shape-only blocks go into the same bread registers, before they are hooked up
		com.yourname.radaraddon.bread.init.BreadStaticBlocks.init();
		com.yourname.radaraddon.bread.init.BreadPanels.init();
		MianbaosModernwarfareModSounds.REGISTRY.register(modBus);
		MianbaosModernwarfareModBlocks.REGISTRY.register(modBus);
		MianbaosModernwarfareModBlockEntities.REGISTRY.register(modBus);
		MianbaosModernwarfareModItems.REGISTRY.register(modBus);
		MianbaosModernwarfareModEntities.REGISTRY.register(modBus);
		MianbaosModernwarfareModParticleTypes.REGISTRY.register(modBus);
		MianbaosModernwarfareModMobEffects.REGISTRY.register(modBus);
		MianbaosModernwarfareModMenus.REGISTRY.register(modBus);
		MinecraftForge.EVENT_BUS.register(new MianbaosModernwarfareMod());
	}

	// BREAD-B2A: "3" adds the RPG reload message (id 6) after the existing six; both sides must run the same jar.
	// 4: all HMG models reload fresh 150-round boxes; packet ids unchanged.
	// 5: exact moving HMG seat identity and mounted inventory opening data.
	private static final String PROTOCOL_VERSION = "5";
	public static String protocol() { return PROTOCOL_VERSION; }
	public static final SimpleChannel PACKET_HANDLER = NetworkRegistry.newSimpleChannel(
			new ResourceLocation(MODID, "bread_mw"),
			() -> PROTOCOL_VERSION,
			PROTOCOL_VERSION::equals,
			PROTOCOL_VERSION::equals);
	private static int messageID = 0;

	public static <T> void addNetworkMessage(
			Class<T> messageType,
			BiConsumer<T, FriendlyByteBuf> encoder,
			Function<FriendlyByteBuf, T> decoder,
			BiConsumer<T, Supplier<NetworkEvent.Context>> messageConsumer) {
		PACKET_HANDLER.registerMessage(messageID++, messageType, encoder, decoder, messageConsumer);
	}

	private static final Collection<AbstractMap.SimpleEntry<Runnable, Integer>> workQueue = new ConcurrentLinkedQueue<>();

	public static void queueServerWork(int tick, Runnable action) {
		if (Thread.currentThread().getThreadGroup() == SidedThreadGroups.SERVER) {
			workQueue.add(new AbstractMap.SimpleEntry<>(action, tick));
		}
	}

	/** 服务器停止时清空：队列里的任务捕获了旧存档的 ServerLevel，不能带进下一个单人世界。 */
	public static void clearServerWork() {
		workQueue.clear();
	}

	@SubscribeEvent
	public void tick(TickEvent.ServerTickEvent event) {
		if (event.phase == TickEvent.Phase.END) {
			List<AbstractMap.SimpleEntry<Runnable, Integer>> actions = new ArrayList<>();
			workQueue.forEach(work -> {
				work.setValue(work.getValue() - 1);
				if (work.getValue() == 0) {
					actions.add(work);
				}
			});
			actions.forEach(e -> e.getKey().run());
			workQueue.removeAll(actions);
		}
	}
}
