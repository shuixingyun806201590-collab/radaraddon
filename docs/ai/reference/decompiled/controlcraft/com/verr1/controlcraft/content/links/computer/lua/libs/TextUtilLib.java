/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Quaterniondc
 *  org.joml.Vector3dc
 *  org.luaj.vm2.LuaTable
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.Varargs
 *  org.luaj.vm2.lib.TwoArgFunction
 *  org.luaj.vm2.lib.VarArgFunction
 */
package com.verr1.controlcraft.content.links.computer.lua.libs;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;

public class TextUtilLib
extends TwoArgFunction {
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");
    private static final int DEFAULT_MAX_DEPTH = 16;

    public LuaValue call(LuaValue modname, LuaValue env) {
        LuaTable library = TextUtilLib.tableOf();
        library.set("serialize", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                LuaValue value = args.arg1();
                SerializeOptions options = SerializeOptions.from(args.arg(2));
                return LuaValue.valueOf((String)Serializer.serialize(value, options));
            }
        });
        env.set("TextUtil", (LuaValue)library);
        return library;
    }

    private static final class Serializer {
        private static final Comparator<LuaValue> KEY_COMPARATOR = (left, right) -> {
            int kindCompare = Integer.compare(Serializer.keyKind(left), Serializer.keyKind(right));
            if (kindCompare != 0) {
                return kindCompare;
            }
            return switch (Serializer.keyKind(left)) {
                case 0 -> Double.compare(left.checkdouble(), right.checkdouble());
                case 1 -> left.checkjstring().compareTo(right.checkjstring());
                case 2 -> Boolean.compare(left.toboolean(), right.toboolean());
                default -> {
                    String leftText = left.typename() + ":" + left.tojstring();
                    String rightText = right.typename() + ":" + right.tojstring();
                    yield leftText.compareTo(rightText);
                }
            };
        };
        private final SerializeOptions options;
        private final IdentityHashMap<Object, Boolean> activeContainers = new IdentityHashMap();

        private Serializer(SerializeOptions options) {
            this.options = options;
        }

        private static String serialize(LuaValue value, SerializeOptions options) {
            return new Serializer(options).serializeLuaValue(value, 0);
        }

        private String serializeLuaValue(LuaValue value, int depth) {
            if (depth >= this.options.maxDepth()) {
                return Serializer.quoteString("<max-depth>");
            }
            if (value == null || value.isnil()) {
                return "nil";
            }
            if (value.isboolean()) {
                return value.toboolean() ? "true" : "false";
            }
            if (value.isnumber()) {
                return Serializer.serializeNumber(value.checkdouble(), value.tojstring());
            }
            if (value.isstring()) {
                return Serializer.quoteString(value.checkjstring());
            }
            if (value.istable()) {
                return this.serializeLuaTable((LuaTable)value, depth);
            }
            if (value.isuserdata()) {
                return this.serializeJavaObject(value.touserdata(), depth);
            }
            if (value.isfunction()) {
                return Serializer.quoteString("<function>");
            }
            if (value.isthread()) {
                return Serializer.quoteString("<thread>");
            }
            return Serializer.quoteString(value.tojstring());
        }

        /*
         * WARNING - Removed try catching itself - possible behaviour change.
         */
        private String serializeLuaTable(LuaTable table, int depth) {
            if (this.activeContainers.containsKey(table)) {
                return Serializer.quoteString("<cycle>");
            }
            this.activeContainers.put(table, Boolean.TRUE);
            try {
                List<LuaValue> keys = Serializer.collectKeys(table);
                HashSet<Integer> numericKeys = new HashSet<Integer>();
                for (LuaValue key : keys) {
                    int arrayIndex = Serializer.positiveIntegerKey(key);
                    if (arrayIndex <= 0) continue;
                    numericKeys.add(arrayIndex);
                }
                int arrayLength = 0;
                while (numericKeys.contains(arrayLength + 1)) {
                    ++arrayLength;
                }
                if (this.options.sortKeys()) {
                    keys.sort(KEY_COMPARATOR);
                }
                ArrayList<String> entries = new ArrayList<String>();
                for (int i = 1; i <= arrayLength; ++i) {
                    entries.add(this.serializeLuaValue(table.get(i), depth + 1));
                }
                for (LuaValue key : keys) {
                    int arrayIndex = Serializer.positiveIntegerKey(key);
                    if (arrayIndex >= 1 && arrayIndex <= arrayLength) continue;
                    String keyText = this.serializeLuaKey(key, depth + 1);
                    String valueText = this.serializeLuaValue(table.get(key), depth + 1);
                    entries.add(keyText + " = " + valueText);
                }
                String string = this.formatEntries(entries, depth);
                return string;
            }
            finally {
                this.activeContainers.remove(table);
            }
        }

        private String serializeJavaObject(Object object, int depth) {
            if (depth >= this.options.maxDepth()) {
                return Serializer.quoteString("<max-depth>");
            }
            if (object == null) {
                return "nil";
            }
            if (object instanceof Boolean) {
                Boolean bool = (Boolean)object;
                return bool != false ? "true" : "false";
            }
            if (object instanceof Byte || object instanceof Short || object instanceof Integer || object instanceof Long) {
                return object.toString();
            }
            if (object instanceof Float || object instanceof Double) {
                return Serializer.serializeNumber(((Number)object).doubleValue(), object.toString());
            }
            if (object instanceof CharSequence || object instanceof Character || object instanceof Enum) {
                return Serializer.quoteString(String.valueOf(object));
            }
            if (object instanceof Vector3dc) {
                Vector3dc vector3d = (Vector3dc)object;
                return this.formatEntries(List.of("x = " + Serializer.serializeNumber(vector3d.x(), Double.toString(vector3d.x())), "y = " + Serializer.serializeNumber(vector3d.y(), Double.toString(vector3d.y())), "z = " + Serializer.serializeNumber(vector3d.z(), Double.toString(vector3d.z()))), depth);
            }
            if (object instanceof Quaterniondc) {
                Quaterniondc quaternion = (Quaterniondc)object;
                return this.formatEntries(List.of("x = " + Serializer.serializeNumber(quaternion.x(), Double.toString(quaternion.x())), "y = " + Serializer.serializeNumber(quaternion.y(), Double.toString(quaternion.y())), "z = " + Serializer.serializeNumber(quaternion.z(), Double.toString(quaternion.z())), "w = " + Serializer.serializeNumber(quaternion.w(), Double.toString(quaternion.w()))), depth);
            }
            if (object instanceof Map) {
                Map map = (Map)object;
                return this.serializeJavaMap(map, depth);
            }
            if (object instanceof Iterable) {
                Iterable iterable = (Iterable)object;
                return this.serializeJavaIterable(iterable, depth);
            }
            if (object.getClass().isArray()) {
                return this.serializeJavaArray(object, depth);
            }
            return Serializer.quoteString(String.valueOf(object));
        }

        /*
         * WARNING - Removed try catching itself - possible behaviour change.
         */
        private String serializeJavaMap(Map<?, ?> map, int depth) {
            if (this.activeContainers.containsKey(map)) {
                return Serializer.quoteString("<cycle>");
            }
            this.activeContainers.put(map, Boolean.TRUE);
            try {
                ArrayList entries = new ArrayList(map.entrySet());
                if (this.options.sortKeys()) {
                    entries.sort(Comparator.comparing(entry -> String.valueOf(entry.getKey())));
                }
                ArrayList<String> serializedEntries = new ArrayList<String>();
                for (Map.Entry entry2 : entries) {
                    String keyText = this.serializeJavaKey(entry2.getKey(), depth + 1);
                    String valueText = this.serializeJavaPojo(entry2.getValue(), depth + 1);
                    serializedEntries.add(keyText + " = " + valueText);
                }
                String string = this.formatEntries(serializedEntries, depth);
                return string;
            }
            finally {
                this.activeContainers.remove(map);
            }
        }

        /*
         * WARNING - Removed try catching itself - possible behaviour change.
         */
        private String serializeJavaIterable(Iterable<?> iterable, int depth) {
            if (this.activeContainers.containsKey(iterable)) {
                return Serializer.quoteString("<cycle>");
            }
            this.activeContainers.put(iterable, Boolean.TRUE);
            try {
                ArrayList<String> serializedEntries = new ArrayList<String>();
                for (Object value : iterable) {
                    serializedEntries.add(this.serializeJavaPojo(value, depth + 1));
                }
                String string = this.formatEntries(serializedEntries, depth);
                return string;
            }
            finally {
                this.activeContainers.remove(iterable);
            }
        }

        /*
         * WARNING - Removed try catching itself - possible behaviour change.
         */
        private String serializeJavaArray(Object array, int depth) {
            if (this.activeContainers.containsKey(array)) {
                return Serializer.quoteString("<cycle>");
            }
            this.activeContainers.put(array, Boolean.TRUE);
            try {
                int length = Array.getLength(array);
                ArrayList<String> serializedEntries = new ArrayList<String>(length);
                for (int i = 0; i < length; ++i) {
                    serializedEntries.add(this.serializeJavaPojo(Array.get(array, i), depth + 1));
                }
                String string = this.formatEntries(serializedEntries, depth);
                return string;
            }
            finally {
                this.activeContainers.remove(array);
            }
        }

        private String serializeJavaPojo(Object object, int depth) {
            if (object instanceof LuaValue) {
                LuaValue luaValue = (LuaValue)object;
                return this.serializeLuaValue(luaValue, depth);
            }
            return this.serializeJavaObject(object, depth);
        }

        private String serializeLuaKey(LuaValue key, int depth) {
            String text;
            if (key.isstring() && IDENTIFIER.matcher(text = key.checkjstring()).matches()) {
                return text;
            }
            return "[" + this.serializeLuaValue(key, depth) + "]";
        }

        private String serializeJavaKey(Object key, int depth) {
            String stringKey;
            if (key instanceof String && IDENTIFIER.matcher(stringKey = (String)key).matches()) {
                return stringKey;
            }
            if (key instanceof LuaValue) {
                LuaValue luaValue = (LuaValue)key;
                return "[" + this.serializeLuaValue(luaValue, depth) + "]";
            }
            return "[" + this.serializeJavaPojo(key, depth) + "]";
        }

        private String formatEntries(List<String> entries, int depth) {
            if (entries.isEmpty()) {
                return "{}";
            }
            if (this.options.compact()) {
                return "{ " + String.join((CharSequence)", ", entries) + " }";
            }
            String indent = "  ".repeat(depth);
            String childIndent = "  ".repeat(depth + 1);
            return "{\n" + childIndent + String.join((CharSequence)(",\n" + childIndent), entries) + "\n" + indent + "}";
        }

        private static List<LuaValue> collectKeys(LuaTable table) {
            Varargs next;
            ArrayList<LuaValue> keys = new ArrayList<LuaValue>();
            LuaValue key = LuaValue.NIL;
            while (!(key = (next = table.next(key)).arg1()).isnil()) {
                keys.add(key);
            }
            return keys;
        }

        private static int positiveIntegerKey(LuaValue value) {
            if (!value.isnumber()) {
                return -1;
            }
            double number = value.checkdouble();
            int integer = (int)number;
            if (integer <= 0 || number != (double)integer) {
                return -1;
            }
            return integer;
        }

        private static int keyKind(LuaValue value) {
            if (value.isnumber()) {
                return 0;
            }
            if (value.isstring()) {
                return 1;
            }
            if (value.isboolean()) {
                return 2;
            }
            return 3;
        }

        private static String serializeNumber(double number, String fallback) {
            if (Double.isNaN(number)) {
                return "0/0";
            }
            if (Double.isInfinite(number)) {
                return number > 0.0 ? "math.huge" : "-math.huge";
            }
            return fallback;
        }

        private static String quoteString(String text) {
            StringBuilder builder2 = new StringBuilder(text.length() + 2);
            builder2.append('\"');
            block9: for (int i = 0; i < text.length(); ++i) {
                char c = text.charAt(i);
                switch (c) {
                    case '\\': {
                        builder2.append("\\\\");
                        continue block9;
                    }
                    case '\"': {
                        builder2.append("\\\"");
                        continue block9;
                    }
                    case '\n': {
                        builder2.append("\\n");
                        continue block9;
                    }
                    case '\r': {
                        builder2.append("\\r");
                        continue block9;
                    }
                    case '\t': {
                        builder2.append("\\t");
                        continue block9;
                    }
                    case '\b': {
                        builder2.append("\\b");
                        continue block9;
                    }
                    case '\f': {
                        builder2.append("\\f");
                        continue block9;
                    }
                    default: {
                        if (c < ' ') {
                            builder2.append(String.format("\\u%04x", c));
                            continue block9;
                        }
                        builder2.append(c);
                    }
                }
            }
            builder2.append('\"');
            return builder2.toString();
        }
    }

    private record SerializeOptions(boolean compact, boolean sortKeys, int maxDepth) {
        private static SerializeOptions from(LuaValue arg) {
            boolean compact;
            if (arg == null || arg.isnil()) {
                return new SerializeOptions(true, true, 16);
            }
            if (arg.isboolean()) {
                return new SerializeOptions(arg.toboolean(), true, 16);
            }
            if (!arg.istable()) {
                return new SerializeOptions(true, true, 16);
            }
            LuaValue compactValue = arg.get("compact");
            LuaValue prettyValue = arg.get("pretty");
            LuaValue sortKeysValue = arg.get("sortKeys");
            LuaValue maxDepthValue = arg.get("maxDepth");
            boolean bl = compact = compactValue.isnil() ? true : compactValue.toboolean();
            if (!prettyValue.isnil()) {
                compact = !prettyValue.toboolean();
            }
            boolean sortKeys = sortKeysValue.isnil() || sortKeysValue.toboolean();
            int maxDepth = maxDepthValue.isnil() ? 16 : Math.max(1, maxDepthValue.checkint());
            return new SerializeOptions(compact, sortKeys, maxDepth);
        }
    }
}

