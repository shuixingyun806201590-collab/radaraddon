package com.yourname.radaraddon.deadlystrike.v2;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** A portable package is a zip of the manifest and, for a full blueprint, the hull. */
public final class DsAiPackage {
	private DsAiPackage() {
	}

	public static byte[] write(DsAiAsset asset, byte[] hull) throws IOException {
		if (asset == null) {
			throw new IOException("asset");
		}
		ByteArrayOutputStream raw = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(raw)) {
			put(zip, "manifest.txt", DsAssetCodec.encode(asset).getBytes(StandardCharsets.UTF_8));
			if (hull != null && hull.length > 0) {
				put(zip, "hull.bin", hull);
			}
		}
		return raw.toByteArray();
	}

	public static DsAssetResult read(DsAssetRepository repo, DsForkLedger forks, String actor, String repository,
			byte[] zip, String requestId, boolean anotherCopy) throws IOException {
        return read(repo, forks, actor, repository, zip, requestId, anotherCopy, null);
    }
    public static DsAssetResult read(DsAssetRepository repo, DsForkLedger forks, String actor, String repository,
            byte[] zip, String requestId, boolean anotherCopy, DsHullValidator validator) throws IOException {
        if (repo == null || zip == null || zip.length == 0 || zip.length > DsAssetLimits.MAX_BYTES) {
			return new DsAssetResult("REJECTED", null, requestId);
		}
        if (actor == null || actor.isBlank() || repository == null || repository.isBlank()
                || requestId == null || requestId.isBlank() || requestId.length() > 256)
            return new DsAssetResult("REJECTED", null, requestId);
        // Namespace receipts independently of caller-supplied request IDs.
        String owner = DsAssetCodec.hash(actor + "\0" + repository);
        String receipt = "import:" + owner + ":" + DsAssetCodec.hash(requestId);
        String source = DsBlueprintService.sha(zip);
        String payload = DsAssetCodec.hash(source + "\n" + anotherCopy);
        DsAssetResult replay = repo.replay(receipt, payload);
        if (replay != null) return new DsAssetResult(replay.code, replay.asset, requestId);
        Parsed parsed = parse(zip);
        if (parsed == null || !DsModuleCompiler.compile(parsed.asset.brain).ok())
            return new DsAssetResult("REJECTED", null, requestId);
        // This package format carries built-ins only: an external dependency would be missing in an empty library.
        for (DsAssetRef dep : parsed.asset.dependencies) {
            if (DsModuleDefinition.find(dep.assetId, dep.revision) == null)
                return new DsAssetResult("MISSING_DEP", null, requestId);
        }
        String identity = owner + "\n" + source + (anotherCopy ? "\n" + requestId : "");
        String assetId = "radaraddon:imp_" + DsAssetCodec.hash(identity);
        DsAiAsset incoming = parsed.asset;
        if ("FULL".equals(incoming.kind) && validator != null && !validator.valid(parsed.hull))
            return new DsAssetResult("REJECTED", null, requestId);
        DsAiAsset stored = new DsAiAsset(DsAiAsset.SCHEMA, new DsAssetRef(assetId, 1), incoming.displayName,
                incoming.brain, incoming.dependencies, "", incoming.kind, incoming.hullHash);
        DsAssetResult saved = repo.importOnce(stored, receipt, payload, parsed.hull);
        return new DsAssetResult(saved.code, saved.asset, requestId);
    }

    public static DsAssetResult replayImport(DsAssetRepository repo, String actor, String repository,
            String request, String sourceHash) throws IOException {
        if (sourceHash == null || !sourceHash.matches("[a-f0-9]{64}")) return null;
        String owner = DsAssetCodec.hash(actor + "\0" + repository);
        DsAssetResult result = repo.replay("import:" + owner + ":" + DsAssetCodec.hash(request),
                DsAssetCodec.hash(sourceHash + "\nfalse"));
        return result == null ? null : new DsAssetResult(result.code, result.asset, request);
    }

	private static Parsed parse(byte[] zip) throws IOException {
		Set<String> names = new HashSet<>();
		String manifest = null;
		byte[] hull = null;
		int entries = 0;
		int uncompressed = 0;
		try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
			ZipEntry entry;
			while ((entry = in.getNextEntry()) != null) {
				entries++;
				if (entries > DsAssetLimits.MAX_ZIP_ENTRIES || entry.isDirectory()) {
					return null;
				}
				String name = entry.getName();
				if (name == null || name.contains("..") || name.startsWith("/") || name.indexOf('\\') >= 0 || !names.add(name)) {
					return null;
				}
				if (!"manifest.txt".equals(name) && !"hull.bin".equals(name)) {
					return null;
				}
				byte[] data = in.readNBytes(DsAssetLimits.MAX_BYTES + 1);
				if (data.length > DsAssetLimits.MAX_BYTES) {
					return null;
				}
				uncompressed += data.length;
				if (uncompressed > DsAssetLimits.MAX_BYTES || (zip.length > 0 && uncompressed / zip.length > 16 && uncompressed > 1024)) {
					return null;
				}
				if ("manifest.txt".equals(name)) {
					manifest = new String(data, StandardCharsets.UTF_8);
				} else {
					hull = data;
				}
			}
		}
		DsAiAsset asset = manifest == null ? null : DsAssetCodec.decode(manifest);
		if (asset == null) {
			return null;
		}
		if (!"FULL".equals(asset.kind) && hull != null) return null;
		if ("FULL".equals(asset.kind) && (hull == null || !asset.hullHash.equals(DsBlueprintService.sha(hull)))) {
			return null;
		}
		return new Parsed(asset, hull);
	}

	private static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
		zip.putNextEntry(new ZipEntry(name));
		zip.write(data);
		zip.closeEntry();
	}

	private static final class Parsed {
		final DsAiAsset asset;
		final byte[] hull;

		Parsed(DsAiAsset asset, byte[] hull) {
			this.asset = asset;
			this.hull = hull;
		}
	}
}
