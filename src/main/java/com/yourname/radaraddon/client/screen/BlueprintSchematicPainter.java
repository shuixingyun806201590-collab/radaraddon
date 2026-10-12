package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintSchematicNotes;
import com.yourname.radaraddon.blueprint.BlueprintShipClassify;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Parchment schematic: outline, lighting, nose, caption, draft marks, fade,
 * zoom/pan, layer filter, elev highlight, empty hint, mini icons, compare.
 */
public final class BlueprintSchematicPainter {

    private static final int PAPER = 0xFFE6D9C4;
    private static final int PAPER_EDGE = 0xFFC4B49A;
    private static final int GRID = 0x28A89878;
    private static final int GRID_MAJOR = 0x48A08060;
    private static final int LABEL = 0xFF6B5A45;
    private static final int EMPTY = 0xFF8A7A66;
    private static final int OUTLINE = 0xFF2C241C;
    private static final int NOSE = 0xFFB84A2E;
    private static final int MARK = 0x332A2218;
    private static final int CAPTION = 0xFF5A4A38;
    private static final int HIGHLIGHT = 0x88FFCC44;
    private static final int LAYER_ALL = 0xF;

    private static int animRotate = Integer.MIN_VALUE;
    private static int animEnlarge = Integer.MIN_VALUE;
    private static long animStartMs;

