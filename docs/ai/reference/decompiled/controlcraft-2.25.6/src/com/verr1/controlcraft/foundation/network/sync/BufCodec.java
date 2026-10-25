package com.verr1.controlcraft.foundation.network.sync;

import net.minecraft.network.FriendlyByteBuf;

@FunctionalInterface
public interface BufCodec<T> {
   void encode(FriendlyByteBuf var1, T var2);

   default T decode(FriendlyByteBuf buffer) {
      throw new UnsupportedOperationException("Decode is not implemented for this codec.");
   }

   static <T> BufCodec<T> of(final BufCodec.Encoder<T> encoder, final BufCodec.Decoder<T> decoder) {
      return new BufCodec<T>() {
         @Override
         public void encode(FriendlyByteBuf buffer, T value) {
            encoder.encode(buffer, value);
         }

         @Override
         public T decode(FriendlyByteBuf buffer) {
            return decoder.decode(buffer);
         }
      };
   }

   @FunctionalInterface
   public interface Decoder<T> {
      T decode(FriendlyByteBuf var1);
   }

   @FunctionalInterface
   public interface Encoder<T> {
      void encode(FriendlyByteBuf var1, T var2);
   }
}
