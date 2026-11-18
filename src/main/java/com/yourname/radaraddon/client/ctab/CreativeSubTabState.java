package com.yourname.radaraddon.client.ctab;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ctab.CreativeSubTab;
import com.yourname.radaraddon.ctab.CreativeSubTabRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * CTAB-1: client-only state of the sub-category buttons in the radaraddon creative tab (render thread only).
 * Filters {@code menu.items} after vanilla filled it; nothing here touches the server, saves or registries.
 */
public final class CreativeSubTabState {

	private static CreativeSubTab current = CreativeSubTab.ALL;
	/** Section (document) inside the current category; null = the whole category. */
	private static String section;
	private static boolean ourTabSelected;
	private static CreativeModeTab lastTab;
	private static boolean selectHookSeen;
	private static boolean outsideHookSeen;
	private static boolean pressedOnce;
	private static long switchedAt;
	private static final Map<CreativeSubTab, Integer> COUNTS = new EnumMap<>(CreativeSubTab.class);
	private static final Map<Item, CreativeSubTab> CACHE = new IdentityHashMap<>();
	private static final Map<Item, String> SECTION_CACHE = new IdentityHashMap<>();
	private static final Map<String, Integer> SECTION_COUNTS = new java.util.HashMap<>();
	private static CreativeSubTabPapers dropdown;
	private static Method selectTab;
	private static boolean selectTabLookedUp;

	private CreativeSubTabState() {}

	public static CreativeSubTab current() {
		return current;
	}

	public static int count(CreativeSubTab sub) {
		return COUNTS.getOrDefault(sub, 0);
	}

	public static String section() {
		return section;
	}

	public static int sectionCount(CreativeSubTab sub, String key) {
		return SECTION_COUNTS.getOrDefault(sub.name() + "/" + key, 0);
	}

	/** Called by the Mixin at the end of {@code selectTab}: vanilla has just refilled {@code menu.items}. */
	public static void onSelectTab(CreativeModeInventoryScreen screen, CreativeModeTab tab) {
		selectHookSeen = true;
		lastTab = tab;
		ourTabSelected = tab != null && tab == RadarAddonMod.RADAR_ADDON_TAB.get();
		syncVisibility();
		if (ourTabSelected) {
			recount(tab);
			filter(screen);
		}
	}

	/** Called by the Mixin at the end of {@code refreshCurrentTabContents} (op items / feature flags changed). */
	public static void onRefreshContents(CreativeModeInventoryScreen screen) {
		if (ourTabSelected && lastTab != null) {
			recount(lastTab);
			filter(screen);
		}
	}

	/** Button press: switch sub-category and let vanilla re-select the tab (resets the scroll bar too). */
	static void select(CreativeSubTab sub) {
		select(sub, null);
	}

	/** Pick a category, or one section (document) of it when {@code sectionKey} is not null. */
	static void select(CreativeSubTab sub, String sectionKey) {
		pressedOnce = true;
		if (sub != current || !java.util.Objects.equals(sectionKey, section)) {
			switchedAt = System.currentTimeMillis();
		}
		current = sub;
		section = sectionKey;
		if (!(Minecraft.getInstance().screen instanceof CreativeModeInventoryScreen screen) || !ourTabSelected) {
			return;
		}
		CreativeModeTab tab = RadarAddonMod.RADAR_ADDON_TAB.get();
		Method m = selectTabMethod();
		if (m != null) {
			try {
				m.invoke(screen, tab);
				log(screen);
				return;
			} catch (ReflectiveOperationException | RuntimeException e) {
				RadarAddonMod.LOGGER.warn("[CTAB1] selectTab call failed, refilling by hand: {}", e.toString());
				selectTab = null;
			}
		}
		// Fallback: same refill vanilla does; only the scroll bar thumb may stay where it was.
		CreativeModeInventoryScreen.ItemPickerMenu menu = screen.getMenu();
		menu.items.clear();
		menu.items.addAll(tab.getDisplayItems());
		filter(screen);
		log(screen);
	}

	private static void log(CreativeModeInventoryScreen screen) {
		RadarAddonMod.LOGGER.info("[CTAB1] sub={} section={} shown={} total={}", current, section, screen.getMenu().items.size(),
				RadarAddonMod.RADAR_ADDON_TAB.get().getDisplayItems().size());
	}

	private static void filter(CreativeModeInventoryScreen screen) {
		if (current == CreativeSubTab.ALL) {
			return;
		}
		CreativeModeInventoryScreen.ItemPickerMenu menu = screen.getMenu();
		menu.items.removeIf(stack -> subOf(stack) != current || (section != null && !section.equals(sectionOf(stack))));
		menu.scrollTo(0.0F);
	}

