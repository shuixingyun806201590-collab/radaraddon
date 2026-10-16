package com.yourname.radaraddon.newspaper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** 报纸 id / 插图目录 / 默认稿。 */
public final class NewsPaperCatalog {

    public static final int PAGE_U = 1000;
    public static final int PAGE_V = 1000;
    public static final int MAX_PAGES = 8;
    public static final int MAX_BLOCKS = 36;
    public static final int MAX_ISSUES = 32;
    public static final int MAX_TITLE = 80;
    public static final int MAX_BODY = 700;
    public static final int MAX_JSON = 16000;
    public static final int MAX_DAILY_NEWS = 11;
    public static final int MAX_DAILY_LINE = 180;
    public static final int MAIN_BLOCK = 7;
    public static final int MAX_IMAGE_BYTES = 96 * 1024;
    public static final int MAX_IMAGE_PX = 256;
    public static final Pattern ID = Pattern.compile("^[a-z][a-z0-9_]{0,23}$");
    public static final Pattern FIGURE_FILE = Pattern.compile("^[a-z0-9_]{1,40}\\.png$");

    /** TAOV 0.7.17 大冒险日报插图 + 本模组占位。运行时读 taov_core 贴图，没有则缺纹理。 */
    public static final String[] ILLUSTRATIONS = {
            "taov_core:textures/gui/economy_daily/news0.png",
            "taov_core:textures/gui/economy_daily/news1.png",
            "taov_core:textures/gui/economy_daily/news2.png",
            "taov_core:textures/gui/economy_daily/news3.png",
            "taov_core:textures/gui/economy_daily/news4.png",
            "taov_core:textures/gui/economy_daily/daily_adv_0.png",
            "taov_core:textures/gui/economy_daily/daily_adv_1.png",
            "taov_core:textures/gui/economy_daily/daily_adv_2.png",
            "taov_core:textures/gui/economy_daily/daily_adv_3.png",
            "taov_core:textures/gui/economy_daily/daily_adv_4.png",
            "taov_core:textures/gui/economy_daily/battleship_moon.png",
            "taov_core:textures/gui/economy_daily/calm_and_peaceful.png",
            "taov_core:textures/gui/economy_daily/dead_wisper.png",
            "taov_core:textures/gui/economy_daily/emerald_rush.png",
            "taov_core:textures/gui/economy_daily/headache.png",
            "taov_core:textures/gui/economy_daily/riot.png",
            "taov_core:textures/gui/economy_daily/tech_fever.png",
            "taov_core:textures/gui/economy_daily/torpedo_unsold.png",
            "taov_core:textures/gui/economy_daily/wild_hunt.png"
    };

    private NewsPaperCatalog() {}

