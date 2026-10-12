package com.yourname.radaraddon.radionet;

import java.util.ArrayList;
import java.util.List;

/** ATP 3-09.30 风格预制语。id 短码，收件箱拼中文。 */
public final class RadioNetPhrases {

    public static final String G_ENGAGE = "eng";
    public static final String G_TGT = "tgt";
    public static final String G_CTRL = "ctl";
    public static final String G_AIR = "air";
    public static final String G_SPOT = "spt";
    public static final String G_ACK = "ack";
    public static final String G_L9 = "l9";

    public static final List<RadioNetPhrase> ALL = List.of(
            new RadioNetPhrase("adj", "校正射击 ADJUST FIRE", "ADJUST FIRE", G_ENGAGE),
            new RadioNetPhrase("ffe", "效力射 FIRE FOR EFFECT", "FIRE FOR EFFECT", G_ENGAGE),
            new RadioNetPhrase("sup", "压制 SUPPRESS", "SUPPRESS", G_ENGAGE),
            new RadioNetPhrase("imm", "紧急压制 IMMEDIATE SUPPRESSION", "IMMEDIATE SUPPRESSION", G_ENGAGE),
            new RadioNetPhrase("ismk", "紧急发烟 IMMEDIATE SMOKE", "IMMEDIATE SMOKE", G_ENGAGE),
            new RadioNetPhrase("dc", "危险接近 DANGER CLOSE", "DANGER CLOSE", G_ENGAGE),
            new RadioNetPhrase("inf", "目标：步兵", "TROOPS IN OPEN", G_TGT),
            new RadioNetPhrase("arm", "目标：装甲", "ARMOR", G_TGT),
            new RadioNetPhrase("shp", "目标：舰艇", "SHIP", G_TGT),
            new RadioNetPhrase("arty", "目标：炮兵", "ARTILLERY", G_TGT),
            new RadioNetPhrase("bkr", "目标：工事", "BUNKER", G_TGT),
            new RadioNetPhrase("cnv", "目标：车队", "CONVOY", G_TGT),
            new RadioNetPhrase("exp", "目标：暴露人员", "PERSONNEL EXPOSED", G_TGT),
            new RadioNetPhrase("fwr", "就绪即打 FIRE WHEN READY", "FIRE WHEN READY", G_CTRL),
            new RadioNetPhrase("amc", "听我口令 AT MY COMMAND", "AT MY COMMAND", G_CTRL),
            new RadioNetPhrase("cas", "近距空援 CAS", "CAS", G_AIR),
            new RadioNetPhrase("airi", "紧急空中 IMMEDIATE", "IMMEDIATE", G_AIR),
            new RadioNetPhrase("spot", "敌情通报 SPOTREP", "SPOTREP", G_SPOT),
            new RadioNetPhrase("mov", "目标运动中", "MOVING", G_SPOT),
            new RadioNetPhrase("stat", "目标静止", "STATIONARY", G_SPOT),
            new RadioNetPhrase("n", "方向北", "NORTH", G_SPOT),
            new RadioNetPhrase("s", "方向南", "SOUTH", G_SPOT),
            new RadioNetPhrase("e", "方向东", "EAST", G_SPOT),
            new RadioNetPhrase("w", "方向西", "WEST", G_SPOT),
            new RadioNetPhrase("ip", "IP 起始点", "IP", G_L9),
            new RadioNetPhrase("hdg", "航向", "HEADING", G_L9),
            new RadioNetPhrase("rng", "距离", "DISTANCE", G_L9),
            new RadioNetPhrase("elv", "标高", "ELEVATION", G_L9),
            new RadioNetPhrase("lzr", "标记：激光", "LASER", G_L9),
            new RadioNetPhrase("vis", "标记：目视", "VISUAL", G_L9),
            new RadioNetPhrase("fnd", "友军位置", "FRIENDLIES", G_L9),
            new RadioNetPhrase("egr", "脱离方向", "EGRESS", G_L9),
            new RadioNetPhrase("wilco", "照办 WILCO", "WILCO", G_ACK),
            new RadioNetPhrase("roger", "收到 ROGER", "ROGER", G_ACK),
            new RadioNetPhrase("unable", "无法执行 UNABLE", "UNABLE", G_ACK),
            new RadioNetPhrase("say", "请再说 SAY AGAIN", "SAY AGAIN", G_ACK)
    );

    private RadioNetPhrases() {}

    public static RadioNetPhrase byId(String id) {
        if (id == null || id.isBlank()) return null;
        for (RadioNetPhrase p : ALL) {
            if (p.id.equals(id)) return p;
        }
        return null;
    }

    public static List<String> groupsFor(int mission) {
        return switch (mission) {
            case RadioCallSnap.AIR -> List.of(G_L9, G_TGT, G_AIR);
            case RadioCallSnap.SPOT -> List.of(G_SPOT, G_TGT);
            default -> List.of(G_TGT, G_ENGAGE, G_CTRL);
        };
    }

    public static String groupTitle(String group) {
        return switch (group == null ? "" : group) {
            case G_ENGAGE -> "交战";
            case G_TGT -> "目标描述";
            case G_CTRL -> "控制";
            case G_AIR -> "空中";
            case G_SPOT -> "SPOTREP";
            case G_L9 -> "九号精简";
            case G_ACK -> "回执";
            default -> "预制语";
        };
    }

    public static List<RadioNetPhrase> byGroup(String group) {
        List<RadioNetPhrase> out = new ArrayList<>();
        if (group == null) return out;
        for (RadioNetPhrase p : ALL) {
            if (group.equals(p.group)) out.add(p);
        }
        return out;
    }

    public static boolean containsId(String csv, String id) {
        if (csv == null || id == null || id.isBlank()) return false;
        for (String part : csv.split(",")) {
            if (id.equals(part.trim())) return true;
        }
        return false;
    }

    public static String format(String csv) {
        if (csv == null || csv.isBlank()) return "";
        List<String> out = new ArrayList<>();
        for (String part : csv.split(",")) {
            RadioNetPhrase p = byId(part.trim());
            if (p != null) out.add(p.zh);
        }
        return String.join(" · ", out);
    }

    public static String formatGroup(String csv, String group) {
        if (csv == null || csv.isBlank()) return "";
        List<String> out = new ArrayList<>();
        for (String part : csv.split(",")) {
            RadioNetPhrase p = byId(part.trim());
            if (p != null && group.equals(p.group)) out.add(p.zh);
        }
        return String.join(" · ", out);
    }
}
