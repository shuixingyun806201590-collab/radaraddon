package com.yourname.radaraddon.client.lesson;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * 第三课：ANT / SHR / IFF / FTT / A射B导。三艘 AI 船。必须顶层类。
 */
public final class LessonIff {

    private LessonIff() {}

    public static LessonSpec build() {
        LessonSpec s = new LessonSpec("iff", "IFF · A射B导");
        s.yaw = 48f;
        s.pitch = 16f;
        s.zoom = 0.72f;
        addSea(s);

        float ax = 18.6f, ay = 1.2f, az = 5.4f;
        float hx = 21.8f, hy = 1.2f, hz = 18.6f;
        s.actor(LessonActor.parked("bravo", "own", "BRAVO",
                LessonHulls.prismarine(), 0.34f, 7.2f, 1.15f, 12.0f, 90f));
        s.actor(LessonActor.parked("alpha", "friend", "ALPHA",
                LessonHulls.midshipman(), 0.34f, ax, ay, az, 205f));
        s.actor(LessonActor.parked("hostile", "surf", "GOLIATH",
                LessonHulls.goliah(), 0.36f, hx, hy, hz, 28f));
        s.actor(LessonActor.flyby("shot", "air", "AAM",
                List.of(), 1f,
                ax, ay + 1.7f, az, 120f,
                hx, hy + 1.1f, hz, 0.0085f));
        addCues(s);
        return s;
    }

    private static void addCues(LessonSpec s) {
        int last = Math.max(0, s.cells.size() - 1);
        s.cue(beat(0, "三艘 AI 船。左前 BRAVO 是 B：搜索+照射。右后 ALPHA 是 A：挂架开火。对面 GOLIATH 是目标。滚轮放大左侧，不会再被弹回去。",
                range(0, last), "", -1, -1, -1, 48f, 16f)
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(130, "打开 BRAVO 搜索。跟真机同一页：左 PPI，右 MODE / RANGE，IFF、DL，底栏 PWR / ANT / TO FC。波段在馈源上调。",
                new int[0], "scan", -1, -1, -1, 46f, 16f)
                .withGui("search", "scan", true)
                .withFocus("wide")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(260, "底栏 ANT。搜索自己不辐射，必须先绑碟。真机这一页叫 ANTENNA IDENT：ID、SET、行尾 SHR / EXC / CLR。",
                new int[0], "", -1, -1, -1, 42f, 18f)
                .withGui("search", "ant", true)
                .withFocus("ant")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(390, "点 ID 旁 SET，把本舰 BRAVO 碟绑上。没绑 PPI 写 NO FEED，扫不到东西。",
                new int[0], "", -1, -1, -1, 40f, 18f)
                .withGui("search", "bind", true)
                .withFocus("bind")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(520, "行尾 SHR。分享之后，ALPHA 的火控才能在 ANT 页输入 BRAVO 远程绑这面碟。不 SHR，A 锁不到 B 探到的目标。",
                new int[0], "link", -1, -1, -1, 38f, 16f)
                .withGui("search", "share", true)
                .withFocus("share")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(660, "IFF 四位数字。两船写成同一个非零码。远程 ANT / 数据链都看这个码，IFF=0 链不上。点 SET。",
                new int[0], "", -1, -1, -1, 40f, 18f)
                .withGui("search", "iff_set", true)
                .withFocus("iff")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(800, "左侧：BRAVO 转圈照射。绿线扫到谁，谁就是 B 探到的接触。ALPHA 变蓝点 FND，GOLIATH 仍是未知 SURF。",
                new int[0], "detect", -1, -1, -1, 52f, 14f)
                .withGui("search", "scan", false)
                .withFocus("wide")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(960, "别打 FND。点航迹表 TYP 不是 FND 的那行，锁 GOLIATH。这是 B 的搜索航迹。",
                new int[0], "ping", -1, -1, -1, 44f, 16f)
                .withGui("search", "lock_foe", true)
                .withFocus("tracks")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(1100, "底栏 TO FC。点一下：搜索把敌舰航迹交出去。这一页仍是搜索，还没有打开火控。",
                new int[0], "link", -1, -1, -1, 42f, 16f)
                .withGui("search", "handoff", true)
                .withFocus("handoff")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(1280, "还停在搜索。PPI 上 GOLIATH 锁着。跨船单靠 TO FC 不够，A 还要去自己的火控 ANT 远程绑 B 的碟。",
                new int[0], "", -1, -1, -1, 40f, 16f)
                .withGui("search", "tracks", false)
                .withFocus("ppi")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(1460, "搜索页看完了。下一步才关搜索、打开 ALPHA 的火控。别提前切。",
                new int[0], "", -1, -1, -1, 44f, 16f)
                .withGui("search", "scan", false)
                .withFocus("wide")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(1640, "现在才打开 ALPHA 火控。底栏 ANT。ID 填 BRAVO，点 SET：远程绑 B 的碟。",
                new int[0], "", -1, -1, -1, 40f, 18f)
                .withGui("track", "fcr_ant", true)
                .withFocus("fcr_ant")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(1800, "SET 远程绑上。左栏 RF REMOTE。这就是 A 能锁定 B 雷达接获目标的原因。",
                new int[0], "", -1, -1, -1, 38f, 16f)
                .withGui("track", "remote", true)
                .withFocus("remote")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(1960, "FTT：B 把航迹导给 A。左侧敌舰蓝色外轮廓闪烁；绿线是 B 照射，蓝线是导引链路。",
                new int[0], "ftt", -1, -1, -1, 54f, 12f)
                .withGui("track", "ftt", true)
                .withFocus("wide")
                .withActor("alpha,bravo,hostile"));
        s.cue(beat(2140, "A射B导：ALPHA 射弹，BRAVO 继续照射。点「发射」。弹从 ALPHA 离架，不是从本舰。",
                new int[0], "shot", -1, -1, -1, 58f, 12f)
                .withGui("track", "fire", true)
                .withFocus("fire")
                .withActor("alpha,bravo,hostile,shot"));
        s.cue(beat(2320, "命中 GOLIATH。记住：ANT 绑碟 → SHR → IFF 同码 → B 探测 → TO FC → A 火控远程绑 → FTT → A 射。空格暂停，R 重播。",
                new int[0], "ring", -1, -1, -1, 50f, 16f)
                .withGui("track", "kill_hostile", false)
                .withFocus("wide")
                .withActor("alpha,bravo"));
    }

    private static void addSea(LessonSpec s) {
        BlockState seaA = Blocks.DARK_PRISMARINE.defaultBlockState();
        BlockState seaB = Blocks.PRISMARINE.defaultBlockState();
        BlockState seaC = Blocks.CYAN_TERRACOTTA.defaultBlockState();
        for (int x = 0; x <= 28; x++) {
            for (int z = 0; z <= 28; z++) {
                BlockState sea = ((x + z) & 1) == 0 ? seaA : seaB;
                if (x == 0 || z == 0 || x == 28 || z == 28) sea = seaC;
                s.add(new LessonCell(x, 0, z, sea).tagged("sea", false));
            }
        }
    }

    private static LessonCue beat(int at, String text, int[] reveal, String fx, int fxCell,
                                  int pingTo, int outline, float yaw, float pitch) {
        return new LessonCue(at, text, reveal, fx, fxCell, pingTo, outline, yaw, pitch);
    }

    private static int[] range(int a, int bInclusive) {
        if (a < 0 || bInclusive < a) return new int[0];
        int n = bInclusive - a + 1;
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = a + i;
        return out;
    }
}
