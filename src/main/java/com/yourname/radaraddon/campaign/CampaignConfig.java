package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import java.util.LinkedHashMap;
import java.util.Map;

/** Saved per-world tuning. Distances in blocks, intervals in seconds. */
public final class CampaignConfig {
    public static final String ENABLE_LEGACY_ROAMING_NODES = "legacy_roaming_nodes";
    public static final Map<String, Double> DEFAULTS = Map.ofEntries(
        Map.entry(ENABLE_LEGACY_ROAMING_NODES, 1d),
        Map.entry("materialize",1800d), Map.entry("virtualize",2400d),
        Map.entry("base_distance",400d), Map.entry("live_limit",8d),
        Map.entry("patrol_min",480d), Map.entry("patrol_max",900d),
        Map.entry("reinforcement_delay",30d), Map.entry("reinforcement_gap",120d),
        Map.entry("reinforcement_cooldown",240d), Map.entry("recovery",1800d),
        // 单个部件（发射架/岸舰车/指挥所/补给站）被毁后多久补一个新的；只在节点未开战、玩家都在布置距离外时补（用户 10-20）。
        Map.entry("component_recovery",900d),
        // 节点地面载具（用户 10-21）：道尔 / 猎豹 / T-72 的射程（格）与被毁后多久复活（秒，同样要玩家都远离）。
        // 猎豹射速（发/分，两管交替，CBC 机炮弹；用户 10-21）。
        Map.entry("gepard_rpm",600d),
        Map.entry("tor_range",2500d),Map.entry("gepard_range",500d),Map.entry("t72_range",400d),Map.entry("vehicle_recovery",180d),
        // 挖残骸得到的绿宝石券（T-72 ×1、猎豹 ×1.5、道尔 ×2），不掉车本身。
        Map.entry("wreck_cheques",40d),
        // 据点（用户 10-20）：坚守多久占领、轰炸机波次间隔、无人坚守多久放弃、坚守半径、每颗命中炸弹扣的进度比例、每波轰炸机数；
        // 占领后敌方建工兵补给点的延迟、出动工兵夺回的间隔。
        Map.entry("capture_hold",750d),Map.entry("capture_wave",900d),Map.entry("capture_abandon",900d),Map.entry("capture_radius",300d),
        // 闯入者（用户 10-20）：不在 VS 载具里的玩家进入节点该水平距离内，节点起飞一架直升机猎杀；同一节点的冷却秒数。
        Map.entry("intruder_range",600d),Map.entry("intruder_cooldown",180d),
        Map.entry("capture_penalty",.03d),Map.entry("capture_bombers",2d),Map.entry("depot_delay",600d),Map.entry("retake_gap",1800d),
        Map.entry("lost_contact",300d), Map.entry("reserve",4d),
        Map.entry("fighter_cheques",180d),Map.entry("fighter_rp",10d),
        Map.entry("bomber_cheques",250d),Map.entry("bomber_rp",15d),
        Map.entry("ship_cheques",600d),Map.entry("ship_rp",30d),
        Map.entry("component_cheques",80d),Map.entry("component_rp",5d),
        Map.entry("patrol_one",50d),Map.entry("patrol_two",35d),Map.entry("patrol_three",15d),
        Map.entry("reinforcement_zero",25d),Map.entry("reinforcement_one",45d),Map.entry("reinforcement_two",30d),
        Map.entry("patrol_groups",2d),Map.entry("virtualize_delay",30d),Map.entry("spawn_gap",1d),
        Map.entry("prune_delay",300d),
        // PA-4: enemy paratroop drop during a contested wave (1 = on), and how many jump.
        Map.entry("airdrop_enabled",1d), Map.entry("airdrop_size",6d),
        // HUD warning zones (blocks): node search radar query range (FleetRound.PAC2) and PAC-3 MSE envelope.
        Map.entry("threat_radar",7200d),Map.entry("threat_pac",3000d),
        // Campaign SAM only. Burn-through as a fraction of threat_pac / tor_range.
        Map.entry("pac_burn_ratio",.36d),Map.entry("tor_burn_ratio",.18d),
        Map.entry("sam_chaff_base",.012d),Map.entry("sam_combo_mult",32d),Map.entry("sam_coast_seconds",3d),
        // 节点类型权重（建点与重建时随机）；每个存活打击节点让同控制区补员周期按 1/(1+strike_restock*n) 缩短。
        Map.entry("node_pac",40d),Map.entry("node_radar",30d),Map.entry("node_strike",30d),Map.entry("strike_restock",.5d),
        // 岸舰导弹阵地（COASTAL）：只建在海岸（2500 格内有海）；仅对确认在水面的玩家舰船开火。
        Map.entry("node_coastal",25d),Map.entry("asm_range",7000d),
        // 1 = 创造模式玩家也会被探测/攻击（测试用）；默认 0。
        Map.entry("engage_creative",0d),
        // 战斗中补给车缓慢补弹：每隔该秒数 PAC-3 +1，隔一次 PAC-2 +1。
        Map.entry("battle_reload",45d),
        // 全局存活战斗机共用名额，含排队、巡逻、返航和脱离。
        Map.entry("fighter_cap",5d),
        // 同场轰炸机上限（用户 10-19）：同上，单独计数；空袭轰炸机数也按空位。
        Map.entry("bomber_cap",2d),Map.entry("heli_cap",2d),Map.entry("ground_armor_cap",3d),
        Map.entry("air_active_minutes",30d),Map.entry("air_rest_minutes",30d),Map.entry("air_respawn_grace",360d),
        Map.entry("cas_max_agl",650d),Map.entry("cas_popup_memory",20d),Map.entry("reinforcement_budget",0d),
        // 静态壳（用户 10-22，原型，默认关）：shell=1 时战役飞机在 shell_near..shell_far 格内以静态 VS 船按计算航线逐 tick 传送
        // （不算物理、不挂跟飞区块票），进入 shell_near 交还物理/TAOV；shell_limit 同时存在的壳数，shell_period 几 tick 传送一次。
        Map.entry("shell",0d),Map.entry("shell_far",3500d),Map.entry("shell_near",1500d),Map.entry("shell_limit",8d),Map.entry("shell_period",1d),
        // BAL1（玩家 10-29：自己的导弹打战役 AI 飞机命中率偏低）：只影响"玩家发射的弹 → 战役 AI 飞机"（PlayerAirFeel）。
        // pm_feel=0 全部回到旧行为；pm_fuze 近炸半径（格，量到机体/真实船体，旧=机体中心 3 格）；pm_decoy 虚拟飞机诱饵骗走玩家弹的概率（默认=旧 1）；
        // pm_flare 实体战役飞机热焰弹在玩家红外导引头里的视在热倍率（旧 1）；pm_evade 虚拟飞机躲玩家导弹的机动加速度倍率（默认=旧 1）。
        Map.entry("pm_feel",1d),Map.entry("pm_fuze",PlayerAirFeel.FUZE),Map.entry("pm_decoy",PlayerAirFeel.DECOY),Map.entry("pm_flare",PlayerAirFeel.FLARE),Map.entry("pm_evade",PlayerAirFeel.EVADE),
        // pm_chaff 实体战役飞机的箔条骗走玩家雷达空空弹的概率倍率，且每枚诱饵只掷一次（旧：每 tick 重掷，4 枚约 38%/tick，几乎必被骗）。
        Map.entry("pm_chaff",PlayerAirFeel.CHAFF),
        // 控制区路网（RD-1，用户 10-29）：roads=1 规划并施工节点间道路/桥；road_blocks_tick = 施工每 tick 最多放置/清除的方块数（只在已加载区块）。
        // 10-31 用户（spark 0.1.5.3 卡服）：默认关；11-06 用户改"默认开启"（老档迁一次），/campaign config roads 0 关。
        Map.entry("roads",1d),Map.entry("road_blocks_tick",160d),
        // PL-016 S3（用户 11-06 攻城战）：city_siege=1 每区主城可按区块占点攻占（CampaignCitySiege）；默认关，验证后再开。只许 0/1。
        Map.entry("city_siege",0d),
        Map.entry("siege_infantry_cap",40d),
        // Atmosphere only. Zero rounds disables volleys; zero power keeps impact FX only.
        Map.entry("siege_mortar_rounds",1d), Map.entry("siege_mortar_power",0d),
        Map.entry("siege_mortar_cooldown",6d), // seconds at peak; twice as long during build-up
        // 地面 AI 坦克（GV-5，PL-007）：1 = 节点 T-72 换成真会开的 VS 坦克（CampaignGroundTanks），0 = 回退旧的静态方块 T-72（同一批战役单位，平滑切换）。
        // 10-31 用户：默认关（避免卡服），/campaign config ground_ai 1 打开。
        Map.entry("ground_ai",0d),
        // CITY-2/3（PL-009）：cities=1 控制区里自然刷出城镇（CITY-31：玩家走进控制区，附近自动选址建城）。
        // 用户 11-02 定默认关；11-06 改"加入到控制区里面自然刷新 默认开启"：默认开，/campaign config cities 0 关。
        Map.entry("cities",1d),Map.entry("city_blocks_tick",128d),
        // CITY-31（用户 11-05"开始做自动刷出了"）：单大陆自动补齐 1–16 城，四区旧档每区至多 6 城。
        Map.entry("towns_per_zone",16d),
        // RAIL-2（用户 11-05"还要包括对路和铁路的升级"）：rails=1 建成的城之间自动修铁路（城镇也要开）；rail_blocks_tick = 每 tick 最多放的方块数。
        // 用户 11-06 默认开（同 cities），/campaign config rails 0 关。
        Map.entry("rails",1d),Map.entry("rail_blocks_tick",96d));
    public final Map<String,Double> values = new LinkedHashMap<>(DEFAULTS);
    public double get(String key) { return values.getOrDefault(key,0d); }
    public long ticks(String key) { return Math.round(get(key)*20); }
    /** BAL1 玩家弹打战役 AI 飞机的手感参数（pm_*）。 */
    public PlayerAirFeel playerAirFeel() { return PlayerAirFeel.of(get("pm_feel"),get("pm_fuze"),get("pm_decoy"),get("pm_flare"),get("pm_evade"),get("pm_chaff")); }
    public boolean set(String key,double value) {
        if(!validValue(key,value))return false;
        if(key.equals("live_limit")&&(value>24||value!=Math.floor(value)))return false;
        if(key.equals("reserve")&&(value>128||value!=Math.floor(value)))return false;
        if(key.equals("materialize")&&value>=get("virtualize"))return false;
        if(key.equals("virtualize")&&value<=get("materialize"))return false;
        if(key.equals("shell_near")&&value>=get("shell_far"))return false;
        if(key.equals("shell_far")&&value<=get("shell_near"))return false;
        if(key.equals("patrol_min")&&value>get("patrol_max"))return false;
        if(key.equals("patrol_max")&&value<get("patrol_min"))return false;
        values.put(key,value); return true;
    }
    public CompoundTag save(){CompoundTag t=new CompoundTag();values.forEach(t::putDouble);t.putInt("cfg_ver",CFG_VER);return t;}
    /** 1 = 10-19 迁移（1800/2400）已做过；之后管理员显式设的 3000/3600 不再被改回。2 = 10-31 坦克 AI/路网关一次。3 = 11-06 城镇/城际铁路开一次。4 = 11-06 路网开一次。 */
    static final int CFG_VER=10;
    /** 以秒计的间隔：0 或小于 1 秒会让 ticks() 变 0（每 tick 丢目标/立刻清理）。 */
    static final java.util.Set<String> SECONDS=java.util.Set.of("air_respawn_grace","cas_popup_memory","patrol_min","patrol_max","reinforcement_delay","reinforcement_gap","reinforcement_cooldown","recovery","component_recovery","vehicle_recovery","capture_hold","capture_wave","intruder_cooldown","capture_abandon","depot_delay","retake_gap","lost_contact","virtualize_delay","spawn_gap","prune_delay","battle_reload");
    /** 开关（0 关 1 开）：0 是合法值（RAIL-2 发现 cities / ground_ai 设不回 0）。 */
    static final java.util.Set<String> SWITCHES=java.util.Set.of("cities","rails","ground_ai",ENABLE_LEGACY_ROAMING_NODES);
    private static boolean validValue(String key,double value){
        if(!DEFAULTS.containsKey(key)||!Double.isFinite(value)||value<0||value>72000)return false;
        if(key.equals("pac_burn_ratio")||key.equals("tor_burn_ratio"))return value>0&&value<=1;
        if(key.equals("air_active_minutes")||key.equals("air_rest_minutes"))return value>=25&&value<=35;
        if(key.equals("air_respawn_grace"))return value>=300&&value<=480;
        if(key.equals("cas_max_agl"))return value>=120&&value<=4096;
        if(key.equals("reinforcement_budget"))return value==Math.rint(value)&&value<=MAX_REINFORCEMENTS;
        if(key.equals("sam_chaff_base"))return value<=1;
        if(key.equals("sam_combo_mult"))return value>=1&&value<=100;
        if(key.equals("sam_coast_seconds"))return value>=2&&value<=4;
        if(SECONDS.contains(key)&&value<(key.equals("lost_contact")?5:1))return false;
        if(key.equals("siege_mortar_rounds"))return value<=4 && value==Math.rint(value);
        if(key.equals("siege_mortar_power"))return value<=1;
        if(key.equals("siege_mortar_cooldown"))return value>=2 && value<=600 && value==Math.rint(value);
        if(key.equals("siege_infantry_cap"))return value>=24 && value<=64 && value==Math.rint(value);
        if(key.equals("city_siege"))return value==0||value==1; // PL-016 S3: a 0/1 switch (0 must be settable)
        if(key.equals("pm_decoy")||key.equals("pm_flare")||key.equals("pm_chaff"))return value<=1;
        if(key.equals("pm_fuze"))return value>=1&&value<=16;
        if(key.equals("pm_evade"))return value>=.1&&value<=2;
        boolean weight=key.matches("(patrol|reinforcement)_(zero|one|two|three)|node_(pac|radar|strike|coastal)|engage_creative|shell|roads")||key.equals("pm_feel");
        if(value==0&&!weight&&!SWITCHES.contains(key)&&!key.equals("reserve")&&!key.equals("strike_restock")&&!key.endsWith("_rp")&&!key.endsWith("_cheques"))return false;
        if((weight||key.equals("live_limit")||key.equals("reserve")||key.equals("patrol_groups")||key.endsWith("_cap")||key.equals("capture_bombers")||key.equals("shell_limit")||key.equals("shell_period"))&&value!=Math.floor(value))return false;
        if(key.equals("pm_feel")&&value>1)return false;
        if(key.equals("shell")&&value>1||key.equals("shell_limit")&&value>24||key.equals("shell_period")&&value>20)return false;
        if(key.equals("towns_per_zone")&&(value<1||value>16||value!=Math.floor(value)))return false;
        if((key.equals("roads")||SWITCHES.contains(key))&&(value>1||value!=Math.floor(value))||key.equals("rail_blocks_tick")&&(value>4000||value!=Math.floor(value))||key.equals("city_blocks_tick")&&(value>4000||value!=Math.floor(value))||key.equals("road_blocks_tick")&&(value>4000||value!=Math.floor(value)))return false;
        if(key.equals("capture_penalty")&&value>1||key.equals("capture_bombers")&&value>8)return false;
        return !(key.equals("live_limit")&&value>24||key.equals("reserve")&&value>128||key.equals("patrol_groups")&&value>8||key.endsWith("_cap")&&value>8);
    }
    public int patrolSize(java.util.Random random){return weighted(random,"patrol_one","patrol_two","patrol_three")+1;}
    // Zero preserves the existing weighted draw. A positive value fixes the allowance for the next battle.
    static final int MAX_REINFORCEMENTS = 64;
    public int reinforcementBudget(java.util.Random random){
        int fixed=(int)get("reinforcement_budget");
        return fixed>0?fixed:weighted(random,"reinforcement_zero","reinforcement_one","reinforcement_two");
    }
    /** 加权抽节点类型；权重全为 0 时回退 PAC。 */
    public String nodeType(java.util.Random random){double a=get("node_pac"),b=get("node_radar"),c=get("node_strike"),e=get("node_coastal"),total=a+b+c+e;if(total<=0)return "PAC";double pick=random.nextDouble()*total;return pick<a?"PAC":pick<a+b?"RADAR":pick<a+b+c?"STRIKE":"COASTAL";}
    private int weighted(java.util.Random random,String a,String b,String c){double total=get(a)+get(b)+get(c);if(total<=0)return 0;double pick=random.nextDouble()*total;return pick<get(a)?0:pick<get(a)+get(b)?1:2;}
    // A legacy single continent saved the old six-town ceiling even at defaults.
    void mainlandDefaults(CompoundTag t){
        if(t.getInt("cfg_ver")<5 && get("towns_per_zone")==6d) values.put("towns_per_zone",16d);
    }
    public void load(CompoundTag t){
        for(String k:DEFAULTS.keySet())if(t.contains(k)&&validValue(k,t.getDouble(k)))values.put(k,t.getDouble(k));
        if(t.getInt("cfg_ver")<10)values.put(ENABLE_LEGACY_ROAMING_NODES,1d);
        if(t.getInt("cfg_ver")<9)values.replace("fighter_cap",2d,DEFAULTS.get("fighter_cap"));
        if(t.getInt("cfg_ver")<8){
            for(var e:Map.of("live_limit",6d,"recovery",3600d,"reinforcement_cooldown",1800d,"capture_hold",7200d,"bomber_cap",1d).entrySet())
                values.replace(e.getKey(),e.getValue(),DEFAULTS.get(e.getKey()));
        }
        // 10-19: real TAOV aircraft appear within 1800 blocks (user); saves still on the old 3000/3600 defaults move over.
        if(t.getInt("cfg_ver")<7 && get("threat_pac")==6500d)values.put("threat_pac",3000d);
        if(t.getInt("cfg_ver")<6 && get("vehicle_recovery")==600d)values.put("vehicle_recovery",180d);
        if(t.getInt("cfg_ver")<1&&get("materialize")==3000d&&get("virtualize")==3600d){values.put("materialize",1800d);values.put("virtualize",2400d);}
        // cfg 2 (user 10-31, spark 0.1.5.3): control-zone ground AI tanks and road generation off once for existing saves; the
        // config command turns them back on and the choice is then kept (saved with cfg_ver 2).
        if(t.getInt("cfg_ver")<2){values.put("ground_ai",0d);values.put("roads",0d);}
        // cfg 3 (user 11-06 "加入到控制区里面自然刷新 默认开启"): towns and the lines between them on once for existing saves. Before cfg 3
        // `cities 0` could not be set (0 failed the check), so a saved 0 is the old default, never an admin's choice; the config command
        // turns them off again and the choice is then kept (saved with cfg_ver 3).
        if(t.getInt("cfg_ver")<3){values.put("cities",1d);values.put("rails",1d);}
        // cfg 4 (user 11-06 "/campaign roads 的这个路是默认关闭吗 如果是的话默认开启"): the roads between the zones' nodes and towns on
        // once for existing saves (cfg 2 had turned them off for every save); `/campaign config roads 0` turns them off again and that
        // choice is then kept (saved with cfg_ver 4).
        if(t.getInt("cfg_ver")<4)values.put("roads",1d);
        if(get("virtualize")<=get("materialize")){values.put("materialize",1800d);values.put("virtualize",2400d);}
        if(get("patrol_min")>get("patrol_max")){values.put("patrol_min",480d);values.put("patrol_max",900d);}
        if(get("shell_near")>=get("shell_far")){values.put("shell_near",1500d);values.put("shell_far",3500d);}
    }
}
