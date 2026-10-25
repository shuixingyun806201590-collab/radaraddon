package com.verr1.controlcraft.foundation.network.sync;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;

public class BufCodecs {
   private static final Map<Class<?>, BufCodec<?>> ENUM_CODECS = new HashMap<>();
   public static final BufCodec<Double> DOUBLE = BufCodec.of(FriendlyByteBuf::writeDouble, FriendlyByteBuf::readDouble);
   public static final BufCodec<Float> FLOAT = BufCodec.of(FriendlyByteBuf::writeFloat, FriendlyByteBuf::readFloat);
   public static final BufCodec<Integer> INT = BufCodec.of(FriendlyByteBuf::m_130130_, FriendlyByteBuf::m_130242_);
   public static final BufCodec<Long> LONG = BufCodec.of(FriendlyByteBuf::m_130103_, FriendlyByteBuf::m_130258_);
   public static final BufCodec<Boolean> BOOLEAN = BufCodec.of(FriendlyByteBuf::writeBoolean, FriendlyByteBuf::readBoolean);
   public static final BufCodec<String> STRING = BufCodec.of(FriendlyByteBuf::m_130070_, FriendlyByteBuf::m_130277_);

   private BufCodecs() {
   }

   public static <T extends Enum<T>> BufCodec<T> ofEnum(Class<T> enumClass) {
      return (BufCodec<T>)ENUM_CODECS.computeIfAbsent(enumClass, ignored -> BufCodec.of(FriendlyByteBuf::m_130068_, buffer -> buffer.m_130066_(enumClass)));
   }
}
