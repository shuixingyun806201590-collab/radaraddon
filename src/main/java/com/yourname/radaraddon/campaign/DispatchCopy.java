package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;

/** Only the clearly marked digest contains fictional news. */
record DispatchCopy(String headline,String body,String category) {
    static final String[] DIGEST={
        "近海警戒通报，我方巡逻艇昨夜将 3 艘渔船误判为敌鱼雷艇，齐射 200 发炮弹无一命中，仅击沉自家拖靶船一艘，艇长已调任陆军。",
        "某驱逐舰主炮齐射测试圆满成功，唯一副作用是震碎了舰长室全部 14 只陶瓷茶杯。",
        "敌海军发言人严正否认主力舰沉没，坚称该舰只是“按计划永久转入海底潜伏模式”。",
        "航母甲板安全通告，起飞区尾流极强，本月已有 7 顶军帽与 1 份午餐盒成功实现亚轨道飞行。",
        "潜艇部队抱怨声纳屏幕昨夜出现巨大不明回波，紧急下潜规避半小时后确认是一条路过的鲸鱼。",
        "测绘室检讨书，上月炮击了三天三夜的“敌方海上堡垒”，经核实是参谋长滴在海图上的一块咖啡渍。",
        "空军挂架管理令，严禁飞行员在翼下挂架私自加挂陶瓷马桶或咖啡机进行空投心理战，此类非制式挂载概不报销。",
        "截击机大队通告，某型高速战机因机翼过短，地勤已为跑道尽头的草坪提前采购了加厚缓冲垫。",
        "地勤晨会强调，起飞前请务必拔掉起落架红色安全销，否则降落时只能靠机腹火花给跑道抛光。",
        "某批次空空导弹出厂质检报告，导引头极其忠诚，偶尔会因为太阳太亮而试图击落太阳。",
        "轰炸机中队澄清，昨晚偏离靶心 2 公里的航弹并非失误，而是对敌方野外农田实施的“预防性翻土”。",
        "敌军飞行员在公共频道抱怨，每次刚爬升到巡航高度，座舱告警器就响得像过年放鞭炮。",
        "试飞院快讯，新型弹射座椅测试非常成功，飞行员表示就是降落伞落地位置离食堂有点远。",
        "2 号防空雷达站昨夜拉响最高级核警报，全基地进入一级战备 15 分钟，后核实系迁徙大雁与满月回波叠加所致。",
        "雷达兵纪律通告，禁止利用大功率相控阵天线波束加热午饭罐头或烤热狗，违者扣发本周罐头。",
        "电子战分队战报，成功向敌防空频道持续循环广播了三小时洗脑电音，敌雷达操作员已主动关机。",
        "敌方防空营宣布击落我方无人机 12 架，我军后勤核对库存后发现全营总共只派出过 3 架。",
        "雷达站值班室备忘，如果屏幕突然变成一片雪花，先检查是不是有松鼠咬断了馈源线，再考虑外星入侵。",
        "红外诱饵弹使用说明，请在被锁定后释放，不要为了在夜空摆爱心形状浪费军费。",
        "敌军工兵部骄傲宣布正面防线混凝土加厚两倍。同日我军先头部队从隔壁没修墙的林间小道顺利绕后。",
        "前线炮兵战果复核，昨夜对敌第 4 装甲集群猛轰三小时，战后侦察确认摧毁橡胶充气坦克 18 辆，敌方损失电动打气筒 2 台。",
        "前线交通简报，虽然今日战线只向前推进了 800 米，但泥地里已经成功种出了 4 辆满载弹药的补给卡车。",
        "军需采购审计，解释一下为什么一把普通扳手报价 600 券？采购部回复，因为它是“军规战术哑光防反光级扳手”。",
        "截获敌军明码求援电文，前线燃油库已被夷平，装甲团现已全员改行推车健身。",
        "战地厨房通告，今日配发的高热量压缩干粮硬度略超标，必要时可临时充当轻型装甲反应块。",
        "第七频道发言人严正声明，昨晚坠落于敌北部机场并引发蘑菇云的物体纯属“偏航气象探空气球”，请勿过度解读。",
        "OKB-07 设计局辟谣，网传我局核航弹引信过于灵敏纯属谣言，只要搬运时不掉地上就绝对安全。",
        "敌军总参谋部宣布“昨日并未丢失任何城池，只是将三座沿海城市的防务友善移交给了第七频道”。",
        "科研部备忘，工程师在零重力环境下花大价钱研发不出太空笔，最后领队默默递过去一根铅笔。",
        "七号电台内部规定，战况再紧急，指挥官也不得在演习频段里和接线员讨论晚饭吃什么。"
    };

