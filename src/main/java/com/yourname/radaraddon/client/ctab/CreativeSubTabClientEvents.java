package com.yourname.radaraddon.client.ctab;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ctab.CreativeSubTab;
import com.mojang.brigadier.Command;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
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
 * CTAB-1: adds the sub-category picker (one collapsible text list) left of the creative screen (card §3.4).
 * Its right edge sits 2 px left of {@code leftPos}; width shrinks to the room left of the GUI (MC keeps the scaled
 * screen at least 320x240, so there are always >= 58 px), dropping the counts when it must.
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
		int right = screen.getGuiLeft() - 2;
		CreativeSubTabDropdown d = new CreativeSubTabDropdown(right, screen.getGuiTop() + 4, right - 2);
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
		CreativeSubTabDropdown d = CreativeSubTabState.dropdown();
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

	/** Grid "re-scan" after a category switch: a green bar sweeps down the item grid, unscanned rows stay dimmed. */
	static final float SCAN_MS = 350F;

	@SubscribeEvent
	public static void onRenderPost(ScreenEvent.Render.Post event) {
		if (!(event.getScreen() instanceof CreativeModeInventoryScreen screen) || !CreativeSubTabState.buttonsVisible()) {
			return;
		}
		float t = (System.currentTimeMillis() - CreativeSubTabState.switchedAt()) / SCAN_MS;
		if (t < 0F || t >= 1F) {
			return;
		}
		float e = 1F - (1F - t) * (1F - t);
		// item grid of the creative screen: 9 x 5 slots of 18 px from (9, 18)
		int gx = screen.getGuiLeft() + 8, gy = screen.getGuiTop() + 17, gw = 9 * 18, gh = 5 * 18;
		int bar = gy + Math.round(gh * e);
		GuiGraphics g = event.getGuiGraphics();
		g.pose().pushPose();
		g.pose().translate(0, 0, 400); // above the item icons
		int fade = (int) (0x30 * (1F - t));
		if (bar > gy) g.fillGradient(gx, Math.max(gy, bar - 24), gx + gw, bar, 0x003CFF6A, (fade << 24) | 0x3CFF6A);
		if (bar < gy + gh) g.fill(gx, bar, gx + gw, gy + gh, 0x70000000);
		g.fill(gx, Math.max(gy, bar - 1), gx + gw, Math.min(gy + gh, bar + 1), 0xC03CFF6A);
		g.pose().popPose();
	}

	@SubscribeEvent
	public static void onClosing(ScreenEvent.Closing event) {
		if (event.getScreen() instanceof CreativeModeInventoryScreen) {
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
