package com.yourname.radaraddon.client.ctab;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ctab.CreativeSubTab;
import com.mojang.brigadier.Command;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * CTAB-1: adds the sub-category picker (yellow file papers tucked under the left edge of the creative screen,
 * card §3.4 r7). Sheets stick out at most {@code leftPos - 4} (MC keeps the scaled screen at least 320x240, so
 * there are always >= 58 px).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CreativeSubTabClientEvents {

	private static boolean warnedSelect;
	private static boolean warnedOutside;
	private static int swallowedButton = -1;

	private CreativeSubTabClientEvents() {}

	@SubscribeEvent
	public static void onInit(ScreenEvent.Init.Post event) {
		if (!(event.getScreen() instanceof CreativeModeInventoryScreen screen)) {
			return;
		}
		swallowedButton = -1; // code review r1 L1: a press swallowed on an earlier screen must not eat this one's release
		CreativeSubTabPapers d = new CreativeSubTabPapers(screen.getGuiLeft(), screen.getGuiTop());
		event.addListener(d);
		CreativeSubTabState.setDropdown(d);
		if (!warnedSelect && !CreativeSubTabState.selectHookSeen()) {
			warnedSelect = true;
			RadarAddonMod.LOGGER.warn("[CTAB1] selectTab hook missing, sub-tabs disabled");
		}
		if (!warnedOutside && CreativeSubTabState.outsideHookMissing()) {
			warnedOutside = true;
			RadarAddonMod.LOGGER.warn("[CTAB1] hasClickedOutside hook missing, clicking a sub-tab with an item held drops it");
		}
	}

	/**
	 * A press on the shown picker belongs to the picker, and so does its release. Left presses go on to the picker
	 * widget; right / middle presses are swallowed (the picker only reacts to the left button). The matching release
	 * is always swallowed: otherwise the container treats it as a click on empty space with an item held and drops it
	 * (seen in the container test). Releases of drags that started on a slot are left alone.
	 */
	@SubscribeEvent
	public static void onMousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
		CreativeSubTabPapers d = CreativeSubTabState.dropdown();
		boolean over = event.getScreen() instanceof CreativeModeInventoryScreen
				&& CreativeSubTabState.overVisibleButton(event.getMouseX(), event.getMouseY());
		if (d != null && d.expanded() && !over) {
			d.collapse(); // a click anywhere else closes the list and still does what it normally does
		}
		if (over) {
			swallowedButton = event.getButton();
			if (event.getButton() != 0) {
				event.setCanceled(true);
			}
		}
	}

	@SubscribeEvent
	public static void onMouseReleased(ScreenEvent.MouseButtonReleased.Pre event) {
		if (event.getButton() == swallowedButton) {
			swallowedButton = -1;
			if (event.getScreen() instanceof CreativeModeInventoryScreen screen) {
				screen.setDragging(false);
				event.setCanceled(true);
			}
		}
	}

	/** The papers are drawn here, before the inventory panel, so the panel covers their tucked-in part. */
	@SubscribeEvent
	public static void onBackground(ScreenEvent.BackgroundRendered event) {
		if (!(event.getScreen() instanceof CreativeModeInventoryScreen)) {
			return;
		}
		CreativeSubTabPapers d = CreativeSubTabState.dropdown();
		if (d == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		var w = mc.getWindow();
		int mx = (int) (mc.mouseHandler.xpos() * w.getGuiScaledWidth() / w.getScreenWidth());
		int my = (int) (mc.mouseHandler.ypos() * w.getGuiScaledHeight() / w.getScreenHeight());
		d.drawBehind(event.getGuiGraphics(), mx, my);
	}

	@SubscribeEvent
	public static void onClosing(ScreenEvent.Closing event) {
		if (event.getScreen() instanceof CreativeModeInventoryScreen) {
			swallowedButton = -1;
			CreativeSubTabState.clearButtons();
		}
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		CreativeSubTabState.reset();
	}

	/**
	 * {@code /radar_ctab dump}: writes every registered radaraddon item path to {@code ctab1-registry-items.txt} in the
	 * game directory (reference list for tools/ai/test_ctab1.py) and prints the per-category counts. Client only.
	 */
	@SubscribeEvent
	public static void onClientCommands(RegisterClientCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_ctab").then(Commands.literal("dump").executes(ctx -> {
			List<String> paths = new ArrayList<>();
			Map<CreativeSubTab, Integer> n = new EnumMap<>(CreativeSubTab.class);
			for (Item item : ForgeRegistries.ITEMS) {
				ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
				if (id != null && RadarAddonMod.MOD_ID.equals(id.getNamespace())) {
					paths.add(id.getPath());
					n.merge(com.yourname.radaraddon.ctab.CreativeSubTabRules.classify(id.getPath(),
							com.yourname.radaraddon.bread.deco.BreadDecoBlocks.isDeco(id.getPath())), 1, Integer::sum);
				}
			}
			Path out = Minecraft.getInstance().gameDirectory.toPath().resolve("ctab1-registry-items.txt");
			try {
				Files.write(out, paths, StandardCharsets.UTF_8);
			} catch (java.io.IOException e) {
				ctx.getSource().sendFailure(Component.literal("[CTAB1] write failed: " + e.getMessage()));
				return 0;
			}
			String line = "[CTAB1] items=" + paths.size() + " " + n + " -> " + out.getFileName();
			RadarAddonMod.LOGGER.info(line);
			ctx.getSource().sendSuccess(() -> Component.literal(line), false);
			return Command.SINGLE_SUCCESS;
		})));
	}
}