    static DispatchCopy flash(String event,String detail,CompoundTag d,CompoundTag total) {
        return switch(event) {
            case "nuclear" -> {
                int n=total.getInt("nuclear");
                String title=n==1?"战略威慑时代到来，首次核爆已确认":n>=3?"第 "+n+" 次核爆，气象台又要改预报了":"战区再次监测到核爆";
                String body="【战略值班室】本日已确认 "+d.getInt("nuclear")+" 次核爆。"
                        +(detail.contains("empty")?"爆区未发现敌方主要设施。环保署发来一封抗议信。":"")
                        +(detail.contains("close")?"医疗队提醒投放人员先撤出冲击区。":"请各部核对污染区，调整行进路线。");
                yield new DispatchCopy(title,body,"nuclear");
            }
            case "city" -> new DispatchCopy(d.getInt("city")>=2?"连下 "+d.getInt("city")+" 城，敌参谋部连夜改图":"前线传来捷报，城防易手",
                    "【前线急电】"+detail+"。请各部关注反击方向，及时补上防线缺口。","land");
            case "special" -> new DispatchCopy("特殊行动告捷，目标已确认",
                    "【行动处】"+detail+"。本次成果已列入战史。请在指挥室档案夹核对行动详情。","industry");
            case "lost" -> new DispatchCopy("防线告急，前沿阵地失守",
                    "【守备电报】"+detail+"。请核对附近据点及补给线路。","land");
            default -> throw new IllegalArgumentException(event);
        };
    }

