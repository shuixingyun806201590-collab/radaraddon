package com.yourname.radaraddon.deadlystrike;

/**
 * 画布注释文案。只给人看，不飞。顶层类。
 */
public final class DsNoteText {

	private DsNoteText() {
	}

	public static int clamp(int preset) {
		return preset < 0 ? 0 : (preset > 7 ? 7 : preset);
	}

	public static String of(int preset) {
		if (preset == 1) {
			return "注释只给人看，不会飞、不会开火。";
		}
		if (preset == 2) {
			return "尾炮：拖进画布再写入就开，删掉这块再写入就关。可接到起点多余绿口，不挡 AGM/39。";
		}
		if (preset == 3) {
			return "机炮格斗：炮弹沿机头直飞不跟踪，提前量靠拉机头。900 发/分，一次攻击最长点射 3 秒、打满冷却 5 秒。>250 接近，25–250 对准了再打，<25 拉开。可整段插入。";
		}
		if (preset == 4) {
			return "红外格斗：6 发 FOX-2。有弹先拉到 800 再通场。机头对准（约 18°）才射。450–800 打弹（每趟最多 2），<85 拉开到 800。450 内拉机头，250 内机炮。";
		}
		if (preset == 5) {
			return "远距格斗：6 发远距主动＋2 发 FOX-2＋机炮。>2200 接近；800–2200 打远距（每趟最多 2，锁定报敌机 RWR）；450–800 近距；<450 机炮；<85 拉开。";
		}
		if (preset == 6) {
			return "直升机机枪：海平面+60、距离 450 悬停对正（原地转向）。机枪只打前半球，扫船体方块（横扫+竖扫），不锁单格。少数通场飞跃船只。来弹时左右横移躲避。从 taov_core:gun 口出，两门就两边一起打。有四桨旋翼则转桨播动画和音效。";
		}
		if (preset == 7) {
			return "直升机AGM：海平面+60、距离 450 悬停对正。远距离射 radaraddon:laser_guided_missile，共 16 发；一次 2 发间隔 1 秒，然后冷却 8 秒。来弹时左右横移躲避。有四桨旋翼则转桨播动画和音效。";
		}
		return "中途插入一段：点绿线断开；把新段接到上块绿口；新段末尾再接到原来的下一块。是/否口同样先断再接。";
	}
}
