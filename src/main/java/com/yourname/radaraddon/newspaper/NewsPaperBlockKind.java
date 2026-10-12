package com.yourname.radaraddon.newspaper;

/** 报纸版面块种类。顶层 enum，勿塞进 Screen。 */
public enum NewsPaperBlockKind {
    HEADLINE,
    SUBHEAD,
    BODY,
    IMAGE,
    AD,
    PULLQUOTE,
    BYLINE,
    TICKER,
    BOX,
    RULE;

    public static NewsPaperBlockKind parse(String raw) {
        if (raw == null || raw.isBlank()) return BODY;
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (Exception ignored) {
            return BODY;
        }
    }

    public String label() {
        return switch (this) {
            case HEADLINE -> "头条";
            case SUBHEAD -> "副题";
            case BODY -> "正文";
            case IMAGE -> "插图";
            case AD -> "广告";
            case PULLQUOTE -> "引语";
            case BYLINE -> "署名";
            case TICKER -> "滚动条";
            case BOX -> "边栏";
            case RULE -> "分隔线";
        };
    }

    public NewsPaperBlockKind next() {
        NewsPaperBlockKind[] all = values();
        return all[(ordinal() + 1) % all.length];
    }
}
