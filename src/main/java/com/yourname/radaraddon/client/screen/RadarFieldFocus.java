package com.yourname.radaraddon.client.screen;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 雷达终端 EditBox：点选优先于 PPI/列表，聚焦时吞掉 E/热键，避免点了却打不进去。
 */
final class RadarFieldFocus {

	private RadarFieldFocus() {}

	static void style(EditBox box, String hint) {
		if (box == null) return;
		box.setCanLoseFocus(true);
		box.setEditable(true);
		box.setTextColor(0xFFB8E8C0);
		box.setTextColorUneditable(0xFF4A7058);
		if (hint != null && !hint.isEmpty()) {
			box.setHint(Component.literal(hint));
		}
	}

	static boolean click(Screen screen, double mx, double my, int button, EditBox... boxes) {
		if (button != 0) return false;
		EditBox hit = null;
		for (EditBox box : boxes) {
			if (box != null && box.visible && box.active && box.isMouseOver(mx, my)) {
				hit = box;
				break;
			}
		}
		if (hit == null) return false;
		for (EditBox box : boxes) {
			if (box != null) box.setFocused(box == hit);
		}
		screen.setFocused(hit);
		hit.mouseClicked(mx, my, button);
		return true;
	}

	static boolean keyPressed(Screen screen, int key, int scan, int mods, EditBox... boxes) {
		EditBox box = focused(boxes);
		if (box == null || !box.canConsumeInput()) return false;
		if (key == 256) {
			box.setFocused(false);
			screen.setFocused(null);
			return true;
		}
		if (box.keyPressed(key, scan, mods)) return true;
		return box.canConsumeInput();
	}

	static boolean charTyped(char code, int mods, EditBox... boxes) {
		EditBox box = focused(boxes);
		return box != null && box.charTyped(code, mods);
	}

	static void tick(EditBox... boxes) {
		for (EditBox box : boxes) {
			if (box != null) box.tick();
		}
	}

	private static EditBox focused(EditBox... boxes) {
		for (EditBox box : boxes) {
			if (box != null && box.canConsumeInput()) return box;
		}
		return null;
	}
}
