package com.yourname.radaraddon.deadlystrike.v2;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Reads block ids and saved ds* flags out of a schematic. It does not look at the file name. */
public final class DsNbtTokens {
	private DsNbtTokens() {
	}

	public static List<String> read(byte[] bytes) throws IOException {
		if (bytes == null || bytes.length < 3) {
			return List.of();
		}
		byte[] raw = bytes;
		if ((bytes[0] & 0xFF) == 0x1F && (bytes[1] & 0xFF) == 0x8B) {
			try (java.util.zip.GZIPInputStream gzip = new java.util.zip.GZIPInputStream(new ByteArrayInputStream(bytes))) {
				raw = gzip.readAllBytes();
			}
		}
		DataInputStream in = new DataInputStream(new ByteArrayInputStream(raw));
		int type = in.readUnsignedByte();
		readString(in);
		List<String> out = new ArrayList<>();
		walk(in, type, "", out);
		return List.copyOf(out);
	}

	private static void walk(DataInputStream in, int type, String name, List<String> out) throws IOException {
		if (type == 1) {
			int value = in.readByte();
			if (name.startsWith("ds") && value != 0) {
				out.add("flag:" + name);
			}
			return;
		}
		if (type == 8) {
			String value = readString(in);
			if ("id".equals(name) && (value.startsWith("radaraddon:") || value.startsWith("taov_core:"))) {
				out.add("block:" + value);
			}
			return;
		}
		if (type == 10) {
			while (true) {
				int child = in.readUnsignedByte();
				if (child == 0) {
					return;
				}
				walk(in, child, readString(in), out);
			}
		}
		if (type == 9) {
			int child = in.readUnsignedByte();
			int count = in.readInt();
			if (count < 0 || count > 1_000_000) {
				throw new IOException("list");
			}
			for (int i = 0; i < count; i++) {
				walk(in, child, name, out);
			}
			return;
		}
		skip(in, type);
	}

	private static void skip(DataInputStream in, int type) throws IOException {
		switch (type) {
			case 2 -> in.skipNBytes(2);
			case 3, 5 -> in.skipNBytes(4);
			case 4, 6 -> in.skipNBytes(8);
			case 7 -> in.skipNBytes(Integer.toUnsignedLong(in.readInt()));
			case 8 -> readString(in);
			case 11 -> in.skipNBytes(Integer.toUnsignedLong(in.readInt()) * 4L);
			case 12 -> in.skipNBytes(Integer.toUnsignedLong(in.readInt()) * 8L);
			default -> throw new IOException("nbt " + type);
		}
	}

	private static String readString(DataInputStream in) throws IOException {
		int length = in.readUnsignedShort();
		byte[] data = new byte[length];
		in.readFully(data);
		return new String(data, java.nio.charset.StandardCharsets.UTF_8);
	}
}