	/** Sub-category of a stack; non-radaraddon items only show under ALL. */
	public static CreativeSubTab subOf(ItemStack stack) {
		Item item = stack.getItem();
		CreativeSubTab hit = CACHE.get(item);
		if (hit == null) {
			ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
			hit = id == null || !RadarAddonMod.MOD_ID.equals(id.getNamespace())
					? CreativeSubTab.ALL
					: CreativeSubTabRules.classify(id.getPath(),
							com.yourname.radaraddon.bread.deco.BreadDecoBlocks.isDeco(id.getPath()));
			CACHE.put(item, hit);
		}
		return hit;
	}

	/** Section of a stack inside its category (null for ALL / OTHER / foreign items). */
	public static String sectionOf(ItemStack stack) {
		Item item = stack.getItem();
		if (SECTION_CACHE.containsKey(item)) {
			return SECTION_CACHE.get(item);
		}
		ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
		String hit = id == null ? null : CreativeSubTabRules.section(subOf(stack), id.getPath());
		SECTION_CACHE.put(item, hit);
		return hit;
	}

	private static void recount(CreativeModeTab tab) {
		COUNTS.clear();
		SECTION_COUNTS.clear();
		int all = 0;
		for (ItemStack stack : tab.getDisplayItems()) {
			all++;
			COUNTS.merge(subOf(stack), 1, Integer::sum);
			String sec = sectionOf(stack);
			if (sec != null) SECTION_COUNTS.merge(subOf(stack).name() + "/" + sec, 1, Integer::sum);
		}
		COUNTS.put(CreativeSubTab.ALL, all);
	}

	private static Method selectTabMethod() {
		if (!selectTabLookedUp) {
			selectTabLookedUp = true;
			try {
				selectTab = ObfuscationReflectionHelper.findMethod(CreativeModeInventoryScreen.class, "m_98560_",
						CreativeModeTab.class);
			} catch (RuntimeException e) {
				RadarAddonMod.LOGGER.warn("[CTAB1] selectTab not found, sub-tab switch refills by hand: {}", e.toString());
			}
		}
		return selectTab;
	}

	// ---- the dropdown and its rectangle (shared by the click-outside Mixin and the JEI plugin) ----

	static void setDropdown(CreativeSubTabPapers d) {
		dropdown = d;
		syncVisibility();
	}

	static CreativeSubTabPapers dropdown() {
		return dropdown;
	}

	/** Visibility follows the selected tab at once (not one frame later), so clicks and the outside test agree. */
	private static void syncVisibility() {
		if (dropdown != null) {
			dropdown.visible = buttonsVisible();
			if (!dropdown.visible) dropdown.collapse();
		}
	}

	static void clearButtons() {
		dropdown = null;
	}

	/** The picker shows only while the creative screen is open on the radaraddon tab. */
	public static boolean buttonsVisible() {
		return ourTabSelected && Minecraft.getInstance().screen instanceof CreativeModeInventoryScreen;
	}

	/** Rectangle of the picker as drawn now (grows when expanded); empty when hidden. Computed fresh each call. */
	public static List<Rect2i> visibleButtonRects() {
		List<Rect2i> out = new ArrayList<>();
		if (!buttonsVisible()) {
			return out;
		}
		CreativeSubTabPapers d = dropdown;
		if (d != null && d.visible) {
			out.add(new Rect2i(d.getX(), d.getY(), d.getWidth(), d.getHeight()));
		}
		return out;
	}

	/** Mixin on {@code hasClickedOutside}: a click on the visible picker is not "outside" (no item drop). */
	public static boolean insideVisibleButton(double mx, double my) {
		return overVisibleButton(mx, my);
	}

	/** Called at the entry of every hasClickedOutside callback (code review r1 L2: proves the hook is live). */
	public static void noteOutsideHook() {
		outsideHookSeen = true;
	}

	/** True when (mx, my) is on the picker while it is shown. */
	public static boolean overVisibleButton(double mx, double my) {
		for (Rect2i r : visibleButtonRects()) {
			if (mx >= r.getX() && mx < r.getX() + r.getWidth() && my >= r.getY() && my < r.getY() + r.getHeight()) {
				return true;
			}
		}
		return false;
	}

	/** When the sub-category last changed (drives the grid re-scan sweep). */
	static long switchedAt() {
		return switchedAt;
	}

	static boolean selectHookSeen() {
		return selectHookSeen;
	}

	static boolean outsideHookMissing() {
		return pressedOnce && !outsideHookSeen;
	}

	/** Leaving the world: back to ALL. */
	public static void reset() {
		current = CreativeSubTab.ALL;
		section = null;
		SECTION_CACHE.clear();
		SECTION_COUNTS.clear();
		ourTabSelected = false;
		lastTab = null;
		pressedOnce = false;
		COUNTS.clear();
		CACHE.clear();
		dropdown = null;
	}
}
