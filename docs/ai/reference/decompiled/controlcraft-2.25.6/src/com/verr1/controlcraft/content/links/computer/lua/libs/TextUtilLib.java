package com.verr1.controlcraft.content.links.computer.lua.libs;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.regex.Pattern;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;

public class TextUtilLib extends TwoArgFunction {
   private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");
   private static final int DEFAULT_MAX_DEPTH = 16;

   public LuaValue call(LuaValue modname, LuaValue env) {
      LuaValue library = tableOf();
      library.set("serialize", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            LuaValue value = args.arg1();
            TextUtilLib.SerializeOptions options = TextUtilLib.SerializeOptions.from(args.arg(2));
            return LuaValue.valueOf(TextUtilLib.Serializer.serialize(value, options));
         }
      });
      env.set("TextUtil", library);
      return library;
   }

   private static record SerializeOptions(boolean compact, boolean sortKeys, int maxDepth) {
      private static TextUtilLib.SerializeOptions from(LuaValue arg) {
         if (arg == null || arg.isnil()) {
            return new TextUtilLib.SerializeOptions(true, true, 16);
         } else if (arg.isboolean()) {
            return new TextUtilLib.SerializeOptions(arg.toboolean(), true, 16);
         } else if (!arg.istable()) {
            return new TextUtilLib.SerializeOptions(true, true, 16);
         } else {
            LuaValue compactValue = arg.get("compact");
            LuaValue prettyValue = arg.get("pretty");
            LuaValue sortKeysValue = arg.get("sortKeys");
            LuaValue maxDepthValue = arg.get("maxDepth");
            boolean compact = compactValue.isnil() ? true : compactValue.toboolean();
            if (!prettyValue.isnil()) {
               compact = !prettyValue.toboolean();
            }

            boolean sortKeys = sortKeysValue.isnil() || sortKeysValue.toboolean();
            int maxDepth = maxDepthValue.isnil() ? 16 : Math.max(1, maxDepthValue.checkint());
            return new TextUtilLib.SerializeOptions(compact, sortKeys, maxDepth);
         }
      }
   }

   private static final class Serializer {
      private static final Comparator<LuaValue> KEY_COMPARATOR = (left, right) -> {
         int kindCompare = Integer.compare(keyKind(left), keyKind(right));
         if (kindCompare != 0) {
            return kindCompare;
         } else {
            return switch (keyKind(left)) {
               case 0 -> Double.compare(left.checkdouble(), right.checkdouble());
               case 1 -> left.checkjstring().compareTo(right.checkjstring());
               case 2 -> Boolean.compare(left.toboolean(), right.toboolean());
               default -> {
                  String leftText = left.typename() + ":" + left.tojstring();
                  String rightText = right.typename() + ":" + right.tojstring();
                  yield leftText.compareTo(rightText);
               }
            };
         }
      };
      private final TextUtilLib.SerializeOptions options;
      private final IdentityHashMap<Object, Boolean> activeContainers = new IdentityHashMap<>();

      private Serializer(TextUtilLib.SerializeOptions options) {
         this.options = options;
      }

      private static String serialize(LuaValue value, TextUtilLib.SerializeOptions options) {
         return new TextUtilLib.Serializer(options).serializeLuaValue(value, 0);
      }

      private String serializeLuaValue(LuaValue value, int depth) {
         if (depth >= this.options.maxDepth()) {
            return quoteString("<max-depth>");
         } else if (value == null || value.isnil()) {
            return "nil";
         } else if (value.isboolean()) {
            return value.toboolean() ? "true" : "false";
         } else if (value.isnumber()) {
            return serializeNumber(value.checkdouble(), value.tojstring());
         } else if (value.isstring()) {
            return quoteString(value.checkjstring());
         } else if (value.istable()) {
            return this.serializeLuaTable((LuaTable)value, depth);
         } else if (value.isuserdata()) {
            return this.serializeJavaObject(value.touserdata(), depth);
         } else if (value.isfunction()) {
            return quoteString("<function>");
         } else {
            return value.isthread() ? quoteString("<thread>") : quoteString(value.tojstring());
         }
      }

      private String serializeLuaTable(LuaTable table, int depth) {
         if (this.activeContainers.containsKey(table)) {
            return quoteString("<cycle>");
         } else {
            this.activeContainers.put(table, Boolean.TRUE);

            String var19;
            try {
               List<LuaValue> keys = collectKeys(table);
               Set<Integer> numericKeys = new HashSet<>();

               for (LuaValue key : keys) {
                  int arrayIndex = positiveIntegerKey(key);
                  if (arrayIndex > 0) {
                     numericKeys.add(arrayIndex);
                  }
               }

               int arrayLength = 0;

               while (numericKeys.contains(arrayLength + 1)) {
                  arrayLength++;
               }

               if (this.options.sortKeys()) {
                  keys.sort(KEY_COMPARATOR);
               }

               List<String> entries = new ArrayList<>();

               for (int i = 1; i <= arrayLength; i++) {
                  entries.add(this.serializeLuaValue(table.get(i), depth + 1));
               }

               for (LuaValue keyx : keys) {
                  int arrayIndex = positiveIntegerKey(keyx);
                  if (arrayIndex < 1 || arrayIndex > arrayLength) {
                     String keyText = this.serializeLuaKey(keyx, depth + 1);
                     String valueText = this.serializeLuaValue(table.get(keyx), depth + 1);
                     entries.add(keyText + " = " + valueText);
                  }
               }

               var19 = this.formatEntries(entries, depth);
            } finally {
               this.activeContainers.remove(table);
            }

            return var19;
         }
      }

      private String serializeJavaObject(Object object, int depth) {
         if (depth >= this.options.maxDepth()) {
            return quoteString("<max-depth>");
         } else if (object == null) {
            return "nil";
         } else if (object instanceof Boolean bool) {
            return bool ? "true" : "false";
         } else if (object instanceof Byte || object instanceof Short || object instanceof Integer || object instanceof Long) {
            return object.toString();
         } else if (object instanceof Float || object instanceof Double) {
            return serializeNumber(((Number)object).doubleValue(), object.toString());
         } else if (object instanceof CharSequence || object instanceof Character || object instanceof Enum) {
            return quoteString(String.valueOf(object));
         } else if (object instanceof Vector3dc vector3d) {
            return this.formatEntries(
               List.of(
                  "x = " + serializeNumber(vector3d.x(), Double.toString(vector3d.x())),
                  "y = " + serializeNumber(vector3d.y(), Double.toString(vector3d.y())),
                  "z = " + serializeNumber(vector3d.z(), Double.toString(vector3d.z()))
               ),
               depth
            );
         } else if (object instanceof Quaterniondc quaternion) {
            return this.formatEntries(
               List.of(
                  "x = " + serializeNumber(quaternion.x(), Double.toString(quaternion.x())),
                  "y = " + serializeNumber(quaternion.y(), Double.toString(quaternion.y())),
                  "z = " + serializeNumber(quaternion.z(), Double.toString(quaternion.z())),
                  "w = " + serializeNumber(quaternion.w(), Double.toString(quaternion.w()))
               ),
               depth
            );
         } else if (object instanceof Map<?, ?> map) {
            return this.serializeJavaMap(map, depth);
         } else if (object instanceof Iterable<?> iterable) {
            return this.serializeJavaIterable(iterable, depth);
         } else {
            return object.getClass().isArray() ? this.serializeJavaArray(object, depth) : quoteString(String.valueOf(object));
         }
      }

      private String serializeJavaMap(Map<?, ?> map, int depth) {
         if (this.activeContainers.containsKey(map)) {
            return quoteString("<cycle>");
         } else {
            this.activeContainers.put(map, Boolean.TRUE);

            String var12;
            try {
               List<Entry<?, ?>> entries = new ArrayList<>(map.entrySet());
               if (this.options.sortKeys()) {
                  entries.sort(Comparator.comparing(entryx -> String.valueOf(entryx.getKey())));
               }

               List<String> serializedEntries = new ArrayList<>();

               for (Entry<?, ?> entry : entries) {
                  String keyText = this.serializeJavaKey(entry.getKey(), depth + 1);
                  String valueText = this.serializeJavaPojo(entry.getValue(), depth + 1);
                  serializedEntries.add(keyText + " = " + valueText);
               }

               var12 = this.formatEntries(serializedEntries, depth);
            } finally {
               this.activeContainers.remove(map);
            }

            return var12;
         }
      }

      private String serializeJavaIterable(Iterable<?> iterable, int depth) {
         if (this.activeContainers.containsKey(iterable)) {
            return quoteString("<cycle>");
         } else {
            this.activeContainers.put(iterable, Boolean.TRUE);

            String var9;
            try {
               List<String> serializedEntries = new ArrayList<>();

               for (Object value : iterable) {
                  serializedEntries.add(this.serializeJavaPojo(value, depth + 1));
               }

               var9 = this.formatEntries(serializedEntries, depth);
            } finally {
               this.activeContainers.remove(iterable);
            }

            return var9;
         }
      }

      private String serializeJavaArray(Object array, int depth) {
         if (this.activeContainers.containsKey(array)) {
            return quoteString("<cycle>");
         } else {
            this.activeContainers.put(array, Boolean.TRUE);

            String var9;
            try {
               int length = Array.getLength(array);
               List<String> serializedEntries = new ArrayList<>(length);

               for (int i = 0; i < length; i++) {
                  serializedEntries.add(this.serializeJavaPojo(Array.get(array, i), depth + 1));
               }

               var9 = this.formatEntries(serializedEntries, depth);
            } finally {
               this.activeContainers.remove(array);
            }

            return var9;
         }
      }

      private String serializeJavaPojo(Object object, int depth) {
         return object instanceof LuaValue luaValue ? this.serializeLuaValue(luaValue, depth) : this.serializeJavaObject(object, depth);
      }

      private String serializeLuaKey(LuaValue key, int depth) {
         if (key.isstring()) {
            String text = key.checkjstring();
            if (TextUtilLib.IDENTIFIER.matcher(text).matches()) {
               return text;
            }
         }

         return "[" + this.serializeLuaValue(key, depth) + "]";
      }

      private String serializeJavaKey(Object key, int depth) {
         if (key instanceof String stringKey && TextUtilLib.IDENTIFIER.matcher(stringKey).matches()) {
            return stringKey;
         }

         return key instanceof LuaValue luaValue ? "[" + this.serializeLuaValue(luaValue, depth) + "]" : "[" + this.serializeJavaPojo(key, depth) + "]";
      }

      private String formatEntries(List<String> entries, int depth) {
         if (entries.isEmpty()) {
            return "{}";
         } else if (this.options.compact()) {
            return "{ " + String.join(", ", entries) + " }";
         } else {
            String indent = "  ".repeat(depth);
            String childIndent = "  ".repeat(depth + 1);
            return "{\n" + childIndent + String.join(",\n" + childIndent, entries) + "\n" + indent + "}";
         }
      }

      private static List<LuaValue> collectKeys(LuaTable table) {
         List<LuaValue> keys = new ArrayList<>();
         LuaValue key = LuaValue.NIL;

         while (true) {
            Varargs next = table.next(key);
            key = next.arg1();
            if (key.isnil()) {
               return keys;
            }

            keys.add(key);
         }
      }

      private static int positiveIntegerKey(LuaValue value) {
         if (!value.isnumber()) {
            return -1;
         } else {
            double number = value.checkdouble();
            int integer = (int)number;
            return integer > 0 && number == (double)integer ? integer : -1;
         }
      }

      private static int keyKind(LuaValue value) {
         if (value.isnumber()) {
            return 0;
         } else if (value.isstring()) {
            return 1;
         } else {
            return value.isboolean() ? 2 : 3;
         }
      }

      private static String serializeNumber(double number, String fallback) {
         if (Double.isNaN(number)) {
            return "0/0";
         } else if (Double.isInfinite(number)) {
            return number > 0.0 ? "math.huge" : "-math.huge";
         } else {
            return fallback;
         }
      }

      private static String quoteString(String text) {
         StringBuilder builder = new StringBuilder(text.length() + 2);
         builder.append('"');

         for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
               case '\b':
                  builder.append("\\b");
                  break;
               case '\t':
                  builder.append("\\t");
                  break;
               case '\n':
                  builder.append("\\n");
                  break;
               case '\f':
                  builder.append("\\f");
                  break;
               case '\r':
                  builder.append("\\r");
                  break;
               case '"':
                  builder.append("\\\"");
                  break;
               case '\\':
                  builder.append("\\\\");
                  break;
               default:
                  if (c < ' ') {
                     builder.append(String.format("\\u%04x", Integer.valueOf(c)));
                  } else {
                     builder.append(c);
                  }
            }
         }

         builder.append('"');
         return builder.toString();
      }
   }
}
