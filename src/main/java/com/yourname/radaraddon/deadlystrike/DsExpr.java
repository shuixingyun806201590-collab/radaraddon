package com.yourname.radaraddon.deadlystrike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Scratch 式椭圆值。顶层类，禁止做成内部 record。最多两层嵌套。
 */
public final class DsExpr {

	public static final int LIT = 0;
	public static final int SENSOR = 1;
	public static final int VAR = 2;
	public static final int RAND = 3;
	public static final int CMP = 4;
	public static final int ADD = 5;
	public static final int SUB = 6;
	public static final int BOOL = 7;
	private static final int MAX_DEPTH = 2;

	public int kind;
	public int a0;
	public float lit;
	public float hi;
	public DsExpr left;
	public DsExpr right;

	public DsExpr() {
		this.kind = LIT;
	}

	public static DsExpr lit(float value) {
		DsExpr e = new DsExpr();
		e.kind = LIT;
		e.lit = value;
		return e;
	}

	public static DsExpr sensor(DsIfCond cond) {
		DsExpr e = new DsExpr();
		e.kind = SENSOR;
		e.a0 = cond == null ? DsIfCond.RANGE.ordinal() : cond.ordinal();
		return e;
	}

	public static DsExpr bool(DsIfCond cond) {
		DsExpr e = new DsExpr();
		e.kind = BOOL;
		e.a0 = cond == null ? DsIfCond.TARGET.ordinal() : cond.ordinal();
		return e;
	}

	public static DsExpr var(int slot) {
		DsExpr e = new DsExpr();
		e.kind = VAR;
		e.a0 = slot < 0 ? 0 : slot % 3;
		return e;
	}

	public static DsExpr rand(float lo, float hi) {
		DsExpr e = new DsExpr();
		e.kind = RAND;
		e.lit = lo;
		e.hi = hi;
		return e;
	}

	public static DsExpr cmp(DsExpr left, DsIfCmp how, DsExpr right) {
		DsExpr e = new DsExpr();
		e.kind = CMP;
		e.a0 = how == null ? DsIfCmp.GT.ordinal() : how.ordinal();
		e.left = left;
		e.right = right;
		return e;
	}

	public static DsExpr add(DsExpr left, DsExpr right) {
		DsExpr e = new DsExpr();
		e.kind = ADD;
		e.left = left;
		e.right = right;
		return e;
	}

	public static DsExpr sub(DsExpr left, DsExpr right) {
		DsExpr e = new DsExpr();
		e.kind = SUB;
		e.left = left;
		e.right = right;
		return e;
	}

	public DsExpr copy() {
		return copyOf(this, 0);
	}

	public static DsExpr copyOf(DsExpr src) {
		return copyOf(src, 0);
	}

	private static DsExpr copyOf(DsExpr src, int depth) {
		if (src == null || depth > MAX_DEPTH) {
			return null;
		}
		DsExpr e = new DsExpr();
		e.kind = src.kind;
		e.a0 = src.a0;
		e.lit = src.lit;
		e.hi = src.hi;
		e.left = copyOf(src.left, depth + 1);
		e.right = copyOf(src.right, depth + 1);
		return e;
	}

	public double eval(DsWorldView view) {
		if (kind == SENSOR) {
			return DsIfCond.byOrdinal(a0).sample(view);
		}
		if (kind == BOOL) {
			return DsIfCond.byOrdinal(a0).matches(view, DsIfCmp.LT, 0.0) ? 1.0 : 0.0;
		}
		if (kind == VAR) {
			return DsVarStore.get(view == null ? 0L : view.shipId, a0);
		}
		if (kind == RAND) {
			float lo = lit;
			float hiV = hi;
			if (hiV < lo) {
				float t = lo;
				lo = hiV;
				hiV = t;
			}
			if (view == null) {
				return (lo + hiV) * 0.5;
			}
			long seed = view.gameTime * 31L + view.shipId + Float.floatToIntBits(lo);
			java.util.Random rng = new java.util.Random(seed);
			return lo + rng.nextFloat() * (hiV - lo);
		}
		if (kind == ADD) {
			return child(left).eval(view) + child(right).eval(view);
		}
		if (kind == SUB) {
			return child(left).eval(view) - child(right).eval(view);
		}
		if (kind == CMP) {
			return truth(view) ? 1.0 : 0.0;
		}
		return lit;
	}

