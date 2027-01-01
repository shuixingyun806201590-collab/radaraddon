package com.yourname.radaraddon.init;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.testflight.craft.FlightEffect;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS = 
        DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, RadarAddonMod.MOD_ID);
    
    public static final RegistryObject<SoundEvent> DUAL_GL_ACTION = registerFixed("dual_turret.gl_action", 48f);
    public static final RegistryObject<SoundEvent> DUAL_GL_FAR = registerFixed("dual_turret.gl_far", 256f);
    public static final RegistryObject<SoundEvent> DUAL_GL_HIT = registerFixed("dual_turret.gl_hit", 256f);
    public static final RegistryObject<SoundEvent> DUAL_GL_LOAD = registerFixed("dual_turret.gl_load", 48f);
    public static final RegistryObject<SoundEvent> DUAL_GL_MID = registerFixed("dual_turret.gl_mid", 256f);
    public static final RegistryObject<SoundEvent> DUAL_GL_NEAR = registerFixed("dual_turret.gl_near", 256f);
    public static final RegistryObject<SoundEvent> DUAL_MG_ACTION = registerFixed("dual_turret.mg_action", 48f);
    public static final RegistryObject<SoundEvent> DUAL_MG_FAR = registerFixed("dual_turret.mg_far", 256f);
    public static final RegistryObject<SoundEvent> DUAL_MG_HIT = registerFixed("dual_turret.mg_hit", 256f);
    public static final RegistryObject<SoundEvent> DUAL_MG_LOAD = registerFixed("dual_turret.mg_load", 48f);
    public static final RegistryObject<SoundEvent> DUAL_MG_MID = registerFixed("dual_turret.mg_mid", 256f);
    public static final RegistryObject<SoundEvent> DUAL_MG_NEAR = registerFixed("dual_turret.mg_near", 256f);
    public static final RegistryObject<SoundEvent> HITMARKER_HIT = register("ui.hitmarker_hit");
    public static final RegistryObject<SoundEvent> HITMARKER_VEHICLE = register("ui.hitmarker_vehicle");
    public static final RegistryObject<SoundEvent> HITMARKER_VEHICLE_AIR = register("ui.hitmarker_vehicle_air");
    public static final RegistryObject<SoundEvent> HITMARKER_KILL = register("ui.hitmarker_kill");
    public static final RegistryObject<SoundEvent> HITMARKER_HEADSHOT_KILL = register("ui.hitmarker_headshot_kill");
    public static final RegistryObject<SoundEvent> HITMARKER_FRIENDLY_HIT = register("ui.hitmarker_friendly_hit");
    public static final RegistryObject<SoundEvent> HITMARKER_FRIENDLY_KILL = register("ui.hitmarker_friendly_kill");
    public static final RegistryObject<SoundEvent> AIRFRAME_CRITICAL = register("ui.airframe_critical");
    public static final RegistryObject<SoundEvent> CRASH_FALL_LOOP = registerFixed("aircraft.crash_fall_loop", FlightEffect.FALL_RANGE);
    public static final RegistryObject<SoundEvent> EJECT_LAUNCH = registerFixed("aircraft.eject_launch", FlightEffect.LAUNCH_RANGE);
    public static final RegistryObject<SoundEvent> CRASH_IMPACT_NEAR = registerFixed("aircraft.crash_impact_near", 95f);
    public static final RegistryObject<SoundEvent> CRASH_IMPACT_MID = registerFixed("aircraft.crash_impact_mid", 280f);
    public static final RegistryObject<SoundEvent> CRASH_IMPACT_FAR = registerFixed("aircraft.crash_impact_far", FlightEffect.IMPACT_RANGE);
    public static final RegistryObject<SoundEvent> CRASH_DEBRIS = registerFixed("aircraft.crash_debris", 220f);
    public static final RegistryObject<SoundEvent> DIVE_SIREN_NEAR_LOOP = registerFixed("dive_whistle_near_loop", 960f);
    public static final RegistryObject<SoundEvent> DIVE_SIREN_FAR_LOOP = registerFixed("dive_whistle_far_loop", 960f);
    public static final RegistryObject<SoundEvent> DIVE_SIREN_COCKPIT_LOOP = registerFixed("dive_whistle_cockpit_loop", 960f);
    public static final RegistryObject<SoundEvent> FRONT_DISTANT = registerFixed("front.distant", 1400f);
    public static final RegistryObject<SoundEvent> FRONT_INCOMING = registerFixed("front.incoming", 320f);
    public static final RegistryObject<SoundEvent> FRONT_FLYBY = registerFixed("front.flyby", 800f);
    public static final RegistryObject<SoundEvent> FRONT_DEBRIS = registerFixed("front.debris", 110f);
    public static final RegistryObject<SoundEvent> FRONT_FLAK = registerFixed("front.flak", 520f);
    public static final RegistryObject<SoundEvent> FRONT_IMPACT = registerFixed("front.impact", 800f);
    public static final RegistryObject<SoundEvent> ASSAULT_WHISTLE = registerFixed("assault_whistle", 64f);
    public static final RegistryObject<SoundEvent> ASSAULT_WHISTLE_FAR = registerFixed("assault_whistle_far", 160f);
    public static final RegistryObject<SoundEvent> ASSAULT_WHISTLE_TRENCH = registerFixed("assault_whistle_trench", 112f);
    public static final RegistryObject<SoundEvent> ASSAULT_WHISTLE_TRENCH_FAR = registerFixed("assault_whistle_trench_far", 336f);
    public static final RegistryObject<SoundEvent> TRENCH_CHARGE_BELL = registerFixed("trench_charge_bell", 288f);
    public static final RegistryObject<SoundEvent> STUN_GRENADE_BANG = registerFixed("stun_grenade_bang", 96f);
    public static final RegistryObject<SoundEvent> STUN_GRENADE_RING = registerFixed("stun_grenade_ring", 16f);
    public static final RegistryObject<SoundEvent> INFANTRY_SHOT_FAR = registerFixed("infantry.shot_far", 512f);
    public static final RegistryObject<SoundEvent> INFANTRY_CHARGE_ROAR = registerFixed("infantry_charge_roar", 96f);
    public static final RegistryObject<SoundEvent> INFANTRY_IMPACT_METAL = registerFixed("infantry_impact_metal", 48f);
    public static final RegistryObject<SoundEvent> INFANTRY_RICOCHET_HARD = registerFixed("infantry_ricochet_hard", 48f);
    public static final RegistryObject<SoundEvent> INFANTRY_IMPACT_DIRT = registerFixed("infantry_impact_dirt", 48f);
    public static final RegistryObject<SoundEvent> INFANTRY_IMPACT_WOOD = registerFixed("infantry_impact_wood", 48f);
    public static final RegistryObject<SoundEvent> INFANTRY_IMPACT_FOLIAGE = registerFixed("infantry_impact_foliage", 48f);
    public static final RegistryObject<SoundEvent> INFANTRY_IMPACT_BODY = registerFixed("infantry_impact_body", 48f);
    public static final RegistryObject<SoundEvent> FALLOUT_BOOM = register("fallout.boom");
    public static final RegistryObject<SoundEvent> FALLOUT_WIND = register("fallout.wind");
    public static final RegistryObject<SoundEvent> FALLOUT_GEIGER = register("fallout.geiger");
    public static final RegistryObject<SoundEvent> FALLOUT_GEIGER_2 = register("fallout.geiger_2");
    public static final RegistryObject<SoundEvent> FALLOUT_GEIGER_3 = register("fallout.geiger_3");
    public static final RegistryObject<SoundEvent> FALLOUT_GEIGER_4 = register("fallout.geiger_4");
    public static final RegistryObject<SoundEvent> FALLOUT_GEIGER_5 = register("fallout.geiger_5");
    public static final RegistryObject<SoundEvent> FALLOUT_GEIGER_6 = register("fallout.geiger_6");
    public static final RegistryObject<SoundEvent> FALLOUT_PRESSURE = register("fallout.pressure");
    public static final RegistryObject<SoundEvent> FALLOUT_BREATH = register("fallout.breath");

    public static final RegistryObject<SoundEvent> MISSILE_LAUNCH = 
        register("missile_launch");
    public static final RegistryObject<SoundEvent> MISSILE_EXPLODE = 
        register("missile_explode");
    public static final RegistryObject<SoundEvent> SHELL_EXPLODE = 
        register("shell_explode");
    public static final RegistryObject<SoundEvent> EMP_PULSE = 
        register("emp_pulse");
    
    public static final RegistryObject<SoundEvent> CANNON_FIRE = 
        register("cannon_fire");
    public static final RegistryObject<SoundEvent> AUTO_CANNON_FIRE = 
        register("auto_cannon_fire");
    /** 巨炮开火：Squad 44 炮声制作的独立近/远层（GPT 10-29），固定听距。 */
    public static final RegistryObject<SoundEvent> NAVAL_CANNON_FIRE =
        registerFixed("naval_cannon_fire", 800f);
    public static final RegistryObject<SoundEvent> NAVAL_CANNON_FIRE_FAR =
        registerFixed("naval_cannon_fire_far", 2000f);
    /** 巨炮 HE/AP 终爆专用（Squad 44 素材，GPT 10-29），避免修改导弹和航弹的共享声音。 */
    public static final RegistryObject<SoundEvent> NAVAL_SHELL_EXPLODE_NEAR =
        registerFixed("naval_shell_explode_near", 500f);
    public static final RegistryObject<SoundEvent> NAVAL_SHELL_EXPLODE_FAR =
        registerFixed("naval_shell_explode_far", 2000f);
    public static final RegistryObject<SoundEvent> ENGINE_START =
        register("engine_start");
    public static final RegistryObject<SoundEvent> ENGINE_LOOP =
        register("engine_loop");
    /** CC0：BigSoundBank Sonar #1（Joseph Sardin） */
    public static final RegistryObject<SoundEvent> SONAR_PING =
        register("sonar_ping");
    /** 机载 RWR：搜索照射 / 火控锁定 / 来袭导弹（禁止复用声纳） */
    public static final RegistryObject<SoundEvent> RWR_WARN =
        register("rwr_warn");
    public static final RegistryObject<SoundEvent> RWR_LOCK =
        register("rwr_lock");
    public static final RegistryObject<SoundEvent> RWR_SEARCH =
        register("rwr_search");

    public static final RegistryObject<SoundEvent> PERISCOPE_ENTER = register("periscope_enter");
    public static final RegistryObject<SoundEvent> PERISCOPE_EXIT = register("periscope_exit");
    public static final RegistryObject<SoundEvent> PERISCOPE_MAST = register("periscope_mast");
    public static final RegistryObject<SoundEvent> PERISCOPE_ZOOM = register("periscope_zoom");
    public static final RegistryObject<SoundEvent> PERISCOPE_WATER = register("periscope_water");
    public static final RegistryObject<SoundEvent> PERISCOPE_MARK = register("periscope_mark");
    public static final RegistryObject<SoundEvent> PERISCOPE_LIMIT = register("periscope_limit");

    /** 电台短音（event 映射原版，禁止 stream） */
    public static final RegistryObject<SoundEvent> RADIO_KEY = register("radio_key");
    public static final RegistryObject<SoundEvent> RADIO_TX = register("radio_tx");
    public static final RegistryObject<SoundEvent> RADIO_RX = register("radio_rx");
    public static final RegistryObject<SoundEvent> RADIO_TUNE = register("radio_tune");
    public static final RegistryObject<SoundEvent> RADIO_PTT_ON = register("radio_ptt_on");
    public static final RegistryObject<SoundEvent> RADIO_PTT_OFF = register("radio_ptt_off");

    /** 据点争夺语音（用户 10-24 提供的视频音轨转 ogg，各句多条随机；客户端 ContestVoice 排队播放，走语音音量）。 */
    public static final RegistryObject<SoundEvent> CONTEST_OPEN = register("contest_open");
    public static final RegistryObject<SoundEvent> CONTEST_LEVEL_UP = register("contest_level_up");
    public static final RegistryObject<SoundEvent> CONTEST_WAVE2 = register("contest_wave2");
    public static final RegistryObject<SoundEvent> CONTEST_WAVE3 = register("contest_wave3");
    public static final RegistryObject<SoundEvent> CONTEST_WAVE4 = register("contest_wave4");
    public static final RegistryObject<SoundEvent> CONTEST_WAVE5 = register("contest_wave5");
    public static final RegistryObject<SoundEvent> CONTEST_LOST = register("contest_lost");
    public static final RegistryObject<SoundEvent> CONTEST_WON = register("contest_won");
    public static final RegistryObject<SoundEvent> CONTEST_DISPATCH_AIR = register("contest_dispatch_air");
    public static final RegistryObject<SoundEvent> CONTEST_DISPATCH_HELI = register("contest_dispatch_heli");
    public static final RegistryObject<SoundEvent> CONTEST_DISPATCH_TACTICAL = register("contest_dispatch_tactical");
    public static final RegistryObject<SoundEvent> CONTEST_DISPATCH_NAVAL = register("contest_dispatch_naval");
    public static final RegistryObject<SoundEvent> CONTEST_NODE_EMPTY = register("contest_node_empty");

    /** WariumVS heli rotor loops — fixed hear-range (blocks), independent of loudness. */
    public static final RegistryObject<SoundEvent> HELI_ROTOR = registerFixed("helirotor", 56f);
    public static final RegistryObject<SoundEvent> HELI_NEAR = registerFixed("helinear", 40f);
    public static final RegistryObject<SoundEvent> HELI_FAR = registerFixed("helifar", 96f);

    public static final RegistryObject<SoundEvent> RACK_UNLATCH_LIGHT = registerFixed("rack_unlatch_light", 40f);
    public static final RegistryObject<SoundEvent> RACK_UNLATCH_HEAVY = registerFixed("rack_unlatch_heavy", 40f);

    /** 航弹投放与下落。 */
    public static final RegistryObject<SoundEvent> JDAM_RELEASE = register("jdam_release");
    /** 下落尖啸：固定听距 ≥250 格仍清晰（衰减后仍有余量，故用 500） */
    public static final RegistryObject<SoundEvent> JDAM_FALL = registerFixed("jdam_fall", 500f);
    public static final RegistryObject<SoundEvent> ORDINANCE_LAUNCH = registerFixed("ordinance_launch", 360f);
    public static final RegistryObject<SoundEvent> ORDINANCE_LAUNCH_FAR = registerFixed("ordinance_launch_far", 2000f);
    /** 场外支援：每轮远距齐射（听距大、音量走 json / playSound，不要贴脸）。 */
    public static final RegistryObject<SoundEvent> MILU_VOLLEY_MISSILE =
        registerFixed("milu_volley_missile", 2000f);
    public static final RegistryObject<SoundEvent> MILU_VOLLEY_ROCKET =
        registerFixed("milu_volley_rocket", 2000f);
    public static final RegistryObject<SoundEvent> MILU_VOLLEY_CANNON =
        registerFixed("milu_volley_cannon", 2000f);
    public static final RegistryObject<SoundEvent> MILU_VOLLEY_MORTAR =
        registerFixed("milu_volley_mortar", 2000f);
    public static final RegistryObject<SoundEvent> MILU_VOLLEY_HEAVY =
        registerFixed("milu_volley_heavy", 2000f);
    /** VS 音爆：近/中/远三档（测试听距拉大）。 */
    public static final RegistryObject<SoundEvent> SONIC_BOOM_NEAR =
        registerFixed("sonic_boom_near", 360f);
    public static final RegistryObject<SoundEvent> SONIC_BOOM_MID =
        registerFixed("sonic_boom_mid", 900f);
    public static final RegistryObject<SoundEvent> SONIC_BOOM_FAR =
        registerFixed("sonic_boom_far", 2000f);
    public static final RegistryObject<SoundEvent> ORDINANCE_CRUISE = registerFixed("ordinance_cruise", 900f);
    public static final RegistryObject<SoundEvent> ORDINANCE_DIVE = registerFixed("ordinance_dive", 800f);
    public static final RegistryObject<SoundEvent> ORDINANCE_EXPLODE_NEAR = registerFixed("ordinance_explode_near", 500f);
    public static final RegistryObject<SoundEvent> ORDINANCE_EXPLODE_FAR = registerFixed("ordinance_explode_far", 2000f);
    public static final RegistryObject<SoundEvent> JDAM_INCOMING = registerFixed("jdam_incoming", 500f);
    /** 近/远爆：固定听距，远处也够响 */
    public static final RegistryObject<SoundEvent> JDAM_EXPLODE_NEAR = registerFixed("jdam_explode_near", 500f);
    public static final RegistryObject<SoundEvent> JDAM_EXPLODE_FAR = registerFixed("jdam_explode_far", 500f);

    /** 近防炮：起转+开火 / 连续开火循环 / 远距层 / 停火转管。听距按格，音量走 sounds.json。 */
    public static final RegistryObject<SoundEvent> CIWS_FIRE = registerFixed("ciws_fire", 200f);
    public static final RegistryObject<SoundEvent> CIWS_FIRE_FAR = registerFixed("ciws_fire_far", 360f);
    public static final RegistryObject<SoundEvent> CIWS_FIRE_LOOP = registerFixed("ciws_fire_loop", 200f);
    public static final RegistryObject<SoundEvent> CIWS_FIRE_LOOP_FAR = registerFixed("ciws_fire_loop_far", 360f);
    public static final RegistryObject<SoundEvent> CIWS_SPINDOWN = registerFixed("ciws_spindown", 160f);

    /** Warium conventional blast + fragment flyby (fixed hear-range, volume in sounds.json / playLocalSound). */
    public static final RegistryObject<SoundEvent> WARIUM_FARBLAST = registerFixed("warium_farblast", 500f);
    public static final RegistryObject<SoundEvent> WARIUM_TINYBLAST = registerFixed("warium_tinyblast", 400f);
    public static final RegistryObject<SoundEvent> WARIUM_EXPLOSIONSMALL = registerFixed("warium_explosionsmall", 400f);
    public static final RegistryObject<SoundEvent> WARIUM_SMALLEXPLOSIONDISTANT = registerFixed("warium_smallexplosiondistant", 500f);
    public static final RegistryObject<SoundEvent> WARIUM_EXPLOSIONLARGE = registerFixed("warium_explosionlarge", 500f);
    public static final RegistryObject<SoundEvent> WARIUM_EXPLOSIONLARGEFAR = registerFixed("warium_explosionlargefar", 500f);
    public static final RegistryObject<SoundEvent> WARIUM_COLOSSALEXPLOSION = registerFixed("warium_colossalexplosion", 500f);
    public static final RegistryObject<SoundEvent> WARIUM_COLOSSALEXPLOSIONFAR = registerFixed("warium_colossalexplosionfar", 500f);
    public static final RegistryObject<SoundEvent> WARIUM_WIZZ1 = register("warium_wizz1");
    public static final RegistryObject<SoundEvent> WARIUM_WIZZ2 = register("warium_wizz2");
    public static final RegistryObject<SoundEvent> WARIUM_WIZZ3 = register("warium_wizz3");
    public static final RegistryObject<SoundEvent> WARIUM_CRACK1 = register("warium_crack1");
    public static final RegistryObject<SoundEvent> WARIUM_CRACK2 = register("warium_crack2");
    public static final RegistryObject<SoundEvent> WARIUM_CRACK3 = register("warium_crack3");
    public static final RegistryObject<SoundEvent> WARIUM_BOUNCE = register("warium_bounce");

    /**
     * TR-5 R1 履带行驶哗啦声（用户 10-29 提供的素材，见 sounds/ATTRIBUTION.txt）：重型 = 轴心国那套、轻型 = 法国那套；车外单声道按距离
     * 衰减（固定听距），坐在这辆车上听车内立体声（{@code TrackLoopSound} 贴着听者、不衰减）。
     */
    public static final RegistryObject<SoundEvent> TRACK_CLATTER_HEAVY_EXT = registerFixed("track_clatter_heavy_ext", 48f);
    public static final RegistryObject<SoundEvent> TRACK_CLATTER_HEAVY_INT = register("track_clatter_heavy_int");
    public static final RegistryObject<SoundEvent> TRACK_CLATTER_LIGHT_EXT = registerFixed("track_clatter_light_ext", 40f);
    public static final RegistryObject<SoundEvent> TRACK_CLATTER_LIGHT_INT = register("track_clatter_light_int");
    /** TR-5 R1 履带车发动机（用户 10-29 素材：重型 = Pershing、轻型 = Vickers）：启动一下，再按转速 / 负荷在怠速与高转两条循环之间混。 */
    public static final RegistryObject<SoundEvent> TRACK_ENGINE_START_HEAVY = registerFixed("track_engine_start_heavy", 64f);
    public static final RegistryObject<SoundEvent> TRACK_ENGINE_IDLE_HEAVY = registerFixed("track_engine_idle_heavy", 64f);
    public static final RegistryObject<SoundEvent> TRACK_ENGINE_THROTTLE_HEAVY = registerFixed("track_engine_throttle_heavy", 64f);
    public static final RegistryObject<SoundEvent> TRACK_ENGINE_START_LIGHT = registerFixed("track_engine_start_light", 48f);
    public static final RegistryObject<SoundEvent> TRACK_ENGINE_IDLE_LIGHT = registerFixed("track_engine_idle_light", 48f);
    public static final RegistryObject<SoundEvent> TRACK_ENGINE_THROTTLE_LIGHT = registerFixed("track_engine_throttle_light", 48f);
    /** TR-5 R1 自动档升 / 降档（用户 10-29 素材）；扳手修履带：拿起、拧动、收起（用户 10-29 素材）。 */
    public static final RegistryObject<SoundEvent> TRACK_GEAR_UP = registerFixed("track_gear_up", 32f);
    public static final RegistryObject<SoundEvent> TRACK_GEAR_DOWN = registerFixed("track_gear_down", 32f);
    public static final RegistryObject<SoundEvent> TRACK_REPAIR_START = register("track_repair_start");
    public static final RegistryObject<SoundEvent> TRACK_REPAIR_USE = register("track_repair_use");
    public static final RegistryObject<SoundEvent> TRACK_REPAIR_END = register("track_repair_end");
    /** TR-5 R1 履带中弹（用户 10-29 素材，每组几段随机）：机炮小口径 / 跳弹呼啸 / 大口径与破甲 / 打断 / 断了的排上的格被打烂拆掉。 */
    public static final RegistryObject<SoundEvent> TRACK_HIT_SMALL = registerFixed("track_hit_small", 48f);
    public static final RegistryObject<SoundEvent> TRACK_RICOCHET = registerFixed("track_ricochet", 48f);
    public static final RegistryObject<SoundEvent> TRACK_HIT_BIG = registerFixed("track_hit_big", 96f);
    public static final RegistryObject<SoundEvent> TRACK_SNAP = registerFixed("track_snap", 96f);
    public static final RegistryObject<SoundEvent> TRACK_DESTROYED = registerFixed("track_destroyed", 64f);

    /**
     * 核弹机拦截支线（CZ-1）：防空警报（公有领域录音 Civil-defense-siren-waver，见 sounds/ATTRIBUTION.txt），起转 / 循环 / 收尾三段，
     * 据点周围 5 座塔各放一份（NukeSirenSound，固定听距 1500 格）；核弹下落 22 秒倒计时的时钟滴答（自合成）。
     */
    public static final RegistryObject<SoundEvent> NUKE_SIREN_START = registerFixed("nuke_siren_start", 1500f);
    public static final RegistryObject<SoundEvent> NUKE_SIREN_LOOP = registerFixed("nuke_siren_loop", 1500f);
    public static final RegistryObject<SoundEvent> NUKE_SIREN_END = registerFixed("nuke_siren_end", 1500f);
    public static final RegistryObject<SoundEvent> NUKE_FALL_TICK = register("nuke_fall_tick");
    public static final RegistryObject<SoundEvent> NUKE_FALL_TOCK = register("nuke_fall_tock");

    private static RegistryObject<SoundEvent> register(String name) {
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(
            new ResourceLocation(RadarAddonMod.MOD_ID, name)));
    }

    private static RegistryObject<SoundEvent> registerFixed(String name, float rangeBlocks) {
        return SOUND_EVENTS.register(name, () -> SoundEvent.createFixedRangeEvent(
            new ResourceLocation(RadarAddonMod.MOD_ID, name), rangeBlocks));
    }
}
