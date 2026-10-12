package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintSchematicNotes;
import com.yourname.radaraddon.blueprint.BlueprintShipAnalysis;

import java.util.Arrays;

/** Clone preview RGB/maps + analysis + notes from a blueprint for network snapshots. */
public final class ShipYardPreviewData {

    public final byte[] top;
    public final byte[] side;
    public final byte[] front;
    public final byte[] back;
    public final byte[] topElev;
    public final byte[] sideElev;
    public final byte[] topLayer;
    public final byte[] sideLayer;
    public final byte[] notes;
    public final String analysis;
    public final String listingDraft;

    private ShipYardPreviewData(byte[] top, byte[] side, byte[] front, byte[] back,
                                byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                                byte[] notes, String analysis, String listingDraft) {
        this.top = top;
        this.side = side;
        this.front = front;
        this.back = back;
        this.topElev = topElev;
        this.sideElev = sideElev;
        this.topLayer = topLayer;
        this.sideLayer = sideLayer;
        this.notes = notes == null ? new byte[0] : notes;
        this.analysis = analysis == null ? "" : analysis;
        this.listingDraft = listingDraft == null ? "" : listingDraft;
    }

    public static ShipYardPreviewData of(AircraftBlueprint bp) {
        int rgbN = ShipYardSnapshot.PREVIEW_RGB_BYTES;
        int mapN = ShipYardSnapshot.PREVIEW_MAP_BYTES;
        byte[] emptyRgb = new byte[rgbN];
        byte[] emptyElev = new byte[mapN];
        Arrays.fill(emptyElev, (byte) 0xFF);
        byte[] emptyLayer = new byte[mapN];
        if (bp == null) {
            return new ShipYardPreviewData(emptyRgb, emptyRgb.clone(), emptyRgb.clone(), emptyRgb.clone(),
                    emptyElev, emptyElev.clone(), emptyLayer, emptyLayer.clone(), new byte[0], "", "");
        }
        bp.ensurePreview();
        BlueprintShipAnalysis an = BlueprintShipAnalysis.analyze(bp);
        String packed = an.summary;
        if (an.detail != null && !an.detail.isEmpty()) {
            packed = an.summary + "\n---\n" + an.detail;
        }
        packed = ShipYardSnapshot.clampUtf(packed, 2000);
        byte[] noteBytes = bp.notes == null || bp.notes.isEmpty()
                ? new byte[0] : bp.notes.toCompressedBytes();
        return new ShipYardPreviewData(
                cloneRgb(bp.previewTopRgb, emptyRgb),
                cloneRgb(bp.previewSideRgb, emptyRgb),
                cloneRgb(bp.previewEndRgb, emptyRgb),
                cloneRgb(bp.previewBackRgb, emptyRgb),
                cloneMap(bp.previewTopElev, emptyElev, true),
                cloneMap(bp.previewSideElev, emptyElev, true),
                cloneMap(bp.previewTopLayer, emptyLayer, false),
                cloneMap(bp.previewSideLayer, emptyLayer, false),
                noteBytes,
                packed,
                an.listingDraft
        );
    }

    /** 列表快照用：只要尺寸/分析，不带 RGB。避免 /myship 一包塞进全市场预览而超限。 */
    public static ShipYardPreviewData metaOnly(AircraftBlueprint bp) {
        int rgbN = ShipYardSnapshot.PREVIEW_RGB_BYTES;
        int mapN = ShipYardSnapshot.PREVIEW_MAP_BYTES;
        byte[] emptyRgb = new byte[rgbN];
        byte[] emptyElev = new byte[mapN];
        Arrays.fill(emptyElev, (byte) 0xFF);
        byte[] emptyLayer = new byte[mapN];
        if (bp == null) {
            return new ShipYardPreviewData(emptyRgb, emptyRgb.clone(), emptyRgb.clone(), emptyRgb.clone(),
                    emptyElev, emptyElev.clone(), emptyLayer, emptyLayer.clone(), new byte[0], "", "");
        }
        BlueprintShipAnalysis an = BlueprintShipAnalysis.analyze(bp);
        String packed = an.summary;
        if (an.detail != null && !an.detail.isEmpty()) {
            packed = an.summary + "\n---\n" + an.detail;
        }
        packed = ShipYardSnapshot.clampUtf(packed, 2000);
        String draft = ShipYardSnapshot.clampUtf(an.listingDraft, 120);
        return new ShipYardPreviewData(emptyRgb, emptyRgb.clone(), emptyRgb.clone(), emptyRgb.clone(),
                emptyElev, emptyElev.clone(), emptyLayer.clone(), emptyLayer.clone(),
                new byte[0], packed, draft);
    }

    public static ShipYardPreviewData fromPack(ShipYardSnapshot.PreviewPack p, String analysis) {
        int rgbN = ShipYardSnapshot.PREVIEW_RGB_BYTES;
        int mapN = ShipYardSnapshot.PREVIEW_MAP_BYTES;
        byte[] emptyRgb = new byte[rgbN];
        byte[] emptyElev = new byte[mapN];
        Arrays.fill(emptyElev, (byte) 0xFF);
        byte[] emptyLayer = new byte[mapN];
        if (p == null) {
            return new ShipYardPreviewData(emptyRgb, emptyRgb.clone(), emptyRgb.clone(), emptyRgb.clone(),
                    emptyElev, emptyElev.clone(), emptyLayer, emptyLayer.clone(), new byte[0],
                    analysis == null ? "" : analysis, "");
        }
        return new ShipYardPreviewData(
                cloneRgb(p.top(), emptyRgb),
                cloneRgb(p.side(), emptyRgb),
                cloneRgb(p.front(), emptyRgb),
                cloneRgb(p.back(), emptyRgb),
                cloneMap(p.topElev(), emptyElev, true),
                cloneMap(p.sideElev(), emptyElev, true),
                cloneMap(p.topLayer(), emptyLayer, false),
                cloneMap(p.sideLayer(), emptyLayer, false),
                p.notes() == null ? new byte[0] : p.notes(),
                analysis == null ? "" : analysis,
                "");
    }

    public static boolean isBlankRgb(byte[] rgb) {
        if (rgb == null || rgb.length != ShipYardSnapshot.PREVIEW_RGB_BYTES) return true;
        int n = Math.min(rgb.length, 256);
        for (int i = 0; i < n; i++) {
            if (rgb[i] != 0) return false;
        }
        return true;
    }

    public BlueprintSchematicNotes notesObj() {
        return BlueprintSchematicNotes.fromCompressedBytes(notes);
    }

    private static byte[] cloneRgb(byte[] src, byte[] empty) {
        if (src == null || src.length != empty.length) return empty.clone();
        return src.clone();
    }

    private static byte[] cloneMap(byte[] src, byte[] empty, boolean elevFill) {
        if (src == null || src.length != empty.length) {
            byte[] out = empty.clone();
            if (elevFill) Arrays.fill(out, (byte) 0xFF);
            return out;
        }
        return src.clone();
    }
}
