package com.yourname.radaraddon.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 打开积木编辑器时带上当前文档名。顶层类，禁止做成内部类型。
 */
@OnlyIn(Dist.CLIENT)
public final class DsEditorDoc {

	public static String name = "";
	public static boolean group;

	private DsEditorDoc() {
	}

	public static void accept(String nextName, boolean nextGroup) {
		name = nextName == null ? "" : nextName;
		group = nextGroup;
	}
}
