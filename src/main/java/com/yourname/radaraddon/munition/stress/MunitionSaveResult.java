package com.yourname.radaraddon.munition.stress;

/** Pairing outcome. generationNotNewer counts matched rows whose after generation did not increase. */
public record MunitionSaveResult(int before, int after, int matched, int missing, int extra, int changed,
        int generationNotNewer, int duplicate) {
    public String line(int quarantine) {
        return "MUNSAVE before=" + before + " after=" + after + " matched=" + matched
                + " missing=" + missing + " extra=" + extra + " changed=" + changed
                + " genNotNewer=" + generationNotNewer + " duplicate=" + duplicate
                + " quarantine=" + quarantine;
    }
}