    public static String sanitizeId(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.length() > 24) s = s.substring(0, 24);
        if (!ID.matcher(s).matches()) return "";
        return s;
    }

    public static String nextBlockId(NewsPaperIssue issue, String prefix) {
        String p = sanitizeId(prefix);
        if (p.isEmpty()) p = "blk";
        for (int n = 1; n < 99; n++) {
            String id = p + n;
            if (issue.byId(id) == null) return id;
        }
        return p + System.currentTimeMillis() % 1000;
    }

    public static String nextIssueId(NewsPaperSavedData data, String want) {
        String id = sanitizeId(want);
        if (!id.isEmpty() && data.get(id) == null) return id;
        for (int n = 1; n <= MAX_ISSUES; n++) {
            String cand = "issue_" + n;
            if (data.get(cand) == null) return cand;
        }
        return "issue_x";
    }

    public static NewsPaperBlock newBlock(NewsPaperBlockKind kind, int page, String id) {
        NewsPaperBlock b = new NewsPaperBlock();
        b.id = id == null ? "blk" : id;
        b.page = page;
        b.kind = kind == null ? NewsPaperBlockKind.BODY : kind;
        switch (b.kind) {
            case HEADLINE -> {
                b.x = 40;
                b.y = 70;
                b.w = 920;
                b.h = 90;
                b.scale = 1.6f;
                b.align = "center";
            }
            case SUBHEAD -> {
                b.x = 40;
                b.y = 165;
                b.w = 920;
                b.h = 50;
                b.align = "center";
            }
            case BODY -> {
                b.x = 40;
                b.y = 230;
                b.w = 450;
                b.h = 520;
            }
            case IMAGE -> {
                b.x = 520;
                b.y = 230;
                b.w = 440;
                b.h = 300;
                b.image = ILLUSTRATIONS[0];
            }
            case AD -> {
                b.x = 40;
                b.y = 780;
                b.w = 920;
                b.h = 180;
            }
            case PULLQUOTE -> {
                b.x = 520;
                b.y = 560;
                b.w = 440;
                b.h = 180;
                b.align = "center";
                b.scale = 1.15f;
            }
            case BYLINE -> {
                b.x = 40;
                b.y = 40;
                b.w = 400;
                b.h = 28;
            }
            case TICKER -> {
                b.x = 40;
                b.y = 960;
                b.w = 920;
                b.h = 32;
            }
            case BOX -> {
                b.x = 520;
                b.y = 560;
                b.w = 440;
                b.h = 200;
            }
            case RULE -> {
                b.x = 40;
                b.y = 155;
                b.w = 920;
                b.h = 8;
            }
        }
        b.clamp();
        return b;
    }

    public static int illustrationIndex(String image) {
        if (image == null || image.isBlank()) return 0;
        for (int i = 0; i < ILLUSTRATIONS.length; i++) {
            if (ILLUSTRATIONS[i].equals(image)) return i;
        }
        return 0;
    }

    public static String cycleIllustration(String current, int dir) {
        int i = illustrationIndex(current);
        int n = ILLUSTRATIONS.length;
        int next = ((i + dir) % n + n) % n;
        return ILLUSTRATIONS[next];
    }

    public static String illustrationLabel(String image) {
        if (image == null || image.isBlank()) return "世界事件默认图";
        int slash = image.lastIndexOf('/');
        String name = slash >= 0 ? image.substring(slash + 1) : image;
        if (name.endsWith(".png")) name = name.substring(0, name.length() - 4);
        return name;
    }

    public static String sanitizeFigure(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        for (String known : ILLUSTRATIONS) {
            if (known.equals(s)) return s;
        }
        String prefix = "taov_core:textures/gui/economy_daily/";
        if (s.startsWith(prefix) && s.length() < 96) {
            String file = s.substring(prefix.length());
            if (FIGURE_FILE.matcher(file).matches()) return s;
        }
        return "";
    }

    public static NewsPaperIssue seedDaily() {
        NewsPaperIssue i = new NewsPaperIssue();
        i.id = "daily";
        i.title = "大冒险日报";
        i.subtitle = "公司电台 · 海上号外";
        i.volume = "创刊号";
        i.dateLabel = "今日";
        i.published = true;
        i.front = true;

        NewsPaperBlock by = newBlock(NewsPaperBlockKind.BYLINE, 0, "by");
        by.title = "";
        by.body = "编辑部 · 公司电台供稿";

        NewsPaperBlock head = newBlock(NewsPaperBlockKind.HEADLINE, 0, "head");
        head.title = "电台开张，科技与工厂同刊见报";
        head.body = "";

        NewsPaperBlock rule = newBlock(NewsPaperBlockKind.RULE, 0, "rule");

        NewsPaperBlock body = newBlock(NewsPaperBlockKind.BODY, 0, "body");
        body.title = "";
        body.body = "本报讯  公司电台即日起增发自制报纸。版面可自由摆头条、双栏正文、插图与广告，能力对齐电台内的科技树与工厂配方编辑器。\n\n"
                + "TAOV《大冒险日报》仍是世界事件流水：击沉、占岛、商队与随机广告，条目写在语言文件里，打开物品时从世界统计里抽出来排版。它没有给OP改稿的入口。\n\n"
                + "本刊补上这一块：保存到世界存档，可出版、可打印成物品、可把广告句塞进 TAOV 报纸的 customAd 栏。";

        NewsPaperBlock img = newBlock(NewsPaperBlockKind.IMAGE, 0, "img");
        img.image = "taov_core:textures/gui/economy_daily/battleship_moon.png";
        img.title = "月下舰影";

        NewsPaperBlock quote = newBlock(NewsPaperBlockKind.PULLQUOTE, 0, "quote");
        quote.body = "「没有什么能够阻止您与菜鸟航空的假日旅行。」——隔壁专栏广告";

        NewsPaperBlock ad = newBlock(NewsPaperBlockKind.AD, 0, "ad");
        ad.title = "今日广告";
        ad.body = "海军食堂新品：海军牛肉面 25 券。订购海员套餐赠海军气泡水。数量有限，先到先得。（本栏可改）";

        NewsPaperBlock tick = newBlock(NewsPaperBlockKind.TICKER, 0, "tick");
        tick.body = "重大新闻 · 点公司电台「报纸」阅读 · OP 用 /gal news 打开编辑器";

        i.blocks.add(by);
        i.blocks.add(head);
        i.blocks.add(rule);
        i.blocks.add(body);
        i.blocks.add(img);
        i.blocks.add(quote);
        i.blocks.add(ad);
        i.blocks.add(tick);

        NewsPaperBlock h2 = newBlock(NewsPaperBlockKind.HEADLINE, 1, "h2");
        h2.title = "编辑器怎么用";
        NewsPaperBlock b2 = newBlock(NewsPaperBlockKind.BODY, 1, "b2");
        b2.x = 40;
        b2.w = 920;
        b2.body = "左列选期号，中间是报纸画布：拖块摆栏，角点缩放。右侧改标题/正文/插图（循环 TAOV 日报那套 news0–4、月下战舰、绿宝石热潮等）。\n\n"
                + "底栏：新期、新块、新页、保存、发布、预览、导出、印发、注入TAOV。\n\n"
                + "导出写到游戏目录 radaraddon/news/*.json，和科技包同级。export default 会写回开发目录，下次打包即成内置创刊号。";
        NewsPaperBlock img2 = newBlock(NewsPaperBlockKind.IMAGE, 1, "img2");
        img2.x = 40;
        img2.y = 620;
        img2.w = 440;
        img2.h = 280;
        img2.image = "taov_core:textures/gui/economy_daily/tech_fever.png";
        img2.title = "技术热";
        NewsPaperBlock box = newBlock(NewsPaperBlockKind.BOX, 1, "box");
        box.x = 520;
        box.y = 620;
        box.body = "插图来自 taov_core 日报 GUI。没装 TAOV 时显示缺纹理框，字稿仍可编。";
        i.blocks.add(h2);
        i.blocks.add(b2);
        i.blocks.add(img2);
        i.blocks.add(box);
        i.clamp();
        return i;
    }

    public static void installJarDefault(NewsPaperSavedData data) {
        if (data == null || !data.issues.isEmpty()) return;
        try (InputStream in = NewsPaperCatalog.class.getResourceAsStream("/data/radaraddon/news/default.json")) {
            if (in != null) {
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                List<NewsPaperIssue> loaded = readIssues(o);
                if (!loaded.isEmpty()) {
                    for (NewsPaperIssue issue : loaded) data.put(issue);
                    if (o.has("current")) data.currentId = sanitizeId(o.get("current").getAsString());
                    if (data.currentId.isEmpty()) data.currentId = loaded.get(0).id;
                    return;
                }
            }
        } catch (Exception ignored) {
        }
        NewsPaperIssue seed = seedDaily();
        data.put(seed);
        data.currentId = seed.id;
    }

    public static List<NewsPaperIssue> readIssues(JsonObject o) {
        List<NewsPaperIssue> out = new ArrayList<>();
        if (o == null) return out;
        JsonArray arr = null;
        if (o.has("issues") && o.get("issues").isJsonArray()) arr = o.getAsJsonArray("issues");
        else if (o.has("issue") && o.get("issue").isJsonObject()) {
            NewsPaperIssue one = NewsPaperIssue.fromJson(o.getAsJsonObject("issue"));
            if (!one.id.isEmpty()) out.add(one);
            return out;
        }
        if (arr == null) return out;
        for (JsonElement e : arr) {
            if (!e.isJsonObject()) continue;
            NewsPaperIssue i = NewsPaperIssue.fromJson(e.getAsJsonObject());
            if (!i.id.isEmpty()) out.add(i);
        }
        return out;
    }
}
