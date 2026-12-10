package com.yourname.radaraddon.client.hmd;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.util.Mth;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 机载 HUD 尺寸 / 位置 / 颜色，客户端 {@code config/radaraddon/hmd_hud.json}。
 */
public final class HudLayoutPrefs {

    public static final int MIN_RADAR_W = 120;
    public static final int MIN_RADAR_H = 116;
    public static final int MAX_RADAR_W = 640;
    public static final int MAX_RADAR_H = 480;

    public static final int DEF_PHOS = 0xFF3CFF6A;
    public static final int DEF_AMBER = 0xFFE8A830;
    public static final int DEF_CUE = 0xFFE8D040;
    public static final int DEF_FRIEND = 0xFF3D8BFF;
    public static final int DEF_MISSILE = 0xFFFF4040;

    public enum Piece {
        MASTER("主色", false, null),
        RADAR("雷达框", true, null),
        IAS("IAS带", true, "tape"),
        ALT("高度带", true, "tape"),
        HEADING("航向带", true, "heading"),
        STORES("挂架条", true, "stores"),
        INFO("目标读数", true, "info"),
        RWR("RWR环", true, "rwr"),
        FOOTER("底栏", true, null),
        CROSS("准星", false, "cross"),
        LADDER("姿态仪", false, "ladder"),
        TDBOX("目标框", false, "tdBox"),
        HMSGATE("头瞄框", false, "hmsGate"),
        WSOSLAVE("雷达从属框", true, "wsoSlave"),
        WSOARM("ARM环", true, "wsoArm"),
        WSOCCRP("投弹窗", true, "wsoCcrp"),
        WSOMAP("GPS图", true, null);

        public final String label;
        public final boolean movable;
        public final String scaleId;

        Piece(String label, boolean movable, String scaleId) {
            this.label = label;
            this.movable = movable;
            this.scaleId = scaleId;
        }
    }

    public static final class Data {
        public int targetDomainFilter;
        public int targetSizeFilter;
        public int radarW;
        public int radarH;
        public int radarX = Integer.MIN_VALUE;
        public int radarY = Integer.MIN_VALUE;
        public boolean radarPlaced;
        public float tape = 1f;
        public float heading = 1f;
        public float tdBox = 1f;
        public float rwr = 1f;
        public float stores = 1f;
        public float cross = 1f;
        public float info = 1f;
        public float ladder = 1f;
        public float hmsGate = 1f;
        public float wsoSlave = 1f;
        public float wsoArm = 1f;
        public float wsoCcrp = 1f;

        public boolean iasPlaced;
        public int iasX, iasY;
        public boolean altPlaced;
        public int altX, altY;
        public boolean headingPlaced;
        public int headingX, headingY;
        public boolean storesPlaced;
        public int storesX, storesY;
        public boolean infoPlaced;
        public int infoX, infoY;
        public boolean rwrPlaced;
        public int rwrX, rwrY;
        public boolean footerPlaced;
        public int footerX, footerY;
        public boolean wsoSlavePlaced;
        public int wsoSlaveX, wsoSlaveY;
        public boolean wsoArmPlaced;
        public int wsoArmX, wsoArmY;
        public boolean wsoCcrpPlaced;
        public int wsoCcrpX, wsoCcrpY;
        public boolean wsoMapPlaced;
        public int wsoMapX, wsoMapY, wsoMapW, wsoMapH;

        public int phos;
        public int amber;
        public int cue;
        public int friend;
        public int missile;
        public int radarColor;
        public int iasColor;
        public int altColor;
        public int headingColor;
        public int storesColor;
        public int infoColor;
        public int rwrColor;
        public int footerColor;
        public int crossColor;
        public int ladderColor;
        public int tdBoxColor;
        public int hmsGateColor;
        public int wsoSlaveColor;
        public int wsoArmColor;
        public int wsoCcrpColor;
        public int wsoMapColor;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Data data;

    private HudLayoutPrefs() {}

    public static Data get() {
        if (data == null) load();
        return data;
    }

    public static float tape() {
        return clampScale(get().tape);
    }

    public static float heading() {
        return clampScale(get().heading);
    }

    public static float tdBox() {
        return clampScale(get().tdBox);
    }

    public static float rwr() {
        return clampScale(get().rwr);
    }

    public static float stores() {
        return clampScale(get().stores);
    }

    public static float cross() {
        return clampScale(get().cross);
    }

    public static float info() {
        return clampScale(get().info);
    }

    public static float ladder() {
        return clampScale(get().ladder);
    }

    public static float hmsGate() {
        return clampScale(get().hmsGate);
    }

    public static float clampScale(float v) {
        if (!Float.isFinite(v)) return 1f;
        return Mth.clamp(v, 0.50f, 2.00f);
    }