	public boolean truth(DsWorldView view) {
		if (kind == CMP) {
			double a = child(left).eval(view);
			double b = child(right).eval(view);
			DsIfCmp how = DsIfCmp.byOrdinal(a0);
			if (how == DsIfCmp.GT) {
				return a > b;
			}
			if (how == DsIfCmp.EQ) {
				return Math.abs(a - b) < 0.51;
			}
			return a < b;
		}
		if (kind == BOOL) {
			return DsIfCond.byOrdinal(a0).matches(view, DsIfCmp.LT, 0.0);
		}
		if (kind == SENSOR) {
			DsIfCond cond = DsIfCond.byOrdinal(a0);
			if (!cond.numeric()) {
				return cond.matches(view, DsIfCmp.LT, 0.0);
			}
			return eval(view) > 0.0;
		}
		return eval(view) > 0.5;
	}

	public boolean booleanish() {
		if (kind == BOOL || kind == CMP) {
			return true;
		}
		if (kind == SENSOR) {
			return !DsIfCond.byOrdinal(a0).numeric();
		}
		return false;
	}

	public String face() {
		if (kind == SENSOR || kind == BOOL) {
			return DsIfCond.byOrdinal(a0).label();
		}
		if (kind == VAR) {
			return "读" + varName(a0);
		}
		if (kind == RAND) {
			return "随机" + Math.round(lit) + "~" + Math.round(hi);
		}
		if (kind == CMP) {
			return child(left).face() + " " + DsIfCmp.byOrdinal(a0).symbol() + " " + child(right).face();
		}
		if (kind == ADD) {
			return child(left).face() + "+" + child(right).face();
		}
		if (kind == SUB) {
			return child(left).face() + "-" + child(right).face();
		}
		return Integer.toString(Math.round(lit));
	}

	public static String varName(int slot) {
		if (slot == 1) {
			return "B";
		}
		if (slot == 2) {
			return "C";
		}
		return "A";
	}

	private static DsExpr child(DsExpr e) {
		return e == null ? lit(0.0f) : e;
	}

	public static void write(FriendlyByteBuf buf, DsExpr expr) {
		write(buf, expr, 0);
	}

	private static void write(FriendlyByteBuf buf, DsExpr expr, int depth) {
		if (expr == null || depth > MAX_DEPTH) {
			buf.writeByte(0);
			return;
		}
		buf.writeByte(1);
		buf.writeByte(expr.kind);
		buf.writeVarInt(expr.a0);
		buf.writeFloat(expr.lit);
		buf.writeFloat(expr.hi);
		write(buf, expr.left, depth + 1);
		write(buf, expr.right, depth + 1);
	}

	public static DsExpr read(FriendlyByteBuf buf) {
		return read(buf, 0);
	}

	private static DsExpr read(FriendlyByteBuf buf, int depth) {
		if (buf.readByte() == 0 || depth > MAX_DEPTH) {
			return null;
		}
		DsExpr e = new DsExpr();
		e.kind = buf.readByte() & 0xFF;
		e.a0 = buf.readVarInt();
		e.lit = buf.readFloat();
		e.hi = buf.readFloat();
		e.left = read(buf, depth + 1);
		e.right = read(buf, depth + 1);
		return e;
	}

	public static CompoundTag save(DsExpr expr) {
		return save(expr, 0);
	}

	private static CompoundTag save(DsExpr expr, int depth) {
		CompoundTag tag = new CompoundTag();
		if (expr == null || depth > MAX_DEPTH) {
			return tag;
		}
		tag.putByte("k", (byte) expr.kind);
		tag.putInt("a0", expr.a0);
		tag.putFloat("v", expr.lit);
		tag.putFloat("h", expr.hi);
		if (expr.left != null) {
			tag.put("l", save(expr.left, depth + 1));
		}
		if (expr.right != null) {
			tag.put("r", save(expr.right, depth + 1));
		}
		return tag;
	}

	public static DsExpr load(CompoundTag tag) {
		return load(tag, 0);
	}

	private static DsExpr load(CompoundTag tag, int depth) {
		if (tag == null || tag.isEmpty() || depth > MAX_DEPTH) {
			return null;
		}
		DsExpr e = new DsExpr();
		e.kind = tag.getByte("k") & 0xFF;
		e.a0 = tag.getInt("a0");
		e.lit = tag.getFloat("v");
		e.hi = tag.getFloat("h");
		if (tag.contains("l")) {
			e.left = load(tag.getCompound("l"), depth + 1);
		}
		if (tag.contains("r")) {
			e.right = load(tag.getCompound("r"), depth + 1);
		}
		return e;
	}
}
