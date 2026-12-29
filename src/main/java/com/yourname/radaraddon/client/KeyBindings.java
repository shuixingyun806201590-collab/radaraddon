package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class KeyBindings {
    public static final KeyMapping HEADTRACK_LOCK = new KeyMapping(
            "key.radaraddon.headtrack_lock",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            "key.categories.radaraddon"
    );

    public static final KeyMapping ARENA_HUD = new KeyMapping(
            "key.radaraddon.arena_hud",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            "key.categories.radaraddon"
    );

    public static final KeyMapping PPI_REPLAY = new KeyMapping(
            "key.radaraddon.ppi_replay",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_P,
            "key.categories.radaraddon"
    );

    public static final KeyMapping MYSHIP = new KeyMapping(
            "key.radaraddon.myship",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_C,
            "key.categories.radaraddon"
    );

    public static final KeyMapping HUD_RADAR_MODE = new KeyMapping(
            "key.radaraddon.hud_radar_mode",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            "key.categories.radaraddon"
    );

    public static final KeyMapping HUD_RADAR_RANGE = new KeyMapping(
            "key.radaraddon.hud_radar_range",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_Y,
            "key.categories.radaraddon"
    );

    public static final KeyMapping HUD_SCAN_LEFT = new KeyMapping(
            "key.radaraddon.hud_scan_left",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT_BRACKET,
            "key.categories.radaraddon"
    );

    public static final KeyMapping HUD_SCAN_RIGHT = new KeyMapping(
            "key.radaraddon.hud_scan_right",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_RIGHT_BRACKET,
            "key.categories.radaraddon"
    );

    /** AR-1：扫描空域中心上抬 / 下压（默认 PgUp / PgDn，原版与本模组都没占）。 */
    public static final KeyMapping HUD_SCAN_UP = new KeyMapping(
            "key.radaraddon.hud_scan_up",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_PAGE_UP,
            "key.categories.radaraddon"
    );

    public static final KeyMapping HUD_SCAN_DOWN = new KeyMapping(
            "key.radaraddon.hud_scan_down",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_PAGE_DOWN,
            "key.categories.radaraddon"
    );

    /** AR-1：扫描方位宽度 / 俯仰高度循环（默认 Home / End）。 */
    public static final KeyMapping HUD_SCAN_WIDTH = new KeyMapping(
            "key.radaraddon.hud_scan_width",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_HOME,
            "key.categories.radaraddon"
    );

    public static final KeyMapping HUD_SCAN_HEIGHT = new KeyMapping(
            "key.radaraddon.hud_scan_height",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_END,
            "key.categories.radaraddon"
    );

    /** AR-1：光电头瞄开关（默认 ;）。开着时准星变四角框，F 改为光电锁定。 */
    public static final KeyMapping HUD_HEAD_AIM = new KeyMapping(
            "key.radaraddon.hud_head_aim",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_SEMICOLON,
            "key.categories.radaraddon"
    );

    /** VW-1：机载雷达 HUD 里收放起落架（默认 '）。本机全部起落架一起收/放，承重时地面防收锁。 */
    public static final KeyMapping HUD_GEAR = new KeyMapping(
            "key.radaraddon.hud_gear",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_APOSTROPHE,
            "key.categories.radaraddon"
    );

    /** VW-1：机载雷达 HUD 机轮刹车（默认 `）：按住满刹，松开即松。 */
    public static final KeyMapping HUD_BRAKE = new KeyMapping(
            "key.radaraddon.hud_brake",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_GRAVE_ACCENT,
            "key.categories.radaraddon"
    );

    /** 用户 10-27 "锁车得额外多个键"：机载雷达 HUD 停机刹车（默认 =）：按一下锁上，再按松开（原来的双击 ` 已取消，免得点刹误锁）。 */
    public static final KeyMapping HUD_PARK_BRAKE = new KeyMapping(
            "key.radaraddon.hud_park_brake",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_EQUAL,
            "key.categories.radaraddon"
    );

    /** EM-1：机载雷达 HUD 弹射键（默认 \）：前轮停在弹射器挂钩区里 = 立即挂钩，已挂上 = 弹射（弹射器照做预检）。 */
    public static final KeyMapping HUD_CATAPULT = new KeyMapping(
            "key.radaraddon.hud_catapult",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_BACKSLASH,
            "key.categories.radaraddon"
    );

    /** AG-1：机载雷达 HUD 尾钩手柄（默认 -）：放下 / 收起本机尾钩（与尾钩方块的红石取或）。 */
    public static final KeyMapping HUD_TAILHOOK = new KeyMapping(
            "key.radaraddon.hud_tailhook",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_MINUS,
            "key.categories.radaraddon"
    );

    /** PC-5 r5：机载雷达 HUD 减速伞手柄（默认 Backspace，紧挨 = 和 \ 这一排着陆键）：本机有伞开着就抛掉，否则拉出全部装好的减速伞。 */
    public static final KeyMapping HUD_CHUTE = new KeyMapping(
            "key.radaraddon.hud_chute",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_BACKSPACE,
            "key.categories.radaraddon"
    );

    public static final KeyMapping HUD_FIRE = new KeyMapping(
            "key.radaraddon.hud_fire",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_X,
            "key.categories.radaraddon"
    );

    public static final KeyMapping MANPADS_AIM = new KeyMapping(
            "key.radaraddon.portableantiairmissilelauncherlockbutton",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_X,
            "key.categories.radaraddon"
    );

    /** 机载 HUD：循环电子战吊舱 OFF/EA/EP/GST（默认 V） */
    public static final KeyMapping HUD_EW = new KeyMapping(
            "key.radaraddon.hud_ew",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.radaraddon"
    );

    public static final KeyMapping HUD_DECOY = new KeyMapping(
            "key.radaraddon.hud_decoy",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_Z,
            "key.categories.radaraddon"
    );

    public static final KeyMapping HUD_ARM = new KeyMapping(
            "key.radaraddon.hud_arm",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            "key.categories.radaraddon"
    );

    public static final KeyMapping HUD_EO = new KeyMapping(
            "key.radaraddon.hud_eo",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_T,
            "key.categories.radaraddon"
    );

    /** 旧进炮键。武器站不再从雷达进入，只吞掉按键。 */
    public static final KeyMapping HUD_GUN = new KeyMapping(
            "key.radaraddon.hud_gun",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_U,
            "key.categories.radaraddon"
    );

    /** 机载雷达 / 机载火控 HUD：上一组挂架（滚轮仍可用） */
    public static final KeyMapping HUD_STORE_PREV = new KeyMapping(
            "key.radaraddon.hud_store_prev",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_COMMA,
            "key.categories.radaraddon"
    );

    /** 机载雷达 / 机载火控 HUD：下一组挂架（默认 .，控制里可改；滚轮仍可用） */
    public static final KeyMapping HUD_STORE_NEXT = new KeyMapping(
            "key.radaraddon.hud_next_pylon",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_PERIOD,
            "key.categories.radaraddon"
    );

    /** 机载 HUD：进表 / 锁定（mocap 录制时仍把 F 留给标记投弹） */
    public static final KeyMapping HUD_CUE_LOCK = new KeyMapping(
            "key.radaraddon.hud_cue_lock",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_F,
            "key.categories.radaraddon"
    );

    public static final KeyMapping WORLD_MAP = new KeyMapping(
            "key.radaraddon.world_map",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_J,
            "key.categories.radaraddon"
    );

    /** OP：站在 AI 岛上打开编辑器（默认不绑定，避免抢键） */
    public static final KeyMapping AI_ISLAND = new KeyMapping(
            "key.radaraddon.ai_island",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            "key.categories.radaraddon"
    );

    /** 坐在转台结构座椅上：接管 / 释放炮手（视线瞄准、左键开火） */
    public static final KeyMapping TEL_GUNNER = new KeyMapping(
            "key.radaraddon.tel_gunner",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_O,
            "key.categories.radaraddon"
    );

    /** 坐在转台结构座椅上：伸缩钢臂伸出 / 收回（PL-011，按住动、松开停） */
    public static final KeyMapping TEL_BOOM_OUT = new KeyMapping(
            "key.radaraddon.tel_boom_out",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_UP,
            "key.categories.radaraddon"
    );
    public static final KeyMapping TEL_BOOM_IN = new KeyMapping(
            "key.radaraddon.tel_boom_in",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_DOWN,
            "key.categories.radaraddon"
    );

    /** 坐在转台结构座椅上：变幅铰座 上扬 / 下俯（PL-011，按住动、松开停） */
    public static final KeyMapping TEL_LUFF_UP = new KeyMapping(
            "key.radaraddon.tel_luff_up",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_RIGHT,
            "key.categories.radaraddon"
    );
    public static final KeyMapping TEL_LUFF_DOWN = new KeyMapping(
            "key.radaraddon.tel_luff_down",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT,
            "key.categories.radaraddon"
    );

    /** 坐在转台结构座椅上：吊钩 起升 / 下放（BOOM-3，按住动、松开停） */
    public static final KeyMapping TEL_HOIST_UP = new KeyMapping(
            "key.radaraddon.tel_hoist_up",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R,
            "key.categories.radaraddon"
    );
    public static final KeyMapping TEL_HOIST_DOWN = new KeyMapping(
            "key.radaraddon.tel_hoist_down",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_L,
            "key.categories.radaraddon"
    );

    /** 坐在转台结构座椅上：吊钩 抓起 / 放下货物（BOOM-3 C2，按一下切换） */
    public static final KeyMapping TEL_HOOK_TOGGLE = new KeyMapping(
            "key.radaraddon.tel_hook_toggle",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_M,
            "key.categories.radaraddon"
    );

    /** 武器跟随视角（用户 10-22，战雷/战舰世界式）：B 跟随自己最新在飞的导弹/炸弹，再按返回；Shift+B 开关发射后自动跟随。 */
    public static final KeyMapping WEAPON_CAM = new KeyMapping(
            "key.radaraddon.weapon_cam",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            "key.categories.radaraddon"
    );

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(HEADTRACK_LOCK);
        event.register(ARENA_HUD);
        event.register(PPI_REPLAY);
        event.register(MYSHIP);
        event.register(HUD_RADAR_MODE);
        event.register(HUD_RADAR_RANGE);
        event.register(HUD_SCAN_LEFT);
        event.register(HUD_SCAN_RIGHT);
        event.register(HUD_SCAN_UP);
        event.register(HUD_SCAN_DOWN);
        event.register(HUD_SCAN_WIDTH);
        event.register(HUD_SCAN_HEIGHT);
        event.register(HUD_HEAD_AIM);
        event.register(HUD_GEAR);
        event.register(HUD_BRAKE);
        event.register(HUD_PARK_BRAKE);
        event.register(HUD_CATAPULT);
        event.register(HUD_TAILHOOK);
        event.register(HUD_CHUTE);
        event.register(HUD_FIRE);
        event.register(MANPADS_AIM);
        event.register(HUD_EW);
        event.register(HUD_DECOY);
        event.register(HUD_ARM);
        event.register(HUD_EO);
        event.register(HUD_GUN);
        event.register(HUD_STORE_PREV);
        event.register(HUD_STORE_NEXT);
        event.register(HUD_CUE_LOCK);
        event.register(TEL_GUNNER);
        event.register(TEL_BOOM_OUT);
        event.register(TEL_BOOM_IN);
        event.register(TEL_LUFF_UP);
        event.register(TEL_LUFF_DOWN);
        event.register(TEL_HOIST_UP);
        event.register(TEL_HOIST_DOWN);
        event.register(TEL_HOOK_TOGGLE);
        event.register(WEAPON_CAM);
        event.register(WORLD_MAP);
        event.register(AI_ISLAND);
    }
}
