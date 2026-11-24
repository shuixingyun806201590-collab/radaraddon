package com.verr1.taov.util;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

public class NbtUtils {
   public static byte[] compressCompoundTag(CompoundTag tag) throws IOException {
      ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();

      try (DataOutputStream dataOutputStream = new DataOutputStream(byteArrayOutputStream)) {
         NbtIo.m_128941_(tag, dataOutputStream);
      }

      ByteArrayOutputStream var10 = new ByteArrayOutputStream();

      try (GZIPOutputStream gzipOutputStream = new GZIPOutputStream(var10)) {
         gzipOutputStream.write(byteArrayOutputStream.toByteArray());
      }

      return var10.toByteArray();
   }

   public static CompoundTag decompressCompoundTag(byte[] compressedData) throws IOException {
      ByteArrayInputStream compressedStream = new ByteArrayInputStream(compressedData);
      ByteArrayOutputStream decompressedStream = new ByteArrayOutputStream();

      try (GZIPInputStream gzipInputStream = new GZIPInputStream(compressedStream)) {
         byte[] buffer = new byte[1024];

         int len;
         while ((len = gzipInputStream.read(buffer)) > 0) {
            decompressedStream.write(buffer, 0, len);
         }
      }

      ByteArrayInputStream var11 = new ByteArrayInputStream(decompressedStream.toByteArray());

      CompoundTag var13;
      try (DataInputStream var12 = new DataInputStream(var11)) {
         var13 = NbtIo.m_128928_(var12);
      }

      return var13;
   }

   public static CompoundTag compress(CompoundTag tag) throws IOException {
      byte[] zipped = compressCompoundTag(tag);
      CompoundTag zip = new CompoundTag();
      zip.m_128382_("zip", zipped);
      return zip;
   }

   public static CompoundTag decompress(CompoundTag tag) throws IOException {
      byte[] zip = tag.m_128463_("zip");
      return decompressCompoundTag(zip);
   }
}
