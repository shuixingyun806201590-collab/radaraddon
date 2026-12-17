package com.yourname.radaraddon.world;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

/** Only the temporary level.dat. Standard gzip and Minecraft NBT, synchronous
 * finish and error propagation. The caller retains safeReplaceFile and backups. */
public final class LevelMetadataGzip extends GZIPOutputStream {
    LevelMetadataGzip(OutputStream output) throws IOException {
        super(output, 32768);
        def.setLevel(Deflater.BEST_SPEED);
    }

    public static void write(CompoundTag tag, File file) throws IOException {
        try (FileOutputStream raw = new FileOutputStream(file);
             DataOutputStream data = new DataOutputStream(
                     new BufferedOutputStream(new LevelMetadataGzip(raw), 32768))) {
            NbtIo.write(tag, data);
        }
    }
}