    static DispatchCopy daily(CompoundTag d,CompoundTag total,int record,CompoundTag b) {
        int fired=d.getInt("guided"),hit=Math.min(fired,d.getInt("hits")),bombs=d.getInt("bombs");
        int jets=d.getInt("planes"),wreck=d.getInt("crashes"),sunk=d.getInt("ships");
        if (d.getInt("city")>=2) return new DispatchCopy("闪击战报，一日连下 "+d.getInt("city")+" 城",
                "敌参谋部连夜修改地图，将“固若金汤防线”改称“弹性防御纵深”。请各部优先巩固新占区。","land");
        if (d.getInt("closeNuke")>0) return new DispatchCopy("医疗队请求指挥官飞得再远一点","本期有 "+d.getInt("closeNuke")+" 次核爆波及投放人员所在区域。请在引爆前确认自己的位置。","nuclear");
        if (d.getInt("emptyNuke")>0) return new DispatchCopy("荒野核爆，环保署提出抗议","爆区内未发现敌方城市或主要设施。环保署来电询问，夜间发光的绵羊算不算战果？","nuclear");
        if (d.getInt("nuclear")>0 && total.getInt("nuclear")>=3) return new DispatchCopy("气象预报，局部晴转蘑菇云","战区累计记录核爆 "+total.getInt("nuclear")+" 次。敌方气象局建议市民携带防辐射墨镜。","nuclear");
        if (d.getInt("mine")>0) return new DispatchCopy("盲盒雷区，敌舰触雷","水雷战果已确认。敌方扫雷艇在港口开会，议题是由谁先出港。","sea");
        if (jets>=5 && wreck==0) return new DispatchCopy("零坠机，击落敌机 "+jets+" 架","第七频道空域成了敌机禁飞区。地勤难得能把一整天用来保养飞机。","air");
        if (sunk>=3) return new DispatchCopy("近海破交，敌舰折损 "+sunk+" 艘","舰队确认击沉 "+sunk+" 艘敌舰。港务局开始讨论停航，保险公司先关了门。","sea");
        if (wreck>=3) return new DispatchCopy("地勤联名抗议，本日坠毁 "+wreck+" 次","机库墙上贴出一张新告示，再摔一架，明天只给指挥官配发降落伞和弹弓。","air");
        if (fired>=10 && hit*10L<fired*3L) return new DispatchCopy("弹药审计，这真是一次烟花表演？",
                "本期发射制导武器 "+fired+" 枚，记录命中 "+hit+" 枚，另有 "+(fired-hit)+" 枚尚无命中回执。审计员正在查找庆典预算。","air");
        if (d.getInt("low")>0) return new DispatchCopy("掠地突防，雷达班要求复盘","超低空出击取得战果。值班员坚持说自己从头到尾都在盯着屏幕，只是没想到还得盯地平线。","air");
        if (d.getInt("aground")>0) return new DispatchCopy("海事通报，战舰完成陆地登陆","我方船舶长时间搁浅。拖船队正在研究怎么把它从草坪上抠下来。","sea");
        if (d.getInt("friendly")>0) return new DispatchCopy("安全委员会重申友军火力守则","本日记录到己方误伤。安全委员会在通告末尾写道，友军火力一点也不友好。","land");
        if (d.getInt("miss")>0) return new DispatchCopy("后勤请航空兵放过草坪","有 "+d.getInt("miss")+" 处落点周边 64 格未发现敌方目标。下次投放前，请先核对地标。","air");
        if (bombs>record) return new DispatchCopy("火力纪录刷新，工兵急购混凝土","本期投放航弹和火箭共 "+bombs+" 发，超过此前单日纪录 "+record+" 发。敌军工兵询问防空洞能否再往下挖两米。","air");
        if (d.getInt("missed")>0) return new DispatchCopy("行动窗口关闭，敌后勤处致谢","有 "+d.getInt("missed")+" 项任务未能按时完成。下次请在档案夹里核对最后时限。","industry");
        if (d.getInt("starved")>0) return new DispatchCopy("前沿空运中断，补给未能送达","我方运输机在空投完成前被击落。飞行队申请加强航线掩护，别让炊事班开始数面包屑。","land");
        if (d.getInt("hoard")>0) return new DispatchCopy("经费充足，设计局仍在等签字","账上超过两千券，已连续两日未见研究项目。设计师问能否先领一桶航空煤油充饥。","industry");
        if (d.getInt("skew")>0) return new DispatchCopy("科研偏科，参谋部盯上了避雷针","已有分支跨入三阶，防空或海军仍在起步。参谋部提醒，基地的避雷针没有拦截功能。","industry");
        if (d.getInt("milu")>0) return new DispatchCopy("七号接线员申请更换麦克风","值班记录显示，有人连续五次敲响七号电台。米露确认设备完好，并请求指挥官让她把话说完。","front");
        if (d.getInt("leave")>0) return new DispatchCopy("频道恢复，指挥部休年假归来","七号频道已静默至少一个完整的四十分钟值班周期。敌前线观察员怀疑我们集体去了海滨。","front");
        if (d.getInt("nights")>0) return new DispatchCopy("连续三夜交战，后勤加送咖啡","夜间行动记录已连续三晚不空白。随咖啡一同送达的还有一张医嘱，人类需要睡眠。","air");
        if (d.getInt("backlog")>0) return new DispatchCopy("传真机抗议，纸堆即将淹没地板","已有五期以上简报尚未签收。请翻看往期简报，别让纸张堵住进纸轮。","front");
        return new DispatchCopy("第七频道战区综述",
                "本期确认击落敌机 "+jets+" 架，击沉敌舰 "+sunk+" 艘，摧毁装甲 "+d.getInt("armor")+" 辆。"
                +(b.getInt("total")>0?"已解放 "+b.getInt("cities")+" 座城市。":"正在等待战区通报。")+"请查阅前线电讯。","front");
    }
}