    public static void setScale(String id, float v) {
        Data d = get();
        float s = clampScale(v);
        switch (id) {
            case "tape" -> d.tape = s;
            case "heading" -> d.heading = s;
            case "tdBox" -> d.tdBox = s;
            case "rwr" -> d.rwr = s;
            case "stores" -> d.stores = s;
            case "cross" -> d.cross = s;
            case "info" -> d.info = s;
            case "ladder" -> d.ladder = s;
            case "hmsGate" -> d.hmsGate = s;
            case "wsoSlave" -> d.wsoSlave = s;
            case "wsoArm" -> d.wsoArm = s;
            case "wsoCcrp" -> d.wsoCcrp = s;
            default -> {
            }
        }
    }

    public static float scaleOf(Piece p) {
        if (p == null || p.scaleId == null) return 1f;
        return clampScale(switch (p.scaleId) {
            case "tape" -> get().tape;
            case "heading" -> get().heading;
            case "tdBox" -> get().tdBox;
            case "rwr" -> get().rwr;
            case "stores" -> get().stores;
            case "cross" -> get().cross;
            case "info" -> get().info;
            case "ladder" -> get().ladder;
            case "hmsGate" -> get().hmsGate;
            case "wsoSlave" -> get().wsoSlave;
            case "wsoArm" -> get().wsoArm;
            case "wsoCcrp" -> get().wsoCcrp;
            default -> 1f;
        });
    }

    public static void applyRadarBox(int x, int y, int w, int h) {
        Data d = get();
        d.radarX = x;
        d.radarY = y;
        d.radarW = w;
        d.radarH = h;
        d.radarPlaced = true;
    }

    public static void setRadarSize(int w, int h) {
        Data d = get();
        d.radarW = Mth.clamp(w, MIN_RADAR_W, MAX_RADAR_W);
        d.radarH = Mth.clamp(h, MIN_RADAR_H, MAX_RADAR_H);
    }

    public static void setWsoMapSize(int w, int h) {
        Data d = get();
        d.wsoMapW = Mth.clamp(w, MIN_RADAR_W, MAX_RADAR_W);
        d.wsoMapH = Mth.clamp(h, MIN_RADAR_H, MAX_RADAR_H);
    }

    public static void applyWsoMapBox(int x, int y, int w, int h) {
        Data d = get();
        d.wsoMapX = x;
        d.wsoMapY = y;
        d.wsoMapW = w;
        d.wsoMapH = h;
        d.wsoMapPlaced = true;
    }

    public static int mapW() {
        int w = get().wsoMapW;
        return w > 0 ? w : MIN_RADAR_W;
    }

    public static int mapH() {
        int h = get().wsoMapH;
        return h > 0 ? h : MIN_RADAR_H;
    }

    public static void setPiecePos(Piece p, int x, int y) {
        Data d = get();
        switch (p) {
            case RADAR -> {
                int w = d.radarW > 0 ? d.radarW : MIN_RADAR_W;
                int h = d.radarH > 0 ? d.radarH : MIN_RADAR_H;
                applyRadarBox(x, y, w, h);
            }
            case IAS -> {
                d.iasX = x;
                d.iasY = y;
                d.iasPlaced = true;
            }
            case ALT -> {
                d.altX = x;
                d.altY = y;
                d.altPlaced = true;
            }
            case HEADING -> {
                d.headingX = x;
                d.headingY = y;
                d.headingPlaced = true;
            }
            case STORES -> {
                d.storesX = x;
                d.storesY = y;
                d.storesPlaced = true;
            }
            case INFO -> {
                d.infoX = x;
                d.infoY = y;
                d.infoPlaced = true;
            }
            case RWR -> {
                d.rwrX = x;
                d.rwrY = y;
                d.rwrPlaced = true;
            }
            case FOOTER -> {
                d.footerX = x;
                d.footerY = y;
                d.footerPlaced = true;
            }
            case WSOSLAVE -> {
                d.wsoSlaveX = x;
                d.wsoSlaveY = y;
                d.wsoSlavePlaced = true;
            }
            case WSOARM -> {
                d.wsoArmX = x;
                d.wsoArmY = y;
                d.wsoArmPlaced = true;
            }
            case WSOCCRP -> {
                d.wsoCcrpX = x;
                d.wsoCcrpY = y;
                d.wsoCcrpPlaced = true;
            }
            case WSOMAP -> {
                int w = d.wsoMapW > 0 ? d.wsoMapW : MIN_RADAR_W;
                int h = d.wsoMapH > 0 ? d.wsoMapH : MIN_RADAR_H;
                applyWsoMapBox(x, y, w, h);
            }
            default -> {
            }
        }
    }

    public static boolean placed(Piece p) {
        Data d = get();
        return switch (p) {
            case RADAR -> d.radarPlaced;
            case IAS -> d.iasPlaced;
            case ALT -> d.altPlaced;
            case HEADING -> d.headingPlaced;
            case STORES -> d.storesPlaced;
            case INFO -> d.infoPlaced;
            case RWR -> d.rwrPlaced;
            case FOOTER -> d.footerPlaced;
            case WSOSLAVE -> d.wsoSlavePlaced;
            case WSOARM -> d.wsoArmPlaced;
            case WSOCCRP -> d.wsoCcrpPlaced;
            case WSOMAP -> d.wsoMapPlaced;
            default -> false;
        };
    }

