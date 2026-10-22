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

    /** mocap：循环阶段标签 takeoff→orbit→strike→orbit2→land */
    public static final KeyMapping MOCAP_TAG = new KeyMapping(
            "key.radaraddon.mocap_tag",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.radaraddon"
    );

    /** mocap：标记投弹 release */
    public static final KeyMapping MOCAP_MARK = new KeyMapping(
            "key.radaraddon.mocap_mark",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_F,
            "key.categories.radaraddon"
    );

    public static final KeyMapping MYSHIP = new KeyMapping(
            "key.radaraddon.myship",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_C,
            "key.categories.radaraddon"
    );

    /** mocap 工作室：默认不绑定，需 /carrier studio 后才启用（可自行改键） */
    public static final KeyMapping MOCAP_STUDIO = new KeyMapping(
            "key.radaraddon.mocap_studio",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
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

    /** 机载雷达 / 机载火控 HUD：下一组挂架（默认 N，控制里可改；滚轮仍可用） */
    public static final KeyMapping HUD_STORE_NEXT = new KeyMapping(
            "key.radaraddon.hud_next_pylon",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_N,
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
        event.register(MOCAP_TAG);
        event.register(MOCAP_MARK);
        event.register(MYSHIP);
        event.register(MOCAP_STUDIO);
        event.register(HUD_RADAR_MODE);
        event.register(HUD_RADAR_RANGE);
        event.register(HUD_SCAN_LEFT);
        event.register(HUD_SCAN_RIGHT);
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
        event.register(WEAPON_CAM);
        event.register(WORLD_MAP);
        event.register(AI_ISLAND);
    }
}
