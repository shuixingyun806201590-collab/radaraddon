package com.yourname.radaraddon.testflight.craft.client;
import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.client.KeyBindings;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class CraftKeys {
    private static KeyMapping pilot(String text,int code){
        return new KeyMapping(text,FLIGHT,InputConstants.Type.KEYSYM,code,"控制学飞行辅助");
    }
    private static final net.minecraftforge.client.settings.IKeyConflictContext FLIGHT=new net.minecraftforge.client.settings.IKeyConflictContext(){
        public boolean isActive(){return CraftClient.flightControlActive() && KeyConflictContext.IN_GAME.isActive();}
        public boolean conflicts(net.minecraftforge.client.settings.IKeyConflictContext other){return other==this;}
    };
    private static final net.minecraftforge.client.settings.IKeyConflictContext ENGINE_CONTEXT=new net.minecraftforge.client.settings.IKeyConflictContext(){
        public boolean isActive(){return CraftClient.engineContext();}
        public boolean conflicts(net.minecraftforge.client.settings.IKeyConflictContext other){return other==this || other==FLIGHT;}
    };
    private static final net.minecraftforge.client.settings.IKeyConflictContext PHOTO_CONTEXT=new net.minecraftforge.client.settings.IKeyConflictContext(){
        public boolean isActive(){return FlightPhotoView.selected() && CraftClient.engineContext() && CraftClient.ownsView();}
        public boolean conflicts(net.minecraftforge.client.settings.IKeyConflictContext other){return other==this;}
    };
    public static final KeyMapping PHOTO_SIDE=new KeyMapping("key.radaraddon.flight_photo_side",PHOTO_CONTEXT,
            InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_H,"控制学飞行辅助");
    public static final KeyMapping UP=pilot("增加油门",GLFW.GLFW_KEY_PAGE_UP), DOWN=pilot("降低油门",GLFW.GLFW_KEY_PAGE_DOWN),
        PITCH_UP=pilot("控制学：抬头",GLFW.GLFW_KEY_DOWN),PITCH_DOWN=pilot("控制学：低头",GLFW.GLFW_KEY_UP),
        LEFT=pilot("控制学：向左滚转",GLFW.GLFW_KEY_LEFT),RIGHT=pilot("控制学：向右滚转",GLFW.GLFW_KEY_RIGHT),
        LEVEL=pilot("控制学：一键回平",GLFW.GLFW_KEY_H), MODE=pilot("控制学：切换鼠标／手动",GLFW.GLFW_KEY_RIGHT_ALT);
    public static final KeyMapping NOSE_UP=pilot("飞行：抬头",GLFW.GLFW_KEY_W),NOSE_DOWN=pilot("飞行：低头",GLFW.GLFW_KEY_S),
        BANK_LEFT=pilot("飞行：左滚",GLFW.GLFW_KEY_A),BANK_RIGHT=pilot("飞行：右滚",GLFW.GLFW_KEY_D),
        RUDDER_LEFT=pilot("飞行：左舵",GLFW.GLFW_KEY_Q),RUDDER_RIGHT=pilot("飞行：右舵",GLFW.GLFW_KEY_E),
        THROTTLE=pilot("飞行：自动速度 / 手动油门",GLFW.GLFW_KEY_RIGHT_CONTROL),
        EJECT=pilot("飞行：长按弹射逃生",GLFW.GLFW_KEY_DELETE),
        ENGINE=new KeyMapping("飞行：螺旋桨 / 旋翼发动机启停",ENGINE_CONTEXT,InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_I,"控制学飞行辅助"),
        PANEL=new KeyMapping("飞行：飞机管理",ENGINE_CONTEXT,InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_HOME,"控制学飞行辅助");
    private static final KeyMapping[] CONTROLS={UP,DOWN,PITCH_UP,PITCH_DOWN,LEFT,RIGHT,MODE,LEVEL,PHOTO_SIDE,
            NOSE_UP,NOSE_DOWN,BANK_LEFT,BANK_RIGHT,RUDDER_LEFT,RUDDER_RIGHT,THROTTLE,EJECT};
    private static boolean sideHeld;

    // Physical events preserve sub-tick taps. Ignore auto-repeat, including across a T exit.
    static boolean photoSideEvent(int action){
        if(action==GLFW.GLFW_RELEASE){sideHeld=false;return false;}
        boolean active=!PHOTO_SIDE.isUnbound() && PHOTO_SIDE.isConflictContextAndModifierActive();
        if(action==GLFW.GLFW_PRESS)sideHeld=active;
        // Forge increments every mapping for this key before dispatching the physical event.
        if(!active && !sideHeld){drain(PHOTO_SIDE);return false;}
        consumeSideBindings();
        return action==GLFW.GLFW_PRESS;
    }
    static boolean photoSideClick(){
        if(!PHOTO_SIDE.consumeClick())return false;
        if(PHOTO_SIDE.isUnbound() || !PHOTO_SIDE.isConflictContextAndModifierActive()){
            drain(PHOTO_SIDE);
            return false;
        }
        consumeSideBindings();
        return !sideHeld;
    }
    private static void drain(KeyMapping key){while(key.consumeClick()){}}
    private static void consumeSideBindings(){
        drain(PHOTO_SIDE);
        if(PHOTO_SIDE.getKey().equals(LEVEL.getKey()))drain(LEVEL);
        if(PHOTO_SIDE.getKey().equals(KeyBindings.ARENA_HUD.getKey()))drain(KeyBindings.ARENA_HUD);
    }
    static void resetControls(){
        sideHeld=false;
        for(var key:CONTROLS){
            key.setDown(false);
            drain(key);
        }
    }
    @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e){
        for(var key:CONTROLS)e.register(key);
        e.register(PANEL);e.register(ENGINE);
    }
}