    public static int posX(Piece p) {
        Data d = get();
        return switch (p) {
            case RADAR -> d.radarX;
            case IAS -> d.iasX;
            case ALT -> d.altX;
            case HEADING -> d.headingX;
            case STORES -> d.storesX;
            case INFO -> d.infoX;
            case RWR -> d.rwrX;
            case FOOTER -> d.footerX;
            case WSOSLAVE -> d.wsoSlaveX;
            case WSOARM -> d.wsoArmX;
            case WSOCCRP -> d.wsoCcrpX;
            case WSOMAP -> d.wsoMapX;
            default -> 0;
        };
    }

    public static int posY(Piece p) {
        Data d = get();
        return switch (p) {
            case RADAR -> d.radarY;
            case IAS -> d.iasY;
            case ALT -> d.altY;
            case HEADING -> d.headingY;
            case STORES -> d.storesY;
            case INFO -> d.infoY;
            case RWR -> d.rwrY;
            case FOOTER -> d.footerY;
            case WSOSLAVE -> d.wsoSlaveY;
            case WSOARM -> d.wsoArmY;
            case WSOCCRP -> d.wsoCcrpY;
            case WSOMAP -> d.wsoMapY;
            default -> 0;
        };
    }

    public static int phos() {
        return opaqueOr(get().phos, DEF_PHOS);
    }

    public static int amber() {
        return opaqueOr(get().amber, DEF_AMBER);
    }

    public static int cue() {
        return opaqueOr(get().cue, DEF_CUE);
    }

    public static int friend() {
        int v = opaqueOr(get().friend, DEF_FRIEND);
        // 旧默认青改蓝
        if ((v & 0x00FFFFFF) == 0x00F4FF) return DEF_FRIEND;
        return v;
    }

    public static int missile() {
        return opaqueOr(get().missile, DEF_MISSILE);
    }

    public static int colorOf(Piece p) {
        if (p == null || p == Piece.MASTER) return phos();
        int raw = rawColor(p);
        if (raw == 0) {
            if (p == Piece.TDBOX) return cue();
            return phos();
        }
        return opaqueOr(raw, phos());
    }

    public static int rawColor(Piece p) {
        Data d = get();
        return switch (p) {
            case MASTER -> d.phos;
            case RADAR -> d.radarColor;
            case IAS -> d.iasColor;
            case ALT -> d.altColor;
            case HEADING -> d.headingColor;
            case STORES -> d.storesColor;
            case INFO -> d.infoColor;
            case RWR -> d.rwrColor;
            case FOOTER -> d.footerColor;
            case CROSS -> d.crossColor;
            case LADDER -> d.ladderColor;
            case TDBOX -> d.tdBoxColor;
            case HMSGATE -> d.hmsGateColor;
            case WSOSLAVE -> d.wsoSlaveColor;
            case WSOARM -> d.wsoArmColor;
            case WSOCCRP -> d.wsoCcrpColor;
            case WSOMAP -> d.wsoMapColor;
        };
    }

    public static void setColor(Piece p, int rgb) {
        Data d = get();
        int v = rgb == 0 ? 0 : opaqueOr(rgb, DEF_PHOS);
        switch (p) {
            case MASTER -> d.phos = v;
            case RADAR -> d.radarColor = v;
            case IAS -> d.iasColor = v;
            case ALT -> d.altColor = v;
            case HEADING -> d.headingColor = v;
            case STORES -> d.storesColor = v;
            case INFO -> d.infoColor = v;
            case RWR -> d.rwrColor = v;
            case FOOTER -> d.footerColor = v;
            case CROSS -> d.crossColor = v;
            case LADDER -> d.ladderColor = v;
            case TDBOX -> d.tdBoxColor = v;
            case HMSGATE -> d.hmsGateColor = v;
            case WSOSLAVE -> d.wsoSlaveColor = v;
            case WSOARM -> d.wsoArmColor = v;
            case WSOCCRP -> d.wsoCcrpColor = v;
            case WSOMAP -> d.wsoMapColor = v;
        }
    }

    public static void clearPieceColor(Piece p) {
        setColor(p, 0);
    }

    public static int opaqueOr(int v, int fallback) {
        if (v == 0) return fallback;
        return 0xFF000000 | (v & 0x00FFFFFF);
    }

    public static void reset() {
        data = new Data();
    }

    public static void load() {
        data = new Data();
        Path path = file();
        if (!Files.isRegularFile(path)) return;
        try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            Data loaded = GSON.fromJson(r, Data.class);
            if (loaded != null) data = loaded;
        } catch (Exception ignored) {
            data = new Data();
        }
    }

    public static void save() {
        if (data == null) return;
        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            try (Writer w = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(data, w);
            }
        } catch (Exception ignored) {
        }
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("radaraddon").resolve("hmd_hud.json");
    }
}
