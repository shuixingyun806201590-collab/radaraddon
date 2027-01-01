package com.yourname.radaraddon.client.screen;

import net.minecraft.nbt.CompoundTag;

/** Read only the selected issue. The caller supplies either its frozen clock or the live countdown. */
public final class DispatchColumn {
    private DispatchColumn() {}

    public static String prose(long issue, CompoundTag board, String heartbeat) {
        int held = board.getInt("cities"), total = board.getInt("total");
        int ships = board.getInt("ships"), planes = board.getInt("planes"), armor = board.getInt("armor");
        int special = board.getInt("special"), limbs = board.getInt("limbs");
        String capital = total <= 1 ? "待规划" : board.getBoolean("unlocked") ? "已解锁"
                : "还差" + board.getInt("remaining") + "城";
        String enemy = board.getString("enemy");
        if (enemy.isBlank()) enemy = "未报";
        if (heartbeat == null || heartbeat.isBlank()) heartbeat = board.getString("pulse");
        if (heartbeat.isBlank()) heartbeat = "未报";
        String project = board.getString("research");
        int pct = board.getInt("progress");
        boolean active = !project.isBlank() && !"暂无项目".equals(project);
        String research = active ? "「" + project + "」进度" + pct + "%" : "暂无项目（" + pct + "%）";
        String tally = "敌舰" + ships + "艘、敌机" + planes + "架、装甲" + armor + "辆";
        String cities = held + "/" + total + "城";
        int number = issue < 1 ? 1 : (int) ((issue - 1) % 30) + 1;
        String column = switch (number) {
            case 1 -> "值班参谋草草核对了一遍。全区" + total + "座城，目前拿下" + held + "座。敌情栏写着“" + enemy
                    + "”，战争心跳" + heartbeat + "。战果账面记着" + tally + "。每日任务批结" + special
                    + "次，首都总攻" + capital + "。研发处补了一笔，" + research + "。";
            case 2 -> "截至今晨电传，解放进度停在" + cities + "，首都总攻" + capital + "。战争心跳" + heartbeat
                    + "，敌军状态为“" + enemy + "”。海、空、陆三栏分别打了" + ships + "、" + planes + "、" + armor
                    + "个红叉。每日任务完成" + special + "次。研发电文说，" + research + "。";
            case 3 -> "本周报销单据显示，我方共敲掉" + tally + "。全区" + total + "座城已控制" + held
                    + "座，首都总攻一栏写着“" + capital + "”。敌情为“" + enemy + "”，战争心跳" + heartbeat
                    + "。每日任务结案" + special + "次。研发科附单，" + research + "。";
            case 4 -> "传真机刚吐出一行小字。全区" + total + "座城，已有" + held + "座在手，首都总攻" + capital
                    + "。每日任务已结案" + special + "次，研发部门报称" + research + "。再往下看，敌情“" + enemy
                    + "”，战争心跳" + heartbeat + "。累计战果为" + tally + "。";
            case 5 -> "沙盘室连夜统计，海上击沉敌舰" + ships + "艘，空中击落敌机" + planes + "架，陆上清点出" + armor
                    + "辆敌方装甲残骸。地图上已解放" + cities + "，首都总攻" + capital + "。敌军状态“" + enemy
                    + "”，战争心跳" + heartbeat + "。每日任务完成" + special + "次。研发方面，" + research + "。";
            case 6 -> "别问战线到哪了，看数就行。全区" + total + "座城拿下" + held + "座，每日任务办成" + special
                    + "次。首都总攻" + capital + "。敌情眼下是“" + enemy + "”，战争心跳" + heartbeat
                    + "。战果簿上划掉了" + tally + "。科研科也挤进来一句，" + research + "。";
            case 7 -> "据 OKB-07 财务科核验（含合理误差），战果计" + tally + "，每日任务结清" + special
                    + "次。城建处确认已解放" + cities + "，首都总攻" + capital + "。敌情登记为“" + enemy
                    + "”，战争心跳" + heartbeat + "。研发进度另附，" + research + "。";
            case 8 -> "铅笔批注版。敌军？" + enemy + "。战争心跳？" + heartbeat + "。战果？" + ships + "艘船、" + planes
                    + "只铁鸟、" + armor + "辆铁壳子。城呢？全区" + total + "座，咱们占了" + held
                    + "座。首都总攻" + capital + "。每日任务办成" + special + "次。研发呢？" + research + "。";
            case 9 -> "电台底噪里勉强听清几个数字。已解放" + cities + "，每日任务累计完成" + special
                    + "次。敌舰沉了" + ships + "艘，敌机掉了" + planes + "架，装甲账上记着" + armor
                    + "辆残骸。首都总攻" + capital + "，敌情“" + enemy + "”，战争心跳" + heartbeat + "。研发回电，" + research + "。";
            case 10 -> "指挥室黑板今日更新。首都总攻" + capital + "，战争心跳" + heartbeat + "，敌军状态“" + enemy
                    + "”。已划销" + tally + "。全区" + total + "座城，实控" + held + "座。每日任务完成" + special
                    + "次。粉笔还剩半截，够写完研发进度，" + research + "。";
            case 11 -> "档案柜第7层抽出一份备忘录。全区" + total + "座城，已有" + held + "座插上我方旗帜，首都总攻"
                    + capital + "。敌军状态“" + enemy + "”，战争心跳" + heartbeat + "。顺手记下每日任务" + special
                    + "次，累计战果" + tally + "。研发栏写着" + research + "。";
            case 12 -> "情报官一边喝冷茶一边念稿。海上少了" + ships + "艘敌舰，天上掉了" + planes + "架敌机，地上多出"
                    + armor + "辆装甲残骸。已解放" + cities + "，首都总攻" + capital + "。敌情“" + enemy
                    + "”，战争心跳" + heartbeat + "。每日任务完成" + special + "次。科研进度也念了，" + research + "。";
            case 13 -> "简短通报（省纸模式）。城，已取" + cities + "。首都总攻" + capital + "。敌情“" + enemy
                    + "”，战争脉搏" + heartbeat + "。战果，沉舰" + ships + "艘、击落敌机" + planes + "架、毁甲" + armor
                    + "辆。特动已结" + special + "次。研发，" + research + "。";
            case 14 -> "后勤卡车司机顺路捎话，前面已解放" + cities + "，首都总攻" + capital + "。敌舰沉了" + ships
                    + "艘，敌机掉了" + planes + "架，敌军有" + armor + "辆装甲不用再发油了。敌情“" + enemy
                    + "”，战争心跳" + heartbeat + "。每日任务办成" + special + "次。车单背面还抄着研发消息，" + research + "。";
            case 15 -> "敌军监测台送来最新曲线。状态栏显示“" + enemy + "”，战争心跳" + heartbeat + "。旁边钉着成绩单，"
                    + tally + "，每日任务完成" + special + "次。全区" + total + "座城已拿下" + held + "座，首都总攻"
                    + capital + "。科研组也交了卷，" + research + "。";
            case 16 -> "如果传真墨盒没骗人的话，全区" + total + "座城已有" + held + "座入手。研发处"
                    + (active ? "的「" + project + "」已完成" + pct + "%，离完工还差" + (100 - pct) + "%" : research)
                    + "。每日任务完成" + special + "次，首都总攻" + capital + "。敌情“" + enemy
                    + "”，战争心跳" + heartbeat + "。战果合计" + tally + "。";
            case 17 -> "战区公告栏撕下来的纸条。每日任务记录" + special + "次，击沉敌舰" + ships + "艘，击落敌机" + planes
                    + "架，反装甲战果" + armor + "辆。城市已解放" + cities + "，首都总攻" + capital + "。敌情“"
                    + enemy + "”，战争心跳" + heartbeat + "。纸条背面是研发简讯，" + research + "。";
            case 18 -> "夜间值班日志补录。直到熄灯前，全区" + total + "座城已解放" + held + "座，首都总攻" + capital
                    + "。战争心跳" + heartbeat + "，敌情记为“" + enemy + "”。本子上累计划掉" + tally
                    + "。每日任务完成" + special + "次。科研组反馈，" + research + "。";
            case 19 -> "本期战果速览。我方协助敌军报废的装备计有" + tally + "。全区" + total + "座城，目前我方控制" + held
                    + "座，首都总攻" + capital + "。敌军状态为“" + enemy + "”，战争心跳" + heartbeat + "。每日任务办成"
                    + special + "次。研发科托我们带句话，" + research + "。";
            case 20 -> "钢笔字迹潦草的汇总。特动办成" + special + "次，实控" + cities + "，敌方态势“" + enemy
                    + "”。战争心跳" + heartbeat + "，首都总攻" + capital + "。累计战果" + tally
                    + "。若再有人问研发好了没，就照最后一行念，" + research + "。";
            case 21 -> "雷达站交接班口信。屏幕上少了几颗光点？账上记的是敌舰" + ships + "艘、敌机" + planes
                    + "架。地面报来装甲战果" + armor + "辆。战争心跳" + heartbeat + "，敌情“" + enemy + "”。已解放"
                    + cities + "，首都总攻" + capital + "。每日任务完成" + special + "次。研发回报，" + research + "。";
            case 22 -> "机密统计（阅后请勿叠纸飞机）。首都总攻" + capital + "。全区" + total + "座城，现有" + held
                    + "座在手。敌情为“" + enemy + "”，战争心跳" + heartbeat + "。特动柜台已登记" + special
                    + "次结案，战果簿收录" + tally + "。研发档案显示" + research + "。";
            case 23 -> "战地记者随手记。数了数战损簿，敌舰" + ships + "艘没浮上来，敌机" + planes + "架没飞回去，铁疙瘩"
                    + armor + "辆趴了窝。已解放" + cities + "，首都总攻" + capital + "。敌情“" + enemy
                    + "”，战争心跳" + heartbeat + "。每日任务完成" + special + "次。研发科说，" + research + "。";
            case 24 -> "指挥部日历背面的草稿。全区" + total + "座城拿下" + held + "座，战争心跳" + heartbeat
                    + "，首都总攻" + capital + "。敌情栏填了“" + enemy + "”。战果合计" + tally
                    + "，每日任务完成" + special + "次。科研进度写在折角上，" + research + "。";
            case 25 -> "内部通气会纪要。每日任务完成" + special + "次，城区已解放" + cities + "。敌方目前的状态是“"
                    + enemy + "”，战争心跳" + heartbeat + "。首都总攻" + capital + "。会上核过战果，" + tally
                    + "。研发科通报" + research + "。散会，继续推进。";
            case 26 -> "通讯班用莫尔斯电码敲回梗概。舰" + ships + "艘－机" + planes + "架－甲" + armor + "辆，解放"
                    + cities + "。首都总攻＝" + capital + "。敌情＝" + enemy + "。战争心跳＝" + heartbeat
                    + "。特动结案" + special + "次。研发＝" + research + "。完毕。";
            case 27 -> "无名参谋匿名投稿。科研栏里写着" + research + "。前线凭感觉打仗，拿下" + cities + "，顺带送走"
                    + tally + "。每日任务办成" + special + "次，首都总攻" + capital + "。敌情抄的是“" + enemy
                    + "”，战争心跳" + heartbeat + "。";
            case 28 -> "气象台附赠的一角战况。纸上这行字能见度一般，战争心跳" + heartbeat + "，敌军状态“" + enemy
                    + "”。已核实战果" + tally + "。全区" + total + "座城已控制" + held + "座，首都总攻" + capital
                    + "。每日任务完成" + special + "次。研发消息倒很清楚，" + research + "。";
            case 29 -> "油墨快干的加急栏。首都总攻" + capital + "，城池控制进度" + cities + "。累计战果，海上击沉" + ships
                    + "艘，空中击落" + planes + "架，陆上摧毁装甲" + armor + "辆。敌情“" + enemy + "”，战争心跳"
                    + heartbeat + "。每日任务完成" + special + "次。赶在截稿前补上研发进度，" + research + "。";
            case 30 -> "第七频道免责声明。已解放" + cities + "，累计战果" + tally + "，每日任务完成" + special
                    + "次。敌情“" + enemy + "”，战争心跳" + heartbeat + "。研发方面，" + research
                    + "。以上数据均以指挥室最新传真为准。至于首都总攻，传真上写着“" + capital + "”。";
            default -> throw new AssertionError(number);
        };
        return limbs > 0 ? column + "S50 断肢累计" + limbs + "次。" : column;
    }
}
