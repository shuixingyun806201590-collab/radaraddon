package com.yourname.radaraddon.vehicle.tree;

/**
 * TC-1 {@link TreeScan} 认出来的一棵树（顶层类，纯 Java，不可变）。{@link #status} 不是 {@link #OK} 时只有 {@link #status} 有意义。
 * <p>
 * {@link #cells} 每 4 个 int 一格：x, y, z, part（{@link TreePart#LOG} / {@link TreePart#LEAF} / {@link TreePart#ATTACHED}），
 * 先全部树干、再树叶、再挂件（树干在前：落地 / 掉落 / 渲染按需要只看前 {@link #logs} 格）。
 */
public final class TreeShape {
	/** 识别结果：是一棵天然树、可以整体倒。 */
	public static final int OK = 0;
	/** 接触那格不是树干。 */
	public static final int NOT_LOG = 1;
	/** 树干 / 树叶太少（玩家用原木盖的墙、房子、篱笆）：不是树，照碾墙规则。 */
	public static final int NOT_NATURAL = 2;
	/** 超过上限（原木太多 / 太宽 / 太高）：当碾不动的东西。 */
	public static final int TOO_BIG = 3;
	/** 有一截树干在没加载的区块里：不倒（不倒半棵）。 */
	public static final int UNLOADED = 4;
	/** 有一截树干受保护 / 在船上：不倒。 */
	public static final int BLOCKED = 5;

	public final int status;
	public final int[] cells;
	public final int logs, leaves, attached;
	/** 最低一格树干的 y（树根）、最高一格树的 y。 */
	public final int baseY, topY;
	/** 树干粗细：树根往上 3 层里一层最多几格树干（1 = 细树，4 = 2×2 巨树）。 */
	public final int girth;
	/** 树根那一层树干的中心（世界坐标，格中心平均）。 */
	public final double cx, cz;

	private TreeShape(int status, int[] cells, int logs, int leaves, int attached, int baseY, int topY, int girth, double cx, double cz) {
		this.status = status;
		this.cells = cells;
		this.logs = logs;
		this.leaves = leaves;
		this.attached = attached;
		this.baseY = baseY;
		this.topY = topY;
		this.girth = girth;
		this.cx = cx;
		this.cz = cz;
	}

	static TreeShape fail(int status) {
		return new TreeShape(status, new int[0], 0, 0, 0, 0, 0, 0, 0.0, 0.0);
	}

	static TreeShape of(int[] cells, int logs, int leaves, int attached, int baseY, int topY, int girth, double cx, double cz) {
		return new TreeShape(OK, cells, logs, leaves, attached, baseY, topY, girth, cx, cz);
	}

	public boolean ok() { return status == OK; }

	/** 一共几格。 */
	public int size() { return cells.length / 4; }

	/** 树高（格）。 */
	public int height() { return ok() ? topY - baseY + 1 : 0; }

	/** 这棵树里有没有这一格。 */
	public boolean contains(int x, int y, int z) {
		for (int i = 0; i + 3 < cells.length; i += 4) if (cells[i] == x && cells[i + 1] == y && cells[i + 2] == z) return true;
		return false;
	}

	public static String statusName(int status) {
		return switch (status) {
			case OK -> "ok";
			case NOT_LOG -> "not_log";
			case NOT_NATURAL -> "not_natural";
			case TOO_BIG -> "too_big";
			case UNLOADED -> "unloaded";
			case BLOCKED -> "blocked";
			default -> "?" + status;
		};
	}
}
