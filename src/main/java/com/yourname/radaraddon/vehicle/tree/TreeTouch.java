package com.yourname.radaraddon.vehicle.tree;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * TC-1 巨型履带车身这一 tick 碰到的格 → 各属于哪棵树（顶层 record，纯 Java；{@code TrackHullSampler} 用，离线可测）。
 * 树干格就是它自己那棵；天然树叶走 {@link TreeScan#trunkOf} 找它挂的树干；别的格不属于树。同一棵树（{@link TreeScan#root} 规范树根格）只列一次——
 * 审查 M2：原来每片碰到的叶子都各自完整识别一遍整棵树，车身贴着一片树冠时一 tick 扫几十上百遍。
 *
 * @param trunks 去重后的树根格 {x, y, z}（交倒树识别用），按第一次碰到的顺序
 * @param owner  每个碰到的格属于第几棵（{@code trunks} 下标），不属于树 = −1
 */
public record TreeTouch(List<int[]> trunks, int[] owner) {
	public static TreeTouch of(TreeWorld w, List<int[]> cells) {
		List<int[]> trunks = new ArrayList<>();
		Map<Long, Integer> index = new HashMap<>();
		int[] owner = new int[cells.size()];
		for (int i = 0; i < cells.size(); i++) {
			int[] c = cells.get(i);
			int part = w.part(c[0], c[1], c[2]);
			int[] t = part == TreePart.LOG ? c : part == TreePart.LEAF ? TreeScan.trunkOf(w, c[0], c[1], c[2]) : null;
			if (t == null) {
				owner[i] = -1;
				continue;
			}
			t = TreeScan.root(w, t[0], t[1], t[2]);   // 同一棵树碰到的不同树干格 / 树枝归到同一个树根格
			long k = TreeScan.key(t[0], t[1], t[2]);
			Integer at = index.get(k);
			if (at == null) {
				at = trunks.size();
				index.put(k, at);
				trunks.add(new int[]{t[0], t[1], t[2]});
			}
			owner[i] = at;
		}
		return new TreeTouch(trunks, owner);
	}
}
