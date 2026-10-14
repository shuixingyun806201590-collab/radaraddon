package com.yourname.radaraddon.guidance.aam;

/** 一拍红外观测的判定码和原因文本。独立顶层类，网络回执直接用。 */
public final class IrObserveResult {
    public final int code;
    public final String detail;

    public IrObserveResult(int code, String detail) {
        this.code = code;
        this.detail = detail == null ? "" : detail;
    }
}
