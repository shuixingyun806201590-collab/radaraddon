package com.yourname.radaraddon.vehicle.tree;

/**
 * TC-1 碾树要的世界方块查询（世界坐标，只读）。顶层接口，纯 Java：游戏里是 {@link TreeLevel}（服务端主线程、只读已加载区块，
 * 不为查询去加载），离线测试用解析方块世界，同一份识别 / 判定 / 落地代码（{@link TreeScan}、{@link TreeFell}、{@link TreeFallSim}）。
 */
public interface TreeWorld {
	/** 这一格的区块已加载。 */
	boolean loaded(int x, int y, int z);

	/** 这一格归哪类（{@link TreePart}）；没加载 = {@link TreePart#NONE}。 */
	int part(int x, int y, int z);

	/** 天然树叶的原版距离属性（到最近原木走几格树叶，1–7；7 = 正在凋落）；不是树叶 = 7。 */
	int leafDistance(int x, int y, int z);

	/** 这一格不许动：项目破坏保护（打击区 / CBC 禁止方块破坏……）、在某艘 VS 船上、带方块实体的非挂件。 */
	boolean blocked(int x, int y, int z);

	/** 倒下的树会砸在这一格上：有碰撞箱、不是树叶（树叶挡不住倒下的树，穿过去）。没加载 = false。 */
	boolean ground(int x, int y, int z);
}
