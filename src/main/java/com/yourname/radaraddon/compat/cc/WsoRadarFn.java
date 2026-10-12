package com.yourname.radaraddon.compat.cc;

import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.VarArgFunction;

import java.util.List;
import java.util.Map;

/**
 * 控制学电脑 {@code radar.xxx()} 的 LuaJ 回调。独立顶层类，禁止做成内部类。
 */
public final class WsoRadarFn extends VarArgFunction {

	private final Object query;
	private final String name;

	public WsoRadarFn(Object query, String name) {
		this.query = query;
		this.name = name != null ? name : "";
	}

	@Override
	public Varargs invoke(Varargs args) {
		try {
			int n = args != null ? args.narg() : 0;
			Object[] javaArgs = new Object[n];
			for (int i = 1; i <= n; i++) {
				javaArgs[i - 1] = fromLua(args.arg(i));
			}
			Object result = query.getClass()
					.getMethod("dispatch", String.class, Object[].class)
					.invoke(query, name, javaArgs);
			return toLua(result);
		} catch (Throwable t) {
			Throwable c = t.getCause() != null ? t.getCause() : t;
			return LuaValue.error(c.getMessage() != null ? c.getMessage() : c.toString());
		}
	}

	static LuaValue toLua(Object o) {
		if (o == null) return LuaValue.NIL;
		if (o instanceof LuaValue v) return v;
		if (o instanceof Map<?, ?> map) {
			LuaTable t = new LuaTable();
			for (Map.Entry<?, ?> e : map.entrySet()) {
				if (e.getKey() == null) continue;
				t.set(String.valueOf(e.getKey()), toLua(e.getValue()));
			}
			return t;
		}
		if (o instanceof List<?> list) {
			LuaTable t = new LuaTable();
			int i = 1;
			for (Object item : list) {
				t.set(i++, toLua(item));
			}
			return t;
		}
		if (o instanceof Boolean b) return LuaValue.valueOf(b.booleanValue());
		if (o instanceof Long l) {
			if (l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE) return LuaValue.valueOf(l.intValue());
			return LuaValue.valueOf(l.doubleValue());
		}
		if (o instanceof Integer n) return LuaValue.valueOf(n.intValue());
		if (o instanceof Number n) return LuaValue.valueOf(n.doubleValue());
		if (o instanceof String s) return LuaValue.valueOf(s);
		return LuaValue.valueOf(String.valueOf(o));
	}

	private static Object fromLua(LuaValue v) {
		if (v == null || v.isnil()) return null;
		if (v.isboolean()) return v.toboolean();
		if (v.isint()) return v.toint();
		if (v.isnumber()) return v.todouble();
		if (v.isstring()) return v.tojstring();
		return v.tojstring();
	}
}