    private static final Map<UUID, ViewState> STATE_CACHE = new HashMap<>();
    private static final WeakHashMap<byte[], int[]> UNPACK_CACHE = new WeakHashMap<>();
    private static final WeakHashMap<int[], int[]> FLIP_I_CACHE = new WeakHashMap<>();
    private static final WeakHashMap<byte[], byte[]> FLIP_B_CACHE = new WeakHashMap<>();
    private static final WeakHashMap<int[], int[]> ELEV_LIT_CACHE = new WeakHashMap<>();
    private static final Map<RotCacheKey, ArgbView> ROT_CACHE = new LinkedHashMap<>(24, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<RotCacheKey, ArgbView> eldest) {
            return size() > 16;
        }
    };

    private record RotCacheKey(int srcId, int elevId, int layerId, int quarters, int w, int h) {}

    private BlueprintSchematicPainter() {}

    /** Per-ship cached interaction state. */
    public static final class ViewState {
        public int rotate;
        public int enlarge;
        /** Full-screen detail preview (corner maximize button). */
        public boolean expanded;
        public float zoom = 1f;
        public float panX;
        public float panY;
        /** -1 = none; else 0..254 elev band */
        public int highlightElev = -1;
        /** bit0结构 bit1动力 bit2武器 bit3功能 */
        public int layerMask = LAYER_ALL;
        /** 船舵/动力代理/武器彩色透视叠加（可关） */
        public boolean funcOverlay = true;

        /** 剖面模式：下图显示剖切结果 */
        public boolean sectionMode;
        /** 0纵剖(定Z看侧) 1横剖(定X看端) 2水平(定Y看俯) */
        public int sectionAxis;
        /** 剖切位置 0..254 */
        public int sectionPos = 127;
        public int sectionBtnX, sectionBtnY, sectionBtnW, sectionBtnH;
        public int sectionAxisBtnX, sectionAxisBtnY, sectionAxisBtnW, sectionAxisBtnH;
        /** 3D 预览按钮热区 */
        public int mesh3dBtnX, mesh3dBtnY, mesh3dBtnW, mesh3dBtnH;
        /** 缓存的剖面像素（服务端真剖面） */
        public int[] sectionArgb;
        public byte[] sectionLayer;
        public int sectionCacheKey = Integer.MIN_VALUE;
        public int sectionPendingKey = Integer.MIN_VALUE;
        public boolean sectionLoading;

        /** 显示图纸笔记层 */
        public boolean notesOn = true;
        /** 打开笔记工具条并可绘制 */
        public boolean notesEditing = false;
        public boolean notesEditable = false;
        public int noteColor = 0;
        public int noteTool = BlueprintSchematicNotes.TOOL_PEN;
        public String noteStamp = "注意";
        public UUID notesShipId;
        public BlueprintSchematicNotes notes = new BlueprintSchematicNotes();
        public BlueprintSchematicNotes.Stroke draft;
        public boolean notesDirty;
        /** 保存成功闪示帧数 */
        public int notesSaveFlash;
        /** 俯视绘制时的旋转档，笔记坐标按此变换 */
        public int noteTopRotate;
        /** 上一帧俯/侧视内容区（屏幕坐标），供点击映射 */
        public int noteTopX, noteTopY, noteTopW, noteTopH;
        public int noteSideX, noteSideY, noteSideW, noteSideH;
        public int noteTopMinC, noteTopMaxC, noteTopMinR, noteTopMaxR;
        public int noteSideMinC, noteSideMaxC, noteSideMinR, noteSideMaxR;
        public boolean noteSideFlip;
        public int noteBtnX, noteBtnY, noteBtnW, noteBtnH;
        public int noteToolBarX, noteToolBarY;
        /** 改字输入框建议位置（屏幕） */
        public int noteTextBoxX, noteTextBoxY, noteTextBoxW = 100;
        public int noteUndoBtnX, noteUndoBtnY, noteUndoBtnW, noteUndoBtnH;

        public void clampPan() {
            float max = Math.max(0f, (zoom - 1f) * 0.5f);
            panX = Mth.clamp(panX, -max, max);
            panY = Mth.clamp(panY, -max, max);
        }
    }

    public static ViewState stateFor(UUID id) {
        if (id == null) return new ViewState();
        return STATE_CACHE.computeIfAbsent(id, u -> new ViewState());
    }

    public record PreviewInfo(int blocks, int sizeX, int sizeY, int sizeZ, String analysis) {
        public PreviewInfo(int blocks, int sizeX, int sizeY, int sizeZ) {
            this(blocks, sizeX, sizeY, sizeZ, "");
        }

        public String compact() {
            return splitCompact(analysis);
        }

        public String detail() {
            return splitDetail(analysis);
        }

        public String caption() {
            String dim = (sizeX > 0 && sizeY > 0 && sizeZ > 0)
                    ? sizeX + "×" + sizeY + "×" + sizeZ
                    : null;
            String base;
            if (dim != null && blocks > 0) base = dim + "  " + blocks + "块";
            else if (dim != null) base = dim;
            else if (blocks > 0) base = blocks + "块";
            else base = "";
            String ana = compact();
            if (ana != null && !ana.isEmpty()) {
                return base.isEmpty() ? ana : base + " · " + ana;
            }
            return base;
        }
    }

    public static String splitCompact(String packed) {
        if (packed == null || packed.isEmpty()) return "";
        int i = packed.indexOf("\n---\n");
        return i < 0 ? packed.trim() : packed.substring(0, i).trim();
    }

    public static String splitDetail(String packed) {
        if (packed == null || packed.isEmpty()) return "";
        int i = packed.indexOf("\n---\n");
        return i < 0 ? packed.trim() : packed.substring(i + 5).trim();
    }

    /** Top-right corner maximize control (four corner brackets). */
    public static final int EXPAND_BTN = 14;

    public static int expandBtnX(int px, int pw) {
        return px + pw - 4 - EXPAND_BTN;
    }

    public static int expandBtnY(int py) {
        return py + 6;
    }

    public static boolean hitExpandButton(double mx, double my, int px, int py, int pw) {
        int bx = expandBtnX(px, pw);
        int by = expandBtnY(py);
        return mx >= bx && mx < bx + EXPAND_BTN && my >= by && my < by + EXPAND_BTN;
    }

    public static void drawExpandButton(GuiGraphics g, int px, int py, int pw, boolean expanded) {
        int bx = expandBtnX(px, pw);
        int by = expandBtnY(py);
        int s = EXPAND_BTN;
        int col = expanded ? 0xFFB84A2E : 0xFF6B5A45;
        int arm = 4;
        // four corners only
        g.fill(bx, by, bx + arm, by + 1, col);
        g.fill(bx, by, bx + 1, by + arm, col);
        g.fill(bx + s - arm, by, bx + s, by + 1, col);
        g.fill(bx + s - 1, by, bx + s, by + arm, col);
        g.fill(bx, by + s - 1, bx + arm, by + s, col);
        g.fill(bx, by + s - arm, bx + 1, by + s, col);
        g.fill(bx + s - arm, by + s - 1, bx + s, by + s, col);
        g.fill(bx + s - 1, by + s - arm, bx + s, by + s, col);
        if (expanded) {
            // inner minus hint
            g.fill(bx + 3, by + s / 2, bx + s - 3, by + s / 2 + 1, col);
        }
    }

    public static void paint(GuiGraphics g, Font font, int px, int py, int pw, int ph,
                             byte[] rgb565, String label) {
        ViewState st = new ViewState();
        paintPanelArgb(g, font, px, py, pw, ph, label,
                unpackRgb565(rgb565, AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H),
                AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H,
                false, -1, null, 1f, st, null, null, false);
    }

    public static void paintPair(GuiGraphics g, Font font, int px, int py, int pw, int ph,
                                 byte[] topRgb, byte[] sideRgb, byte[] frontRgb, byte[] backRgb,
                                 byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                                 ViewState st, PreviewInfo info) {
        if (st == null) st = new ViewState();
        int rotateQuarters = st.rotate & 3;
        int enlargeMode = ((st.enlarge % 3) + 3) % 3;
        float alpha = advanceAnim(rotateQuarters, enlargeMode);

        byte[] elevRgb;
        boolean flipElev;
        String elevLabel;
        byte[] elevMap;
        byte[] elevLayer;
        switch (rotateQuarters) {
            case 1 -> {
                elevRgb = frontRgb;
                flipElev = false;
                elevLabel = "正面";
                elevMap = null;
                elevLayer = null;
            }
            case 2 -> {
                elevRgb = sideRgb;
                flipElev = true;
                elevLabel = "侧视";
                elevMap = sideElev;
                elevLayer = sideLayer;
            }
            case 3 -> {
                elevRgb = backRgb;
                flipElev = false;
                elevLabel = "背面";
                elevMap = null;
                elevLayer = null;
            }
            default -> {
                elevRgb = sideRgb;
                flipElev = false;
                elevLabel = "侧视";
                elevMap = sideElev;
                elevLayer = sideLayer;
            }
        }

        int gap = 4;
        if (enlargeMode == 1) {
            paintTopView(g, font, px, py, pw, ph, topRgb, topElev, topLayer, st, info, alpha);
            return;
        }
        if (enlargeMode == 2) {
            if (st.sectionMode) {
                ensureSection(st, topRgb, topElev, topLayer);
                byte[] sil = switch (st.sectionAxis & 3) {
                    case 1 -> frontRgb;
                    case 2 -> topRgb;
                    default -> sideRgb;
                };
                paintElevView(g, font, px, py, pw, ph, null, "剖", false,
                        null, null, st, info, alpha, st.sectionArgb, st.sectionLayer, sil, false);
            } else {
                paintElevView(g, font, px, py, pw, ph, elevRgb, elevLabel, flipElev,
                        elevMap, elevLayer, st, info, alpha, null, null, null, false);
            }
            return;
        }

        int halfH = (ph - gap) / 2;
        paintTopView(g, font, px, py, pw, halfH, topRgb, topElev, topLayer, st, info, alpha);
        if (st.sectionMode) {
            ensureSection(st, topRgb, topElev, topLayer);
            byte[] sil = switch (st.sectionAxis & 3) {
                case 1 -> frontRgb;
                case 2 -> topRgb;
                default -> sideRgb;
            };
            paintElevView(g, font, px, py + halfH + gap, pw, ph - halfH - gap,
                    null, "剖", false,
                    null, null, st, null, alpha, st.sectionArgb, st.sectionLayer, sil, false);
            drawSectionCutOverlay(g, font, px, py, pw, halfH, topRgb, topElev, st);
        } else {
            paintElevView(g, font, px, py + halfH + gap, pw, ph - halfH - gap, elevRgb, elevLabel, flipElev,
                    elevMap, elevLayer, st, null, alpha, null, null, null, false);
        }
    }

    /** Side-by-side top views with shared content scale (max ship footprint). */
    public static void paintCompare(GuiGraphics g, Font font, int px, int py, int pw, int ph,
                                    byte[] leftTop, int leftSx, int leftSz, String leftName,
                                    byte[] rightTop, int rightSx, int rightSz, String rightName) {
        int gap = 4;
        int halfW = (pw - gap) / 2;
        float maxSpan = Math.max(1, Math.max(Math.max(leftSx, leftSz), Math.max(rightSx, rightSz)));
        paintComparePanel(g, font, px, py, halfW, ph, leftTop, leftName, leftSx, leftSz, maxSpan);
        paintComparePanel(g, font, px + halfW + gap, py, pw - halfW - gap, ph, rightTop, rightName,
                rightSx, rightSz, maxSpan);
    }

    private static void paintComparePanel(GuiGraphics g, Font font, int px, int py, int pw, int ph,
                                          byte[] topRgb, String name, int sx, int sz, float maxSpan) {
        g.fill(px, py, px + pw, py + ph, PAPER);
        RadarGuiTheme.drawBorder(g, px, py, pw, ph, PAPER_EDGE);
        String label = name == null ? "对比" : trim(name, 10);
        g.drawString(font, label, px + 4, py + 3, LABEL, false);
        int[] argb = unpackRgb565(topRgb, AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H);
        float shipSpan = Math.max(1, Math.max(sx, sz));
        float scaleBias = shipSpan / maxSpan;
        ViewState st = new ViewState();
        st.zoom = Math.max(0.35f, scaleBias);
        paintFromArgb(g, px + 4, py + 14, pw - 8, ph - 18, argb,
                AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H,
                false, -1, 1f, st, null, null, false);
    }

    /** Tiny top-view icon for list rows. */
    public static void paintMiniIcon(GuiGraphics g, int ox, int oy, int dw, int dh, byte[] topRgb) {
        g.fill(ox, oy, ox + dw, oy + dh, PAPER);
        int[] argb = unpackRgb565(topRgb, AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H);
        if (isBlank(argb)) {
            g.fill(ox + 1, oy + 1, ox + dw - 1, oy + dh - 1, 0x448A7A66);
            return;
        }
        paintFromArgb(g, ox + 1, oy + 1, dw - 2, dh - 2, argb,
                AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H,
                false, -1, 1f, new ViewState(), null, null, false);
    }

    /**
     * Map mouse in top panel to elev; returns elev 0..254 or -1 if miss.
     * topPanelY/H are the top half rect (or full when enlarged).
     */
    public static int pickTopElev(double mx, double my, int px, int py, int pw, int ph,
                                  byte[] topRgb, byte[] topElev, int rotateQuarters, ViewState st) {
        if (topElev == null || topElev.length < AircraftBlueprint.PREVIEW_MAP_BYTES) return -1;
        ArgbView view = topView(topRgb, topElev, null, rotateQuarters);
        int pad = 4;
        int labelH = 10;
        int drawW = pw - pad * 2;
        int drawH = ph - pad * 2 - labelH;
        if (drawW < 4 || drawH < 4) return -1;
        int ox = px + pad;
        int oy = py + pad + labelH;
        if (mx < ox || my < oy || mx >= ox + drawW || my >= oy + drawH) return -1;

        int[] argb = view.pixels();
        int gw = view.width();
        int gh = view.height();
        int minC = gw, maxC = -1, minR = gh, maxR = -1;
        for (int r = 0; r < gh; r++) {
            for (int c = 0; c < gw; c++) {
                if (argb[r * gw + c] == 0) continue;
                if (c < minC) minC = c;
                if (c > maxC) maxC = c;
                if (r < minR) minR = r;
                if (r > maxR) maxR = r;
            }
        }
        if (maxC < minC) return -1;

        int contentW = maxC - minC + 1;
        int contentH = maxR - minR + 1;
        float contentAspect = (contentW + 2f) / (contentH + 2f);
        float panelAspect = (float) drawW / (float) Math.max(1, drawH);
        int dw, dh;
        if (contentAspect >= panelAspect) {
            dw = drawW;
            dh = Math.max(6, Math.round(dw / contentAspect));
        } else {
            dh = drawH;
            dw = Math.max(6, Math.round(dh * contentAspect));
        }
        float zoom = st == null ? 1f : Math.max(1f, st.zoom);
        int zdw = Math.round(dw * zoom);
        int zdh = Math.round(dh * zoom);
        float panX = st == null ? 0f : st.panX;
        float panY = st == null ? 0f : st.panY;
        int bx = ox + (drawW - zdw) / 2 + Math.round(panX * drawW);
        int by = oy + (drawH - zdh) / 2 + Math.round(panY * drawH);

        int lx = (int) mx - bx;
        int ly = (int) my - by;
        if (lx < 0 || ly < 0 || lx >= zdw || ly >= zdh) return -1;
        int lc = lx * (contentW + 2) / zdw;
        int lr = ly * (contentH + 2) / zdh;
        int c = minC + lc - 1;
        int r = minR + lr - 1;
        if (c < 0 || r < 0 || c >= gw || r >= gh) return -1;
        if (argb[r * gw + c] == 0) return -1;
        int elev = view.elev() == null ? -1 : (view.elev()[r * gw + c] & 0xFF);
        return elev == 0xFF ? -1 : elev;
    }

    public static void cycleLayer(ViewState st) {
        if (st == null) return;
        // 全 -> 构 -> 动 -> 武 -> 舵 -> 全
        int m = st.layerMask & LAYER_ALL;
        if (m == LAYER_ALL) st.layerMask = 0x1;
        else if (m == 0x1) st.layerMask = 0x2;
        else if (m == 0x2) st.layerMask = 0x4;
        else if (m == 0x4) st.layerMask = 0x8;
        else st.layerMask = LAYER_ALL;
    }

    public static String layerLabel(int mask) {
        return switch (mask & LAYER_ALL) {
            case 0x1 -> "层:结构";
            case 0x2 -> "层:动力";
            case 0x4 -> "层:武器";
            case 0x8 -> "层:舵/雷达";
            default -> "层:全部";
        };
    }

    private static float advanceAnim(int rotate, int enlarge) {
        long now = System.currentTimeMillis();
        if (rotate != animRotate || enlarge != animEnlarge) {
            animRotate = rotate;
            animEnlarge = enlarge;
            animStartMs = now;
        }
        float t = Mth.clamp((now - animStartMs) / 160f, 0f, 1f);
        t = 1f - (1f - t) * (1f - t);
        return 0.40f + 0.60f * t;
    }

    private static void paintTopView(GuiGraphics g, Font font, int px, int py, int pw, int ph,
                                     byte[] topRgb, byte[] topElev, byte[] topLayer,
                                     ViewState st, PreviewInfo info, float alpha) {
        ArgbView view = topView(topRgb, topElev, topLayer, st.rotate);
        String label = "俯视 · 滚轮缩放 · 中键层";
        paintPanelArgb(g, font, px, py, pw, ph, label,
                view.pixels(), view.width(), view.height(), true, st.rotate, info, alpha, st,
                view.elev(), view.layer(), true);
    }

    private static void paintElevView(GuiGraphics g, Font font, int px, int py, int pw, int ph,
                                      byte[] elevRgb, String elevLabel, boolean flipH,
                                      byte[] elevMap, byte[] elevLayer,
                                      ViewState st, PreviewInfo info, float alpha,
                                      int[] sectionArgb, byte[] sectionLayer,
                                      byte[] silhouetteRgb, boolean silFlip) {
        int[] argb;
        byte[] elev;
        byte[] layer;
        int srcW = AircraftBlueprint.PREVIEW_W;
        int srcH = AircraftBlueprint.PREVIEW_H;
        if (sectionArgb != null) {
            argb = compositeSectionWithSilhouette(sectionArgb, silhouetteRgb, silFlip);
            elev = null;
            layer = sectionLayer;
        } else {
            argb = unpackRgb565(elevRgb, srcW, srcH);
            elev = elevMap;
            layer = elevLayer;
            if (flipH) {
                argb = cachedFlipH(argb, srcW, srcH);
                if (elev != null) elev = cachedFlipHBytes(elev, srcW, srcH);
                if (layer != null) layer = cachedFlipHBytes(layer, srcW, srcH);
            }
            argb = cachedElevLight(argb, srcW, srcH);
        }
        paintPanelArgb(g, font, px, py, pw, ph, elevLabel, argb,
                srcW, srcH, false, -1, info, alpha, st,
                elev, layer, false);
    }

    private static void paintPanelArgb(GuiGraphics g, Font font, int px, int py, int pw, int ph,
                                       String label, int[] argb, int srcW, int srcH,
                                       boolean drawNose, int noseDir, PreviewInfo info, float alpha,
                                       ViewState st, byte[] elev, byte[] layer, boolean isTop) {
        g.fill(px, py, px + pw, py + ph, PAPER);
        RadarGuiTheme.drawBorder(g, px, py, pw, ph, PAPER_EDGE);
        g.fill(px + 1, py + 1, px + pw - 1, py + 2, 0x33FFFFFF);

        // 放大图跳过草稿刻度，减少每帧 fill
        if (st == null || !st.expanded) {
            drawDraftMarks(g, font, px, py, pw, ph);
        }

        if (label != null && !label.isEmpty()) {
            g.drawString(font, label, px + 4, py + 3, LABEL, false);
        }
        // 小预览：透视/图层/放大只画在俯视半幅，避免俯+侧双「透视:开」
        if (st != null && isTop) {
            String ll = layerLabel(st.layerMask);
            String ov = st.funcOverlay ? "透视:开" : "透视:关";
            int ovW = font.width(ov);
            int rightPad = st.expanded ? 4 : (EXPAND_BTN + 8);
            g.drawString(font, ov, px + pw - rightPad - ovW, py + 3,
                    st.funcOverlay ? 0xFF3A6A58 : 0xFF9A8A78, false);
            int tw = font.width(ll);
            g.drawString(font, ll, px + pw - rightPad - ovW - 6 - tw, py + 3, LABEL, false);
            if (!st.expanded) {
                drawExpandButton(g, px, py, pw, false);
            }
            if (st.sectionMode) {
                g.drawString(font, "剖面", px + 4 + font.width(label == null ? "" : label) + 8, py + 3,
                        0xFF3A6A58, false);
            }
        }

        int pad = 4;
        int labelH = 11;
        boolean hasInfo = info != null && (!info.compact().isEmpty() || info.blocks() > 0
                || (info.sizeX() > 0 && info.sizeY() > 0 && info.sizeZ() > 0));
        int captionH = hasInfo ? 30 : 0;
        int drawW = pw - pad * 2;
        int drawH = ph - pad * 2 - labelH - captionH;
        if (drawW < 4 || drawH < 4) return;

        boolean blank = argb == null || isBlank(argb);
        if (blank) {
            drawGrid(g, px + pad, py + pad + labelH, drawW, drawH, 8);
            drawEmptyArt(g, font, px, py, pw, ph);
        } else {
            paintFromArgb(g, px + pad, py + pad + labelH, drawW, drawH, argb, srcW, srcH,
                    drawNose, noseDir, alpha, st, elev, layer, isTop,
                    isTop ? BlueprintSchematicNotes.VIEW_TOP : -1);
        }

        if (captionH > 0 && info != null) {
            drawArtCaption(g, font, px + pad, py + ph - pad - captionH + 1, drawW, captionH - 2, info);
        }
    }

    /**
     * Full-screen expanded schematic: ship centered, detail only on left margin.
     * Covers entire screen (including underlying action buttons).
     */
    public static void paintExpanded(GuiGraphics g, Font font, int screenW, int screenH,
                                     byte[] topRgb, byte[] sideRgb, byte[] frontRgb, byte[] backRgb,
                                     byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                                     ViewState st, PreviewInfo info) {
        if (st == null) st = new ViewState();
        // full opaque cover — hide shipyard chrome underneath
        g.fill(0, 0, screenW, screenH, 0xFF18120E);
        int margin = 14;
        int px = margin;
        int py = margin;
        int pw = screenW - margin * 2;
        int ph = screenH - margin * 2;
        g.fill(px, py, px + pw, py + ph, PAPER);
        RadarGuiTheme.drawBorder(g, px, py, pw, ph, PAPER_EDGE);
        // subtle outer frame, no dense draft clutter
        g.fill(px + 1, py + 1, px + pw - 1, py + 2, 0x33FFFFFF);
        g.fill(px + 6, py + ph - 3, px + pw - 6, py + ph - 2, 0x332A2218);

        // single toolbar — 短 hint + 右侧成组工具
        g.drawString(font, "图纸", px + 10, py + 7, LABEL, false);
        String hint = st.notesEditing ? "绘/撤/改字"
                : (st.sectionMode ? "点俯视定刀 · 滚轮微调" : "旋转 · 中键层 · 图例透视");
        g.drawString(font, hint, px + 36, py + 7, 0xFF8A7A66, false);
        if ((st.rotate & 3) == 1 || (st.rotate & 3) == 3) {
            if (st.notesOn || st.notesEditing) {
                g.drawString(font, "侧视笔记仅侧/镜像", px + 36, py + 17, 0xFF9A6A45, false);
            }
        }
        String ll = layerLabel(st.layerMask);
        int rightPad = 4 + EXPAND_BTN + 8;
        int toolY = py + 5;
        int cursor = px + pw - rightPad;
        // 层标签
        int llW = font.width(ll);
        cursor -= llW;
        g.drawString(font, ll, cursor, py + 7, LABEL, false);
        cursor -= 8;
        // 笔记
        String noteBtn = st.notesOn || st.notesEditing ? "关笔记" : "笔记";
        int nbW = font.width(noteBtn) + 10;
        cursor -= nbW;
        st.noteBtnX = cursor;
        st.noteBtnY = toolY;
        st.noteBtnW = nbW;
        st.noteBtnH = 12;
        g.fill(cursor, toolY, cursor + nbW, toolY + 12, st.notesEditing ? 0xFF3A6A58 : 0x553A2C1C);
        g.drawString(font, noteBtn, cursor + 5, py + 7, st.notesOn ? 0xFFE6D9C4 : 0xFF9A8A78, false);
        cursor -= 4;
        // 剖面
        String secBtn = st.sectionMode ? "关剖面" : "剖面";
        int sbW = font.width(secBtn) + 10;
        cursor -= sbW;
        st.sectionBtnX = cursor;
        st.sectionBtnY = toolY;
        st.sectionBtnW = sbW;
        st.sectionBtnH = 12;
        g.fill(cursor, toolY, cursor + sbW, toolY + 12, st.sectionMode ? 0xFF5A4A28 : 0x553A2C1C);
        g.drawString(font, secBtn, cursor + 5, py + 7, st.sectionMode ? 0xFFE6D9C4 : 0xFF9A8A78, false);
        cursor -= 4;
        // 3D
        String meshBtn = "3D";
        int mbW = font.width(meshBtn) + 10;
        cursor -= mbW;
        st.mesh3dBtnX = cursor;
        st.mesh3dBtnY = toolY;
        st.mesh3dBtnW = mbW;
        st.mesh3dBtnH = 12;
        g.fill(cursor, toolY, cursor + mbW, toolY + 12, 0x553A2C1C);
        g.drawString(font, meshBtn, cursor + 5, py + 7, 0xFFE6D9C4, false);
        if (st.notesSaveFlash > 0) {
            g.drawString(font, "✓已保存", cursor - 48, py + 7, 0xFF3A6A58, false);
            st.notesSaveFlash--;
        } else if (st.notesDirty && st.notesEditable) {
            g.drawString(font, "未保存", cursor - 40, py + 7, 0xFFB07040, false);
        }
        drawExpandButton(g, px, py, pw, true);

        // legend + 次级工具条（同高对齐）
        int legY = py + 20;
        drawLegendStrip(g, font, px + 10, legY, st.funcOverlay);
        int toolExtra = 0;
        if (st.notesEditing && st.notesEditable) {
            drawNotesToolbar(g, font, px + 10, legY + 12, st);
            toolExtra = 16;
        } else if (st.sectionMode) {
            drawSectionToolbar(g, font, px + 10, legY + 12, st);
            toolExtra = 16;
        }

        int colW = Math.min(156, Math.max(112, pw / 5));
        int shipX = px + colW + 8;
        int shipW = pw - colW - 16;
        int shipY = py + 34 + toolExtra;
        int shipH = ph - 42 - toolExtra;

        String detail = info == null ? "" : info.detail();
        if (detail.isEmpty() && info != null) detail = info.compact();
        drawMarginTable(g, font, px + 8, shipY, colW - 6, shipH, detail);

        // dual views on shared paper — minimal chrome
        int gap = 5;
        int halfH = (shipH - gap) / 2;
        // light separator
        g.fill(shipX, shipY + halfH + gap / 2, shipX + shipW, shipY + halfH + gap / 2 + 1, 0x442A2218);

        ViewState quiet = st;
        paintExpandedHalf(g, font, shipX, shipY, shipW, halfH, "俯",
                topRgb, topElev, topLayer, quiet, true, BlueprintSchematicNotes.VIEW_TOP);
        if (st.sectionMode) {
            ensureSection(st, topRgb, topElev, topLayer);
            byte[] sil = switch (st.sectionAxis & 3) {
                case 1 -> frontRgb;
                case 2 -> topRgb;
                default -> sideRgb;
            };
            boolean silFlip = (st.sectionAxis & 3) == 0 && (st.rotate & 3) == 2;
            paintExpandedElevHalf(g, font, shipX, shipY + halfH + gap, shipW, shipH - halfH - gap,
                    sectionLabel(st), null, null, null, false, quiet, false,
                    st.sectionArgb, st.sectionLayer, sil, silFlip, true);
            drawSectionCutOnTop(g, st);
            st.noteSideW = 0;
            st.noteSideH = 0;
        } else {
            String elevTag = switch (st.rotate & 3) {
                case 1 -> "正";
                case 3 -> "背";
                default -> "侧";
            };
            byte[] elevRgb = switch (st.rotate & 3) {
                case 1 -> frontRgb;
                case 3 -> backRgb;
                default -> sideRgb;
            };
            boolean flip = (st.rotate & 3) == 2;
            byte[] elevMap = (st.rotate & 3) == 0 || (st.rotate & 3) == 2 ? sideElev : null;
            byte[] elevLayerMap = (st.rotate & 3) == 0 || (st.rotate & 3) == 2 ? sideLayer : null;
            paintExpandedElevHalf(g, font, shipX, shipY + halfH + gap, shipW, shipH - halfH - gap,
                    elevTag, elevRgb, elevMap, elevLayerMap, flip, quiet,
                    (st.rotate & 3) == 0 || (st.rotate & 3) == 2, null, null, null, false, false);
            if ((st.rotate & 3) == 1 || (st.rotate & 3) == 3) {
                st.noteSideW = 0;
                st.noteSideH = 0;
            }
        }
    }

    private static void drawLegendStrip(GuiGraphics g, Font font, int x, int y, boolean on) {
        float a = on ? 1f : 0.35f;
        drawLegendChip(g, font, x, y, scaleLegendRgb(0xFF2CB89A, a), "船舵/库存");
        drawLegendChip(g, font, x + 72, y, scaleLegendRgb(0xFFE8C84A, a), "动力/锅炉");
        drawLegendChip(g, font, x + 148, y, scaleLegendRgb(0xFFC45A3A, a), "火控/武器");
        drawLegendChip(g, font, x + 224, y, scaleLegendRgb(0xFFFF2040, a), "危重/配重");
        String tip = on ? "透视:开" : "透视:关";
        g.drawString(font, tip, x + 310, y, on ? 0xFF3A6A58 : 0xFF9A8A78, false);
    }

    private static int scaleLegendRgb(int rgb, float a) {
        if (a >= 0.99f) return rgb;
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        r = (int) (r * a + 180 * (1f - a));
        g = (int) (g * a + 170 * (1f - a));
        b = (int) (b * a + 150 * (1f - a));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** Expanded legend hitbox: toggle functional overlay. */
    public static boolean hitLegendToggle(double mx, double my, int screenW, int screenH) {
        int margin = 14;
        int px = margin;
        int py = margin;
        int legY = py + 20;
        int x0 = px + 10;
        int x1 = px + 10 + 340;
        return mx >= x0 && mx < x1 && my >= legY - 1 && my < legY + 10;
    }

    /** Small/normal panel: click "透视:开/关" chip. */
    public static boolean hitOverlayChip(double mx, double my, int px, int py, int pw, ViewState st) {
        if (st == null) return false;
        String ov = st.funcOverlay ? "透视:开" : "透视:关";
        // approximate font width: 6px per CJK / colon digit
        int ovW = ov.length() * 6;
        int rightPad = st.expanded ? 4 : (EXPAND_BTN + 8);
        int x0 = px + pw - rightPad - ovW;
        int x1 = px + pw - rightPad;
        return mx >= x0 && mx < x1 && my >= py + 2 && my < py + 12;
    }

    public static void toggleFuncOverlay(ViewState st) {
        if (st == null) return;
        st.funcOverlay = !st.funcOverlay;
    }

    private static void drawLegendChip(GuiGraphics g, Font font, int x, int y, int rgb, String text) {
        g.fill(x, y, x + 6, y + 8, rgb);
        g.drawString(font, text, x + 9, y, 0xFF6B5A45, false);
    }

    private static void drawNotesToolbar(GuiGraphics g, Font font, int x, int y, ViewState st) {
        st.noteToolBarX = x;
        st.noteToolBarY = y;
        // colors
        for (int i = 0; i < 8; i++) {
            int cx = x + i * 12;
            g.fill(cx, y, cx + 10, y + 10, BlueprintSchematicNotes.PALETTE[i]);
            if (st.noteColor == i) {
                g.fill(cx - 1, y - 1, cx + 11, y, 0xFF2A1C14);
                g.fill(cx - 1, y + 10, cx + 11, y + 11, 0xFF2A1C14);
            }
        }
        int tx = x + 8 * 12 + 6;
        String[] tools = {"笔", "圈", "字", "擦"};
        for (int i = 0; i < 4; i++) {
            int bx = tx + i * 22;
            boolean on = st.noteTool == i;
            g.fill(bx, y, bx + 20, y + 10, on ? 0xFF3A6A58 : 0x553A2C1C);
            g.drawString(font, tools[i], bx + 4, y + 1, on ? 0xFFE6D9C4 : LABEL, false);
        }
        // 撤销
        int ux = tx + 4 * 22 + 4;
        st.noteUndoBtnX = ux;
        st.noteUndoBtnY = y;
        st.noteUndoBtnW = 20;
        st.noteUndoBtnH = 10;
        g.fill(ux, y, ux + 20, y + 10, 0x553A2C1C);
        g.drawString(font, "撤", ux + 4, y + 1, LABEL, false);
        // 改字框锚点（EditBox 叠在右侧）
        st.noteTextBoxX = ux + 24;
        st.noteTextBoxY = y - 1;
        st.noteTextBoxW = 88;
        g.drawString(font, "字", st.noteTextBoxX - 10, y + 1, LABEL, false);
    }

    public static boolean hitNotesUndo(double mx, double my, ViewState st) {
        if (st == null || !st.notesEditing || !st.notesEditable) return false;
        return mx >= st.noteUndoBtnX && mx < st.noteUndoBtnX + st.noteUndoBtnW
                && my >= st.noteUndoBtnY && my < st.noteUndoBtnY + st.noteUndoBtnH;
    }

    public static boolean undoNote(ViewState st) {
        if (st == null || st.notes == null || !st.notesEditable) return false;
        if (st.notes.undoLast()) {
            st.notesDirty = true;
            st.draft = null;
            return true;
        }
        return false;
    }

    public static boolean hitNotesToggle(double mx, double my, ViewState st) {
        if (st == null || st.noteBtnW <= 0) return false;
        return mx >= st.noteBtnX && mx < st.noteBtnX + st.noteBtnW
                && my >= st.noteBtnY && my < st.noteBtnY + st.noteBtnH;
    }

    /** @return true if consumed (color/tool/stamp) */
    public static boolean hitNotesToolbar(double mx, double my, ViewState st) {
        if (st == null || !st.notesEditing || !st.notesEditable) return false;
        int x = st.noteToolBarX;
        int y = st.noteToolBarY;
        if (y <= 0) return false;
        if (my < y || my >= y + 11) return false;
        for (int i = 0; i < 8; i++) {
            int cx = x + i * 12;
            if (mx >= cx && mx < cx + 10) {
                st.noteColor = i;
                return true;
            }
        }
        int tx = x + 8 * 12 + 6;
        for (int i = 0; i < 4; i++) {
            int bx = tx + i * 22;
            if (mx >= bx && mx < bx + 20) {
                st.noteTool = i;
                return true;
            }
        }
        return false;
    }

    public static void toggleNotes(ViewState st) {
        if (st == null) return;
        if (st.notesEditing || st.notesOn) {
            st.notesEditing = false;
            st.notesOn = false;
            st.draft = null;
        } else {
            st.notesOn = true;
            st.notesEditing = st.notesEditable;
        }
    }

    private static void paintExpandedHalf(GuiGraphics g, Font font, int px, int py, int pw, int ph,
                                          String tag, byte[] topRgb, byte[] topElev, byte[] topLayer,
                                          ViewState st, boolean isTop, int noteView) {
        g.drawString(font, tag, px + 2, py + 1, LABEL, false);
        ArgbView view = topView(topRgb, topElev, topLayer, st.rotate);
        int pad = 2;
        int labelH = 10;
        if (st != null) st.noteTopRotate = st.rotate & 3;
        paintFromArgb(g, px + pad, py + pad + labelH, pw - pad * 2, ph - pad * 2 - labelH,
                view.pixels(), view.width(), view.height(), true, st.rotate, 1f, st,
                view.elev(), view.layer(), true, noteView);
    }

    private static void paintExpandedElevHalf(GuiGraphics g, Font font, int px, int py, int pw, int ph,
                                              String tag, byte[] elevRgb, byte[] elevMap, byte[] elevLayer,
                                              boolean flipH, ViewState st, boolean cacheSideNotes,
                                              int[] sectionArgb, byte[] sectionLayer,
                                              byte[] silhouetteRgb, boolean silFlip, boolean sectionView) {
        g.drawString(font, tag, px + 2, py + 1, LABEL, false);
        int[] argb;
        byte[] elev;
        byte[] layer;
        if (sectionArgb != null) {
            argb = compositeSectionWithSilhouette(sectionArgb, silhouetteRgb, silFlip);
            elev = null;
            layer = sectionLayer;
        } else {
            argb = unpackRgb565(elevRgb, AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H);
            elev = elevMap;
            layer = elevLayer;
            if (flipH) {
                argb = cachedFlipH(argb, AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H);
                if (elev != null) elev = cachedFlipHBytes(elev, AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H);
                if (layer != null) layer = cachedFlipHBytes(layer, AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H);
            }
            argb = cachedElevLight(argb, AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H);
        }
        int pad = 2;
        int labelH = 10;
        if (st != null) st.noteSideFlip = flipH;
        int drawX = px + pad;
        int drawY = py + pad + labelH;
        int drawW = pw - pad * 2;
        int drawH = ph - pad * 2 - labelH - (sectionView ? 11 : 0);
        if (sectionView) {
            drawCabinGrid(g, drawX, drawY, drawW, drawH);
        }
        paintFromArgb(g, drawX, drawY, drawW, drawH,
                argb, AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H,
                false, -1, 1f, st, elev, layer, false,
                cacheSideNotes ? BlueprintSchematicNotes.VIEW_SIDE : -1);
        if (sectionView && st != null) {
            drawSectionBowLabel(g, font, px, py, pw, ph, st);
        }
    }

    private static final Map<CompKey, int[]> COMP_CACHE = new LinkedHashMap<>(12, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CompKey, int[]> eldest) {
            return size() > 8;
        }
    };

    private record CompKey(int secId, int silId, boolean flip) {}

    /** 剖面底下垫半透明整船侧影，空舱仍可读。 */
    private static int[] compositeSectionWithSilhouette(int[] section, byte[] silRgb, boolean flip) {
        CompKey key = new CompKey(System.identityHashCode(section), System.identityHashCode(silRgb), flip);
        int[] cached = COMP_CACHE.get(key);
        if (cached != null) return cached;
        int w = AircraftBlueprint.PREVIEW_W;
        int h = AircraftBlueprint.PREVIEW_H;
        int[] out = new int[w * h];
        int[] sil = silRgb == null ? null : unpackRgb565(silRgb, w, h);
        if (sil != null && flip) sil = cachedFlipH(sil, w, h);
        for (int i = 0; i < out.length; i++) {
            int sec = section != null && i < section.length ? section[i] : 0;
            if (sec != 0) {
                out[i] = sec;
                continue;
            }
            if (sil == null) continue;
            int s = sil[i];
            if (s == 0) continue;
            // 去饱和灰褐侧影
            int r = (s >> 16) & 0xFF, gg = (s >> 8) & 0xFF, b = s & 0xFF;
            int gray = (r * 30 + gg * 59 + b * 11) / 100;
            r = (gray * 2 + 160) / 3;
            gg = (gray * 2 + 150) / 3;
            b = (gray * 2 + 130) / 3;
            out[i] = 0xFF000000 | (clamp255(r) << 16) | (clamp255(gg) << 8) | clamp255(b);
            // 再压暗：与纸色混合约 35%
            out[i] = blendTowardPaper(out[i], 0.62f);
        }
        COMP_CACHE.put(key, out);
        return out;
    }

    private static int blendTowardPaper(int argb, float toPaper) {
        int pr = 0xE6, pg = 0xD9, pb = 0xC4;
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        r = (int) (r * (1f - toPaper) + pr * toPaper);
        g = (int) (g * (1f - toPaper) + pg * toPaper);
        b = (int) (b * (1f - toPaper) + pb * toPaper);
        return 0xFF000000 | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
    }

    private static void drawCabinGrid(GuiGraphics g, int x, int y, int w, int h) {
        int step = Math.max(6, Math.min(w, h) / 16);
        int col = 0x228A7A66;
        for (int xx = x; xx < x + w; xx += step) g.fill(xx, y, xx + 1, y + h, col);
        for (int yy = y; yy < y + h; yy += step) g.fill(x, yy, x + w, yy + 1, col);
    }

    private static void drawSectionBowLabel(GuiGraphics g, Font font, int px, int py, int pw, int ph, ViewState st) {
        int axis = st.sectionAxis & 3;
        String lab = switch (axis) {
            case 1 -> "左舷 ← · → 右舷";
            case 2 -> "艏 →";
            default -> "艏 → 艉";
        };
        g.drawString(font, lab, px + pw - 4 - font.width(lab), py + ph - 10, 0xFF8A7A66, false);
    }

    public static String sectionLabel(ViewState st) {
        if (st == null) return "剖面";
        String base = switch (st.sectionAxis & 3) {
            case 1 -> "横剖 · 定X";
            case 2 -> "水平 · 定Y";
            default -> "纵剖 · 定Z";
        };
        if (st.sectionLoading) return base + " · …";
        return base;
    }

    private static void drawSectionToolbar(GuiGraphics g, Font font, int x, int y, ViewState st) {
        st.sectionAxisBtnX = x;
        st.sectionAxisBtnY = y;
        st.sectionAxisBtnW = 22 * 3 + 8;
        st.sectionAxisBtnH = 10;
        String[] axes = {"纵", "横", "平"};
        for (int i = 0; i < 3; i++) {
            int bx = x + i * 22;
            boolean on = (st.sectionAxis & 3) == i;
            g.fill(bx, y, bx + 20, y + 10, on ? 0xFF5A4A28 : 0x553A2C1C);
            g.drawString(font, axes[i], bx + 4, y + 1, on ? 0xFFE6D9C4 : LABEL, false);
        }
        g.drawString(font, "刀 " + st.sectionPos, x + 72, y + 1, LABEL, false);
        g.drawString(font, "点俯视 · 滚轮", x + 110, y + 1, 0xFF8A7A66, false);
    }

    public static boolean hitSectionToggle(double mx, double my, ViewState st) {
        if (st == null || st.sectionBtnW <= 0) return false;
        return mx >= st.sectionBtnX && mx < st.sectionBtnX + st.sectionBtnW
                && my >= st.sectionBtnY && my < st.sectionBtnY + st.sectionBtnH;
    }

    public static boolean hitMesh3dToggle(double mx, double my, ViewState st) {
        if (st == null || st.mesh3dBtnW <= 0) return false;
        return mx >= st.mesh3dBtnX && mx < st.mesh3dBtnX + st.mesh3dBtnW
                && my >= st.mesh3dBtnY && my < st.mesh3dBtnY + st.mesh3dBtnH;
    }

    public static boolean hitSectionAxis(double mx, double my, ViewState st) {
        if (st == null || !st.sectionMode || st.sectionAxisBtnH <= 0) return false;
        if (my < st.sectionAxisBtnY || my >= st.sectionAxisBtnY + st.sectionAxisBtnH) return false;
        for (int i = 0; i < 3; i++) {
            int bx = st.sectionAxisBtnX + i * 22;
            if (mx >= bx && mx < bx + 20) {
                st.sectionAxis = i;
                st.sectionCacheKey = Integer.MIN_VALUE;
                st.sectionPendingKey = Integer.MIN_VALUE;
                return true;
            }
        }
        return false;
    }

    public static void toggleSection(ViewState st) {
        if (st == null) return;
        st.sectionMode = !st.sectionMode;
        st.sectionCacheKey = Integer.MIN_VALUE;
        st.sectionPendingKey = Integer.MIN_VALUE;
        st.sectionArgb = null;
        st.sectionLoading = false;
        if (st.sectionMode) st.notesEditing = false;
    }

    public static void nudgeSection(ViewState st, int delta) {
        if (st == null || !st.sectionMode) return;
        st.sectionPos = Mth.clamp(st.sectionPos + delta, 0, 254);
        st.sectionCacheKey = Integer.MIN_VALUE;
        st.sectionPendingKey = Integer.MIN_VALUE;
    }

    /** 在俯视内容区点击 → 设置刀口。 */
    public static boolean pickSectionFromTop(double mx, double my, ViewState st) {
        if (st == null || !st.sectionMode) return false;
        if (st.noteTopW <= 0 || st.noteTopH <= 0) return false;
        if (mx < st.noteTopX || my < st.noteTopY
                || mx >= st.noteTopX + st.noteTopW || my >= st.noteTopY + st.noteTopH) {
            return false;
        }
        int contentW = st.noteTopMaxC - st.noteTopMinC + 1;
        int contentH = st.noteTopMaxR - st.noteTopMinR + 1;
        if (contentW <= 0 || contentH <= 0) return false;
        int lc = (int) ((mx - st.noteTopX) * (contentW + 2) / (double) st.noteTopW);
        int lr = (int) ((my - st.noteTopY) * (contentH + 2) / (double) st.noteTopH);
        int c = st.noteTopMinC + lc - 1;
        int r = st.noteTopMinR + lr - 1;
        int rot = st.noteTopRotate & 3;
        int w = AircraftBlueprint.PREVIEW_W;
        int h = AircraftBlueprint.PREVIEW_H;
        int dw = (rot == 1 || rot == 3) ? h : w;
        int dh = (rot == 1 || rot == 3) ? w : h;
        c = Mth.clamp(c, 0, dw - 1);
        r = Mth.clamp(r, 0, dh - 1);
        int[] can = rotateNoteInv(c, r, w, h, rot);
        c = Mth.clamp(can[0], 0, w - 1);
        r = Mth.clamp(can[1], 0, h - 1);
        int axis = st.sectionAxis & 3;
        if (axis == 0) {
            st.sectionPos = r * 254 / Math.max(1, h - 1);
        } else if (axis == 1) {
            st.sectionPos = c * 254 / Math.max(1, w - 1);
        } else {
            // 水平：用该点顶面高度
            // elev not available here — keep pos, caller can pass; approximate mid
            st.sectionPos = Mth.clamp(st.sectionPos, 0, 254);
        }
        st.sectionCacheKey = Integer.MIN_VALUE;
        st.sectionPendingKey = Integer.MIN_VALUE;
        return true;
    }

    public static boolean pickSectionFromTopWithElev(double mx, double my, ViewState st, byte[] topElev) {
        if (!pickSectionFromTop(mx, my, st)) return false;
        if ((st.sectionAxis & 3) != 2 || topElev == null) return true;
        // recompute pixel for elev sample
        int w = AircraftBlueprint.PREVIEW_W;
        int h = AircraftBlueprint.PREVIEW_H;
        int contentW = st.noteTopMaxC - st.noteTopMinC + 1;
        int contentH = st.noteTopMaxR - st.noteTopMinR + 1;
        int lc = (int) ((mx - st.noteTopX) * (contentW + 2) / (double) st.noteTopW);
        int lr = (int) ((my - st.noteTopY) * (contentH + 2) / (double) st.noteTopH);
        int c = st.noteTopMinC + lc - 1;
        int r = st.noteTopMinR + lr - 1;
        int rot = st.noteTopRotate & 3;
        int dw = (rot == 1 || rot == 3) ? h : w;
        int dh = (rot == 1 || rot == 3) ? w : h;
        c = Mth.clamp(c, 0, dw - 1);
        r = Mth.clamp(r, 0, dh - 1);
        int[] can = rotateNoteInv(c, r, w, h, rot);
        c = Mth.clamp(can[0], 0, w - 1);
        r = Mth.clamp(can[1], 0, h - 1);
        int elev = topElev[r * w + c] & 0xFF;
        if (elev != 0xFF) st.sectionPos = elev;
        st.sectionCacheKey = Integer.MIN_VALUE;
        st.sectionPendingKey = Integer.MIN_VALUE;
        return true;
    }

    private static void ensureSection(ViewState st, byte[] topRgb, byte[] topElev, byte[] topLayer) {
        if (st == null) return;
        int key = ((st.sectionAxis & 3) << 16) | (st.sectionPos & 0xFFFF);
        if (st.sectionArgb != null && st.sectionCacheKey == key) {
            st.sectionLoading = false;
            return;
        }
        // 向服务端要真体素剖面（高度挤出已弃用）
        if (st.sectionPendingKey != key && st.notesShipId != null) {
            st.sectionPendingKey = key;
            st.sectionLoading = true;
            try {
                com.yourname.radaraddon.network.RadarAddonNetwork.INSTANCE.sendToServer(
                        com.yourname.radaraddon.network.ShipYardSectionPacket.request(
                                st.notesShipId, st.sectionAxis, st.sectionPos));
            } catch (Throwable ignored) {
                st.sectionLoading = false;
            }
        }
        // 等待回包期间保留旧图或空图
        if (st.sectionArgb == null) {
            st.sectionArgb = new int[AircraftBlueprint.PREVIEW_BITS];
            st.sectionLayer = new byte[AircraftBlueprint.PREVIEW_MAP_BYTES];
        }
    }

    /** 服务端真剖面回包。 */
    public static void applyServerSection(java.util.UUID storageId, int axis, int pos, byte[] rgb, byte[] layer) {
        if (storageId == null) return;
        int key = ((axis & 3) << 16) | (pos & 0xFFFF);
        int[] argb = AircraftBlueprint.unpackRgb565(rgb);
        byte[] lay = layer == null || layer.length < AircraftBlueprint.PREVIEW_MAP_BYTES
                ? new byte[AircraftBlueprint.PREVIEW_MAP_BYTES] : layer.clone();
        for (ViewState st : STATE_CACHE.values()) {
            if (st.notesShipId == null || !st.notesShipId.equals(storageId)) continue;
            st.sectionArgb = argb;
            st.sectionLayer = lay;
            st.sectionCacheKey = key;
            st.sectionPendingKey = Integer.MIN_VALUE;
            st.sectionLoading = false;
            st.sectionAxis = axis & 3;
            st.sectionPos = pos & 0xFF;
        }
    }

    /**
     * @deprecated 高度场挤出已不再用于显示；保留空实现以免旧调用崩。
     */
    @Deprecated
    private static void bakeSection(ViewState st, byte[] topRgb, byte[] topElev, byte[] topLayer) {
        ensureSection(st, topRgb, topElev, topLayer);
    }

    private static void drawSectionCutOnTop(GuiGraphics g, ViewState st) {
        if (st == null || st.noteTopW <= 0) return;
        int w = AircraftBlueprint.PREVIEW_W;
        int h = AircraftBlueprint.PREVIEW_H;
        int axis = st.sectionAxis & 3;
        int pos = Mth.clamp(st.sectionPos, 0, 254);
        int contentW = st.noteTopMaxC - st.noteTopMinC + 1;
        int contentH = st.noteTopMaxR - st.noteTopMinR + 1;
        if (contentW <= 0 || contentH <= 0) return;
        int col = 0xE0C62828;
        int band = 0x44E53935;
        if (axis == 2) {
            g.fill(st.noteTopX, st.noteTopY, st.noteTopX + st.noteTopW, st.noteTopY + 1, 0x88E53935);
            g.fill(st.noteTopX, st.noteTopY + st.noteTopH - 1, st.noteTopX + st.noteTopW, st.noteTopY + st.noteTopH, 0x88E53935);
            return;
        }
        int rot = st.noteTopRotate & 3;
        int[] a;
        int[] b;
        int[] a2;
        int[] b2;
        if (axis == 0) {
            int cutR = pos * (h - 1) / 254;
            int r0 = Math.max(0, cutR - 1);
            int r1 = Math.min(h - 1, cutR + 1);
            a = rotateNoteFwd(0, cutR, w, h, rot);
            b = rotateNoteFwd(w - 1, cutR, w, h, rot);
            a2 = rotateNoteFwd(0, r0, w, h, rot);
            b2 = rotateNoteFwd(w - 1, r1, w, h, rot);
        } else {
            int cutC = pos * (w - 1) / 254;
            int c0 = Math.max(0, cutC - 1);
            int c1 = Math.min(w - 1, cutC + 1);
            a = rotateNoteFwd(cutC, 0, w, h, rot);
            b = rotateNoteFwd(cutC, h - 1, w, h, rot);
            a2 = rotateNoteFwd(c0, 0, w, h, rot);
            b2 = rotateNoteFwd(c1, h - 1, w, h, rot);
        }
        int[] sa = mapNotePoint(a[0], a[1], st.noteTopMinC, st.noteTopMinR, contentW, contentH,
                st.noteTopX, st.noteTopY, st.noteTopW, st.noteTopH, false, st.noteTopMaxC);
        int[] sb = mapNotePoint(b[0], b[1], st.noteTopMinC, st.noteTopMinR, contentW, contentH,
                st.noteTopX, st.noteTopY, st.noteTopW, st.noteTopH, false, st.noteTopMaxC);
        int[] sa2 = mapNotePoint(a2[0], a2[1], st.noteTopMinC, st.noteTopMinR, contentW, contentH,
                st.noteTopX, st.noteTopY, st.noteTopW, st.noteTopH, false, st.noteTopMaxC);
        int[] sb2 = mapNotePoint(b2[0], b2[1], st.noteTopMinC, st.noteTopMinR, contentW, contentH,
                st.noteTopX, st.noteTopY, st.noteTopW, st.noteTopH, false, st.noteTopMaxC);
        // 厚度带（近似：两端偏移连线之间的填充用粗线模拟）
        drawLine(g, sa2[0], sa2[1], sb2[0], sb2[1], band);
        drawLine(g, sa[0], sa[1], sb[0], sb[1], col);
        // 端点截距
        int tick = 4;
        drawLine(g, sa[0] - tick, sa[1] - tick, sa[0] + tick, sa[1] + tick, col);
        drawLine(g, sa[0] - tick, sa[1] + tick, sa[0] + tick, sa[1] - tick, col);
        drawLine(g, sb[0] - tick, sb[1] - tick, sb[0] + tick, sb[1] + tick, col);
        drawLine(g, sb[0] - tick, sb[1] + tick, sb[0] + tick, sb[1] - tick, col);
    }

    /** 小预览俯视上画刀口（简化：轴对齐未旋转时）。 */
    private static void drawSectionCutOverlay(GuiGraphics g, Font font, int px, int py, int pw, int ph,
                                              byte[] topRgb, byte[] topElev, ViewState st) {
        // 小预览没有 noteTop* 缓存时跳过；放大里用 drawSectionCutOnTop
        if (st == null || st.noteTopW <= 0) return;
        drawSectionCutOnTop(g, st);
    }

    /** Left margin: label …… value (tabular). */
    private static void drawMarginTable(GuiGraphics g, Font font, int x, int y, int w, int h, String text) {
        if (text == null || text.isEmpty()) return;
        String[] lines = text.split("\n");
        int yy = y + 2;
        int lineH = 11;
        int maxLines = Math.max(1, h / lineH);
        int shown = 0;
        for (String raw : lines) {
            if (shown >= maxLines) break;
            if (yy + lineH > y + h) break;
            String line = raw.trim();
            if (line.isEmpty()) {
                yy += 3;
                continue;
            }
            int accent = chipAccent(line);
            String label = line;
            String value = "";
            int sp = line.lastIndexOf(' ');
            if (sp > 0 && sp < line.length() - 1) {
                String maybeVal = line.substring(sp + 1).trim();
                if (maybeVal.matches(".*\\d.*") || maybeVal.contains("kn") || maybeVal.contains("t")
                        || maybeVal.contains("块") || maybeVal.contains("×")) {
                    label = line.substring(0, sp).trim();
                    value = maybeVal;
                    if (label.startsWith("重量") || label.startsWith("航速") || line.contains("×")) {
                        label = line;
                        value = "";
                    }
                }
            }
            g.fill(x, yy, x + 2, yy + 8, accent);
            if (value.isEmpty()) {
                String shownL = font.plainSubstrByWidth(label, w - 6);
                g.drawString(font, shownL, x + 4, yy, 0xFF4A3828, false);
            } else {
                String shownL = font.plainSubstrByWidth(label, Math.max(20, w - font.width(value) - 10));
                g.drawString(font, shownL, x + 4, yy, 0xFF6B5A45, false);
                g.drawString(font, value, x + w - font.width(value), yy, 0xFF3A2C1C, false);
            }
            yy += lineH;
            shown++;
        }
    }

    private static void drawEmptyArt(GuiGraphics g, Font font, int px, int py, int pw, int ph) {
        int cx = px + pw / 2;
        int cy = py + ph / 2;
        g.fill(cx - 54, cy - 12, cx + 54, cy + 14, 0x55C4B49A);
        g.fill(cx - 52, cy - 10, cx + 52, cy + 12, 0x33FFFFFF);
        g.drawCenteredString(font, "— 需重新入库生成预览 —", cx, cy - 4, EMPTY);
    }

    /** Dimension plaque + stamped analysis chips on parchment. */
    private static void drawArtCaption(GuiGraphics g, Font font, int x, int y, int w, int h,
                                       PreviewInfo info) {
        // ink wash plate
        g.fill(x, y, x + w, y + h, 0x66B8A888);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x44FFFFFF);
        g.fill(x, y + h - 1, x + w, y + h, 0x552A2218);
        // corner brackets
        int br = 0xAA5A4030;
        g.fill(x, y, x + 8, y + 1, br);
        g.fill(x, y, x + 1, y + 6, br);
        g.fill(x + w - 8, y, x + w, y + 1, br);
        g.fill(x + w - 1, y, x + w, y + 6, br);
        g.fill(x, y + h - 1, x + 8, y + h, br);
        g.fill(x, y + h - 6, x + 1, y + h, br);
        g.fill(x + w - 8, y + h - 1, x + w, y + h, br);
        g.fill(x + w - 1, y + h - 6, x + w, y + h, br);

        String dim = (info.sizeX() > 0 && info.sizeY() > 0 && info.sizeZ() > 0)
                ? info.sizeX() + "×" + info.sizeY() + "×" + info.sizeZ()
                : "";
        String blocks = info.blocks() > 0 ? info.blocks() + "块" : "";
        String head = dim.isEmpty() ? blocks : (blocks.isEmpty() ? dim : dim + " · " + blocks);

        // dimension with ink shadow (faux engraved)
        if (!head.isEmpty()) {
            g.drawString(font, head, x + 6, y + 3, 0xFF3A2C1C, false);
            g.drawString(font, head, x + 5, y + 2, 0xFF8B6914, false);
            // underline rule
            int hw = font.width(head);
            g.fill(x + 5, y + 12, x + 5 + hw, y + 13, 0x886B4A28);
            g.fill(x + 5, y + 13, x + 5 + Math.min(hw, 24), y + 14, 0x44B84A2E);
        }

        String ana = info.compact();
        if (ana.isEmpty()) return;
        int chipX = x + 5;
        int chipY = y + 16;
        int maxX = x + w - 4;
        String[] parts = ana.split(" ");
        for (String part : parts) {
            if (part.isEmpty()) continue;
            int accent = chipAccent(part);
            int tw = font.width(part);
            if (chipX + tw + 8 > maxX) break;
            g.fill(chipX, chipY - 1, chipX + tw + 6, chipY + 9, 0x553A2C1C);
            g.fill(chipX + 1, chipY, chipX + tw + 5, chipY + 8, 0x33FFFFFF);
            g.fill(chipX, chipY - 1, chipX + 2, chipY + 9, accent);
            g.drawString(font, part, chipX + 3, chipY, 0xFF4A3828, false);
            chipX += tw + 9;
        }
    }

    private static int chipAccent(String part) {
        if (part.startsWith("火炮") || part.startsWith("钢") || part.startsWith("铸铁")
                || part.startsWith("青铜") || part.startsWith("机炮") || part.startsWith("双联")
                || part.startsWith("重机") || part.startsWith("鱼雷") || part.contains("炮")) {
            return 0xFFB84A2E;
        }
        if (part.startsWith("重") || part.startsWith("速") || part.contains("kn") || part.contains("重量")
                || part.contains("航速")) {
            return 0xFF6B5A45;
        }
        if (part.startsWith("动力") || part.contains("代理")) return 0xFFC9A227;
        if (part.startsWith("战舰") || part.startsWith("船舵") || part.startsWith("雷达")) return 0xFF2E8B6A;
        return 0xFF6B5A45;
    }

    private static void drawDraftMarks(GuiGraphics g, Font font, int px, int py, int pw, int ph) {
        g.drawString(font, "Σ", px + pw - 14, py + 14, MARK, false);
        g.drawString(font, "a²", px + 6, py + ph - 18, MARK, false);
        int step = Math.max(8, Math.min(pw, ph) / 10);
        for (int x = px + 8; x < px + pw - 8; x += step) {
            g.fill(x, py + ph - 3, x + 1, py + ph - 1, MARK);
            g.fill(x, py + 1, x + 1, py + 3, MARK);
        }
        for (int y = py + 12; y < py + ph - 8; y += step) {
            g.fill(px + 1, y, px + 3, y + 1, MARK);
            g.fill(px + pw - 3, y, px + pw - 1, y + 1, MARK);
        }
    }

    private static void paintFromArgb(GuiGraphics g, int ox, int oy, int drawW, int drawH,
                                      int[] argb, int gw, int gh,
                                      boolean drawNose, int noseDir, float alpha,
                                      ViewState st, byte[] elev, byte[] layer, boolean isTop) {
        paintFromArgb(g, ox, oy, drawW, drawH, argb, gw, gh, drawNose, noseDir, alpha, st, elev, layer, isTop, -1);
    }

    private static void paintFromArgb(GuiGraphics g, int ox, int oy, int drawW, int drawH,
                                      int[] argb, int gw, int gh,
                                      boolean drawNose, int noseDir, float alpha,
                                      ViewState st, byte[] elev, byte[] layer, boolean isTop,
                                      int noteView) {
        if (argb == null) return;

        int layerMask = st == null ? LAYER_ALL : (st.layerMask & LAYER_ALL);
        int hiElev = st == null ? -1 : st.highlightElev;
        boolean overlay = st != null && st.funcOverlay && layer != null;

        SchematicBlitCache.GpuKey gpuKey = new SchematicBlitCache.GpuKey(
                System.identityHashCode(argb), argb.length,
                System.identityHashCode(elev), System.identityHashCode(layer),
                layerMask, overlay, hiElev, gw, gh);
        SchematicBlitCache.Slot gpu = SchematicBlitCache.getIfPresent(gpuKey);
        int minC;
        int maxC;
        int minR;
        int maxR;
        if (gpu != null) {
            if (gpu.blank) return;
            minC = gpu.minC;
            maxC = gpu.maxC;
            minR = gpu.minR;
            maxR = gpu.maxR;
        } else {
            minC = gw;
            maxC = -1;
            minR = gh;
            maxR = -1;
            for (int r = 0; r < gh; r++) {
                for (int c = 0; c < gw; c++) {
                    int idx = r * gw + c;
                    if (argb[idx] == 0 || !layerVisible(layer, idx, layerMask)) continue;
                    if (c < minC) minC = c;
                    if (c > maxC) maxC = c;
                    if (r < minR) minR = r;
                    if (r > maxR) maxR = r;
                }
            }
            gpu = SchematicBlitCache.obtain(gpuKey, gw, gh);
            if (maxC < minC) {
                gpu.blank = true;
                return;
            }
            bakeShaded(gpu, argb, gw, gh, minC, maxC, minR, maxR, elev, layer, overlay, hiElev, layerMask);
        }

        int contentW = maxC - minC + 1;
        int contentH = maxR - minR + 1;
        float contentAspect = (contentW + 2f) / (contentH + 2f);
        float panelAspect = (float) drawW / (float) Math.max(1, drawH);
        int dw, dh;
        if (contentAspect >= panelAspect) {
            dw = drawW;
            dh = Math.max(6, Math.round(dw / contentAspect));
        } else {
            dh = drawH;
            dw = Math.max(6, Math.round(dh * contentAspect));
        }

        float zoom = st == null ? 1f : Math.max(1f, Math.min(4f, st.zoom));
        int zdw = Math.round(dw * zoom);
        int zdh = Math.round(dh * zoom);
        float panX = st == null ? 0f : st.panX;
        float panY = st == null ? 0f : st.panY;
        int px = ox + (drawW - zdw) / 2 + Math.round(panX * drawW);
        int py = oy + (drawH - zdh) / 2 + Math.round(panY * drawH);

        int blockPx = Math.max(2, Math.min(zdw / Math.max(1, contentW), zdh / Math.max(1, contentH)));
        // 细网格极贵：只在格子较大时画
        if (blockPx >= 5) {
            drawGrid(g, Math.max(ox, px), Math.max(oy, py),
                    Math.min(zdw, drawW), Math.min(zdh, drawH), Math.max(blockPx, 8));
        }

        int innerX = px + zdw / (contentW + 2);
        int innerY = py + zdh / (contentH + 2);
        int innerX2 = px + (contentW + 1) * zdw / (contentW + 2);
        int innerY2 = py + (contentH + 1) * zdh / (contentH + 2);
        int innerW = Math.max(1, innerX2 - innerX);
        int innerH = Math.max(1, innerY2 - innerY);
        SchematicBlitCache.blitContent(g, gpu, innerX, innerY, innerW, innerH, alpha);

        if (drawNose && noseDir >= 0) {
            drawNoseMarker(g, px, py, zdw, zdh, noseDir, alpha);
        }

        if (st != null && noteView >= 0) {
            if (noteView == BlueprintSchematicNotes.VIEW_TOP) {
                st.noteTopX = px;
                st.noteTopY = py;
                st.noteTopW = zdw;
                st.noteTopH = zdh;
                st.noteTopMinC = minC;
                st.noteTopMaxC = maxC;
                st.noteTopMinR = minR;
                st.noteTopMaxR = maxR;
            } else if (noteView == BlueprintSchematicNotes.VIEW_SIDE) {
                st.noteSideX = px;
                st.noteSideY = py;
                st.noteSideW = zdw;
                st.noteSideH = zdh;
                st.noteSideMinC = minC;
                st.noteSideMaxC = maxC;
                st.noteSideMinR = minR;
                st.noteSideMaxR = maxR;
            }
            if (st.notesOn || st.notesEditing) {
                int rot = noteView == BlueprintSchematicNotes.VIEW_TOP ? (st.noteTopRotate & 3) : 0;
                boolean flip = noteView == BlueprintSchematicNotes.VIEW_SIDE && st.noteSideFlip;
                drawNoteStrokes(g, st.notes, noteView, minC, maxC, minR, maxR, px, py, zdw, zdh,
                        contentW, contentH, flip, rot);
                if (st.draft != null && st.draft.view == noteView) {
                    drawOneStroke(g, st.draft, minC, maxC, minR, maxR, px, py, zdw, zdh,
                            contentW, contentH, flip, 0.85f, rot);
                }
            }
        }
    }

    private static void drawNoteStrokes(GuiGraphics g, BlueprintSchematicNotes notes, int view,
                                        int minC, int maxC, int minR, int maxR,
                                        int px, int py, int zdw, int zdh, int contentW, int contentH,
                                        boolean flipH, int rotateQ) {
        if (notes == null) return;
        for (BlueprintSchematicNotes.Stroke s : notes.strokes) {
            if (s.view != view) continue;
            drawOneStroke(g, s, minC, maxC, minR, maxR, px, py, zdw, zdh, contentW, contentH, flipH, 1f, rotateQ);
        }
    }

    private static void drawOneStroke(GuiGraphics g, BlueprintSchematicNotes.Stroke s,
                                      int minC, int maxC, int minR, int maxR,
                                      int px, int py, int zdw, int zdh, int contentW, int contentH,
                                      boolean flipH, float alpha, int rotateQ) {
        if (s == null || s.points.isEmpty()) return;
        int col = withAlpha(BlueprintSchematicNotes.PALETTE[s.color & 7], alpha);
        if (s.tool == BlueprintSchematicNotes.TOOL_ERASE) {
            col = withAlpha(0xFF888888, alpha * 0.45f);
        }
        if (s.tool == BlueprintSchematicNotes.TOOL_CIRCLE && s.points.size() >= 2) {
            short[] a = s.points.get(0);
            short[] b = s.points.get(s.points.size() - 1);
            int[] sa = mapNotePointRot(a[0], a[1], minC, minR, contentW, contentH, px, py, zdw, zdh, flipH, maxC, rotateQ);
            int[] sb = mapNotePointRot(b[0], b[1], minC, minR, contentW, contentH, px, py, zdw, zdh, flipH, maxC, rotateQ);
            int rad = Math.max(2, (int) Math.hypot(sb[0] - sa[0], sb[1] - sa[1]));
            drawCircleOutline(g, sa[0], sa[1], rad, col);
            return;
        }
        if (s.tool == BlueprintSchematicNotes.TOOL_TEXT) {
            short[] a = s.points.get(0);
            int[] sa = mapNotePointRot(a[0], a[1], minC, minR, contentW, contentH, px, py, zdw, zdh, flipH, maxC, rotateQ);
            String t = s.text == null || s.text.isEmpty() ? "·" : s.text;
            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int tw = font.width(t);
            g.fill(sa[0] - 1, sa[1] - 1, sa[0] + tw + 2, sa[1] + 9, withAlpha(0xFF2A1C14, alpha * 0.55f));
            g.drawString(font, t, sa[0], sa[1], col, false);
            return;
        }
        // pen / erase preview
        if (s.tool == BlueprintSchematicNotes.TOOL_ERASE) {
            for (short[] p : s.points) {
                int[] sp = mapNotePointRot(p[0], p[1], minC, minR, contentW, contentH, px, py, zdw, zdh, flipH, maxC, rotateQ);
                drawCircleOutline(g, sp[0], sp[1], 6, col);
                g.fill(sp[0] - 1, sp[1] - 1, sp[0] + 2, sp[1] + 2, col);
            }
            return;
        }
        int prevX = Integer.MIN_VALUE, prevY = Integer.MIN_VALUE;
        for (short[] p : s.points) {
            int[] sp = mapNotePointRot(p[0], p[1], minC, minR, contentW, contentH, px, py, zdw, zdh, flipH, maxC, rotateQ);
            if (prevX != Integer.MIN_VALUE) {
                drawLine(g, prevX, prevY, sp[0], sp[1], col);
            } else {
                g.fill(sp[0], sp[1], sp[0] + 2, sp[1] + 2, col);
            }
            prevX = sp[0];
            prevY = sp[1];
        }
    }

    private static int[] mapNotePointRot(int gx, int gy, int minC, int minR, int contentW, int contentH,
                                         int px, int py, int zdw, int zdh, boolean flipH, int maxC, int rotateQ) {
        int[] r = rotateNoteFwd(gx, gy, AircraftBlueprint.PREVIEW_W, AircraftBlueprint.PREVIEW_H, rotateQ);
        return mapNotePoint(r[0], r[1], minC, minR, contentW, contentH, px, py, zdw, zdh, flipH, maxC);
    }

    /** Canonical preview pixel → rotated display buffer (matches rotateArgb). */
    public static int[] rotateNoteFwd(int c, int r, int w, int h, int quarters) {
        quarters &= 3;
        return switch (quarters) {
            case 1 -> new int[]{h - 1 - r, c};
            case 2 -> new int[]{w - 1 - c, h - 1 - r};
            case 3 -> new int[]{r, w - 1 - c};
            default -> new int[]{c, r};
        };
    }

    /** Rotated display buffer → canonical preview pixel. */
    public static int[] rotateNoteInv(int c, int r, int w, int h, int quarters) {
        quarters &= 3;
        // inverse of fwd
        return switch (quarters) {
            case 1 -> new int[]{r, h - 1 - c}; // fwd: (c,r)->(h-1-r, c) so inv: (c',r')->(r', h-1-c')
            case 2 -> new int[]{w - 1 - c, h - 1 - r};
            case 3 -> new int[]{w - 1 - r, c}; // fwd: (c,r)->(r, w-1-c)
            default -> new int[]{c, r};
        };
    }

    private static int[] mapNotePoint(int gx, int gy, int minC, int minR, int contentW, int contentH,
                                      int px, int py, int zdw, int zdh, boolean flipH, int maxC) {
        int c = gx;
        if (flipH) c = maxC - (gx - minC);
        int lc = c - minC + 1;
        int lr = gy - minR + 1;
        int x = px + lc * zdw / (contentW + 2);
        int y = py + lr * zdh / (contentH + 2);
        return new int[]{x, y};
    }

    private static void drawLine(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int x = x0, y = y0;
        for (int i = 0; i < 512; i++) {
            g.fill(x, y, x + 2, y + 2, col);
            if (x == x1 && y == y1) break;
            int e2 = err * 2;
            if (e2 > -dy) {
                err -= dy;
                x += sx;
            }
            if (e2 < dx) {
                err += dx;
                y += sy;
            }
        }
    }

    private static void drawCircleOutline(GuiGraphics g, int cx, int cy, int r, int col) {
        int steps = Math.max(12, r * 2);
        int prevX = cx + r, prevY = cy;
        for (int i = 1; i <= steps; i++) {
            double a = i * Math.PI * 2 / steps;
            int x = cx + (int) Math.round(Math.cos(a) * r);
            int y = cy + (int) Math.round(Math.sin(a) * r);
            drawLine(g, prevX, prevY, x, y, col);
            prevX = x;
            prevY = y;
        }
    }

    /** Map mouse to preview pixel; view TOP or SIDE. Returns null if miss. */
    public static int[] pickNotePixel(double mx, double my, ViewState st, int view) {
        if (st == null) return null;
        int vx, vy, vw, vh, minC, maxC, minR, maxR;
        boolean flip;
        if (view == BlueprintSchematicNotes.VIEW_TOP) {
            vx = st.noteTopX;
            vy = st.noteTopY;
            vw = st.noteTopW;
            vh = st.noteTopH;
            minC = st.noteTopMinC;
            maxC = st.noteTopMaxC;
            minR = st.noteTopMinR;
            maxR = st.noteTopMaxR;
            flip = false;
        } else {
            vx = st.noteSideX;
            vy = st.noteSideY;
            vw = st.noteSideW;
            vh = st.noteSideH;
            minC = st.noteSideMinC;
            maxC = st.noteSideMaxC;
            minR = st.noteSideMinR;
            maxR = st.noteSideMaxR;
            flip = st.noteSideFlip;
        }
        if (vw <= 0 || vh <= 0 || maxC < minC) return null;
        if (mx < vx || my < vy || mx >= vx + vw || my >= vy + vh) return null;
        int contentW = maxC - minC + 1;
        int contentH = maxR - minR + 1;
        int lc = (int) ((mx - vx) * (contentW + 2) / (double) vw);
        int lr = (int) ((my - vy) * (contentH + 2) / (double) vh);
        int c = minC + lc - 1;
        int r = minR + lr - 1;
        if (flip) c = maxC - (c - minC);
        int w = AircraftBlueprint.PREVIEW_W;
        int h = AircraftBlueprint.PREVIEW_H;
        if (view == BlueprintSchematicNotes.VIEW_TOP) {
            int rot = st.noteTopRotate & 3;
            // display buffer size after rotate 90/270
            int dw = (rot == 1 || rot == 3) ? h : w;
            int dh = (rot == 1 || rot == 3) ? w : h;
            c = Mth.clamp(c, 0, dw - 1);
            r = Mth.clamp(r, 0, dh - 1);
            int[] can = rotateNoteInv(c, r, w, h, rot);
            c = Mth.clamp(can[0], 0, w - 1);
            r = Mth.clamp(can[1], 0, h - 1);
        } else {
            c = Mth.clamp(c, 0, w - 1);
            r = Mth.clamp(r, 0, h - 1);
        }
        return new int[]{c, r, view};
    }

    public static void beginNoteStroke(ViewState st, int view, int gx, int gy) {
        if (st == null || !st.notesEditing || !st.notesEditable) return;
        BlueprintSchematicNotes.Stroke s = new BlueprintSchematicNotes.Stroke();
        s.view = (byte) view;
        s.tool = (byte) st.noteTool;
        s.color = (byte) (st.noteColor & 7);
        s.text = st.noteStamp;
        s.points.add(new short[]{(short) gx, (short) gy});
        st.draft = s;
        if (st.noteTool == BlueprintSchematicNotes.TOOL_TEXT) {
            st.notes.addStroke(s);
            st.draft = null;
            st.notesDirty = true;
        }
    }

    public static void dragNoteStroke(ViewState st, int gx, int gy) {
        if (st == null || st.draft == null) return;
        if (st.draft.tool == BlueprintSchematicNotes.TOOL_CIRCLE) {
            if (st.draft.points.size() == 1) st.draft.points.add(new short[]{(short) gx, (short) gy});
            else {
                st.draft.points.set(st.draft.points.size() - 1, new short[]{(short) gx, (short) gy});
            }
            return;
        }
        if (st.draft.points.size() >= BlueprintSchematicNotes.MAX_POINTS) return;
        short[] last = st.draft.points.get(st.draft.points.size() - 1);
        if (Math.abs(last[0] - gx) + Math.abs(last[1] - gy) < 1) return;
        st.draft.points.add(new short[]{(short) gx, (short) gy});
    }

    public static void endNoteStroke(ViewState st) {
        if (st == null || st.draft == null) return;
        st.notes.addStroke(st.draft);
        st.draft = null;
        st.notesDirty = true;
    }

    private static int washFunctional(int baseArgb, int layerId) {
        int tint = switch (layerId) {
            case 1 -> 0xFFE8C84A; // power — softer amber
            case 2 -> 0xFFC45A3A; // weapon — muted rust
            case 3 -> 0xFF2CB89A; // helm/stock — quieter teal
            default -> 0;
        };
        if (tint == 0) return baseArgb;
        int br = (baseArgb >> 16) & 0xFF, bg = (baseArgb >> 8) & 0xFF, bb = baseArgb & 0xFF;
        int tr = (tint >> 16) & 0xFF, tg = (tint >> 8) & 0xFF, tb = tint & 0xFF;
        float t = 0.32f;
        int r = (int) (br * (1f - t) + tr * t);
        int g = (int) (bg * (1f - t) + tg * t);
        int b = (int) (bb * (1f - t) + tb * t);
        return 0xFF000000 | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
    }

    /** 弱点图：高对比红色荧光，透视开时穿透船体显示。 */
    private static int washWeakness(int baseArgb) {
        int tint = 0xFFFF143C;
        int br = (baseArgb >> 16) & 0xFF, bg = (baseArgb >> 8) & 0xFF, bb = baseArgb & 0xFF;
        int tr = (tint >> 16) & 0xFF, tg = (tint >> 8) & 0xFF, tb = tint & 0xFF;
        float t = 0.78f;
        int r = (int) (br * (1f - t) + tr * t) + 36;
        int g = (int) (bg * (1f - t) + tg * t);
        int b = (int) (bb * (1f - t) + tb * t) + 12;
        return 0xFF000000 | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
    }

    private static int clamp255(int v) {
        return Math.max(0, Math.min(255, v));
    }

    private static boolean layerVisible(byte[] layer, int idx, int mask) {
        if (mask == LAYER_ALL || layer == null || idx < 0 || idx >= layer.length) return true;
        int bit = 1 << (layer[idx] & 3);
        return (mask & bit) != 0;
    }

    private static int blendHighlight(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        r = Mth.clamp((r + ((HIGHLIGHT >> 16) & 0xFF)) / 2, 0, 255);
        g = Mth.clamp((g + ((HIGHLIGHT >> 8) & 0xFF)) / 2, 0, 255);
        b = Mth.clamp((b + (HIGHLIGHT & 0xFF)) / 2, 0, 255);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static void drawNoseMarker(GuiGraphics g, int px, int py, int dw, int dh,
                                       int noseDir, float alpha) {
        int cx = px + dw / 2;
        int cy = py + dh / 2;
        int col = withAlpha(NOSE, alpha);
        int tip;
        switch (noseDir & 3) {
            case 1 -> {
                tip = py + dh - 3;
                g.fill(cx - 4, tip - 5, cx + 5, tip - 4, col);
                g.fill(cx - 2, tip - 3, cx + 3, tip - 2, col);
                g.fill(cx, tip - 1, cx + 1, tip + 1, col);
            }
            case 2 -> {
                tip = px + 3;
                g.fill(tip + 4, cy - 4, tip + 5, cy + 5, col);
                g.fill(tip + 2, cy - 2, tip + 3, cy + 3, col);
                g.fill(tip - 1, cy, tip + 1, cy + 1, col);
            }
            case 3 -> {
                tip = py + 3;
                g.fill(cx - 4, tip + 4, cx + 5, tip + 5, col);
                g.fill(cx - 2, tip + 2, cx + 3, tip + 3, col);
                g.fill(cx, tip - 1, cx + 1, tip + 1, col);
            }
            default -> {
                tip = px + dw - 3;
                g.fill(tip - 5, cy - 4, tip - 4, cy + 5, col);
                g.fill(tip - 3, cy - 2, tip - 2, cy + 3, col);
                g.fill(tip - 1, cy, tip + 1, cy + 1, col);
            }
        }
    }

    private static int[] applyElevLight(int[] src, int w, int h) {
        int[] out = new int[src.length];
        for (int r = 0; r < h; r++) {
            float rowLight = 0.78f + 0.28f * (1f - r / (float) Math.max(1, h - 1));
            for (int c = 0; c < w; c++) {
                int p = src[r * w + c];
                out[r * w + c] = p == 0 ? 0 : scaleRgb(p, rowLight);
            }
        }
        return out;
    }

    private static void bakeShaded(SchematicBlitCache.Slot gpu, int[] argb, int gw, int gh,
                                  int minC, int maxC, int minR, int maxR,
                                  byte[] elev, byte[] layer, boolean overlay, int hiElev, int layerMask) {
        gpu.clearTransparent();
        gpu.minC = minC;
        gpu.maxC = maxC;
        gpu.minR = minR;
        gpu.maxR = maxR;
        gpu.blank = false;
        int contentW = maxC - minC + 1;
        int contentH = maxR - minR + 1;
        for (int r = minR; r <= maxR; r++) {
            for (int c = minC; c <= maxC; c++) {
                int idx = r * gw + c;
                int color = argb[idx];
                if (color == 0 || !layerVisible(layer, idx, layerMask)) continue;
                float nx = contentW <= 1 ? 0.5f : (c - minC) / (float) (contentW - 1);
                float ny = contentH <= 1 ? 0.5f : (r - minR) / (float) (contentH - 1);
                float light = 0.88f + 0.18f * (1f - nx) * 0.55f + 0.14f * (1f - ny);
                boolean edge = peek(argb, gw, gh, c - 1, r) == 0
                        || peek(argb, gw, gh, c + 1, r) == 0
                        || peek(argb, gw, gh, c, r - 1) == 0
                        || peek(argb, gw, gh, c, r + 1) == 0;
                int shaded = scaleRgb(color, edge ? light * 0.88f : light);
                int e = elev == null ? 0xFF : (elev[idx] & 0xFF);
                if (hiElev >= 0 && e != 0xFF && Math.abs(e - hiElev) <= 8) {
                    shaded = blendHighlight(shaded);
                }
                if (overlay && idx < layer.length) {
                    int raw = layer[idx] & 0xFF;
                    if ((raw & BlueprintShipClassify.WEAKNESS_FLAG) != 0) {
                        shaded = washWeakness(shaded);
                    } else {
                        int lid = raw & 3;
                        if (lid != 0) shaded = washFunctional(shaded, lid);
                    }
                }
                gpu.setPixelArgb(c, r, shaded);
            }
        }
        gpu.upload();
    }

    private static int[] cachedFlipH(int[] src, int w, int h) {
        if (src == null) return null;
        int[] hit = FLIP_I_CACHE.get(src);
        if (hit != null && hit.length == src.length) return hit;
        int[] out = flipH(src, w, h);
        FLIP_I_CACHE.put(src, out);
        return out;
    }

    private static byte[] cachedFlipHBytes(byte[] src, int w, int h) {
        if (src == null) return null;
        byte[] hit = FLIP_B_CACHE.get(src);
        if (hit != null && hit.length == src.length) return hit;
        byte[] out = flipHBytes(src, w, h);
        FLIP_B_CACHE.put(src, out);
        return out;
    }

    private static int[] cachedElevLight(int[] src, int w, int h) {
        if (src == null) return null;
        int[] hit = ELEV_LIT_CACHE.get(src);
        if (hit != null && hit.length == src.length) return hit;
        int[] out = applyElevLight(src, w, h);
        ELEV_LIT_CACHE.put(src, out);
        return out;
    }

    private static ArgbView topView(byte[] topRgb, byte[] topElev, byte[] topLayer, int rotateQuarters) {
        int w = AircraftBlueprint.PREVIEW_W;
        int h = AircraftBlueprint.PREVIEW_H;
        int[] src = unpackRgb565(topRgb, w, h);
        return rotateArgb(src, topElev, topLayer, w, h, rotateQuarters);
    }

    private static int[] unpackRgb565(byte[] rgb565, int w, int h) {
        if (rgb565 == null || rgb565.length < w * h * 2) {
            return new int[w * h];
        }
        int[] hit = UNPACK_CACHE.get(rgb565);
        if (hit != null && hit.length == w * h) return hit;
        int[] out = new int[w * h];
        for (int r = 0; r < h; r++) {
            for (int c = 0; c < w; c++) {
                out[r * w + c] = AircraftBlueprint.peekRgb565(rgb565, c, r);
            }
        }
        UNPACK_CACHE.put(rgb565, out);
        return out;
    }

    private static int[] flipH(int[] src, int w, int h) {
        int[] out = new int[src.length];
        for (int r = 0; r < h; r++) {
            for (int c = 0; c < w; c++) {
                out[r * w + (w - 1 - c)] = src[r * w + c];
            }
        }
        return out;
    }

    private static byte[] flipHBytes(byte[] src, int w, int h) {
        byte[] out = new byte[src.length];
        for (int r = 0; r < h; r++) {
            for (int c = 0; c < w; c++) {
                out[r * w + (w - 1 - c)] = src[r * w + c];
            }
        }
        return out;
    }

    private record ArgbView(int[] pixels, byte[] elev, byte[] layer, int width, int height) {}

    private static ArgbView rotateArgb(int[] src, byte[] elevSrc, byte[] layerSrc, int w, int h, int quarters) {
        quarters = quarters & 3;
        if (quarters == 0) return new ArgbView(src, elevSrc, layerSrc, w, h);
        RotCacheKey key = new RotCacheKey(System.identityHashCode(src), System.identityHashCode(elevSrc),
                System.identityHashCode(layerSrc), quarters, w, h);
        ArgbView hit = ROT_CACHE.get(key);
        if (hit != null) return hit;
        ArgbView made;
        if (quarters == 2) {
            int[] out = new int[src.length];
            byte[] eOut = elevSrc == null ? null : new byte[elevSrc.length];
            byte[] lOut = layerSrc == null ? null : new byte[layerSrc.length];
            for (int r = 0; r < h; r++) {
                for (int c = 0; c < w; c++) {
                    int di = (h - 1 - r) * w + (w - 1 - c);
                    int si = r * w + c;
                    out[di] = src[si];
                    if (eOut != null) eOut[di] = elevSrc[si];
                    if (lOut != null) lOut[di] = layerSrc[si];
                }
            }
            made = new ArgbView(out, eOut, lOut, w, h);
        } else {
            int nw = h;
            int nh = w;
            int[] out = new int[nw * nh];
            byte[] eOut = elevSrc == null ? null : new byte[nw * nh];
            byte[] lOut = layerSrc == null ? null : new byte[nw * nh];
            for (int r = 0; r < h; r++) {
                for (int c = 0; c < w; c++) {
                    int color = src[r * w + c];
                    int nr;
                    int nc;
                    if (quarters == 1) {
                        nr = c;
                        nc = h - 1 - r;
                    } else {
                        nr = w - 1 - c;
                        nc = r;
                    }
                    int di = nr * nw + nc;
                    out[di] = color;
                    if (eOut != null) eOut[di] = elevSrc[r * w + c];
                    if (lOut != null) lOut[di] = layerSrc[r * w + c];
                }
            }
            made = new ArgbView(out, eOut, lOut, nw, nh);
        }
        ROT_CACHE.put(key, made);
        return made;
    }

    private static int peek(int[] argb, int w, int h, int c, int r) {
        if (c < 0 || r < 0 || c >= w || r >= h) return 0;
        return argb[r * w + c];
    }

    private static void drawGrid(GuiGraphics g, int ox, int oy, int dw, int dh, int step) {
        step = Math.max(2, step);
        for (int x = ox; x <= ox + dw; x += step) {
            boolean major = ((x - ox) / step) % 4 == 0;
            g.fill(x, oy, x + 1, oy + dh, major ? GRID_MAJOR : GRID);
        }
        for (int y = oy; y <= oy + dh; y += step) {
            boolean major = ((y - oy) / step) % 4 == 0;
            g.fill(ox, y, ox + dw, y + 1, major ? GRID_MAJOR : GRID);
        }
    }

    private static final WeakHashMap<int[], Boolean> BLANK_CACHE = new WeakHashMap<>();

    private static boolean isBlank(int[] argb) {
        if (argb == null) return true;
        Boolean hit = BLANK_CACHE.get(argb);
        if (hit != null) return hit;
        boolean blank = true;
        for (int p : argb) {
            if (p != 0) {
                blank = false;
                break;
            }
        }
        BLANK_CACHE.put(argb, blank);
        return blank;
    }

    private static int scaleRgb(int argb, float f) {
        int a = (argb >>> 24) & 0xFF;
        int r = Mth.clamp((int) (((argb >> 16) & 0xFF) * f), 0, 255);
        int g = Mth.clamp((int) (((argb >> 8) & 0xFF) * f), 0, 255);
        int b = Mth.clamp((int) ((argb & 0xFF) * f), 0, 255);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int withAlpha(int argb, float alpha) {
        int a = Mth.clamp((int) (((argb >>> 24) & 0xFF) * alpha), 0, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
