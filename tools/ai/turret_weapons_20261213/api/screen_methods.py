"""Ten modified RCWS screen methods, preserved verbatim, in a declared surrounding UI boundary."""
import hashlib

METHODS=['containerTick','trackLock','holdStab','captureStab','probeRange','toggleStab','drawLead','station','worldLook','sendWorldAim']

def write(build,base,java,call):
    src=base/'client/screen/RcwsStationScreen.java'
    directory=build/'exact-screen-methods'
    directory.mkdir(exist_ok=True)
    for stale in directory.glob('*.java.txt'):stale.unlink()
    call([java,'-cp',build/'generator','ExactMethods',src,directory,*METHODS])
    methods=[(directory/(name+'.java.txt')).read_text() for name in METHODS]
    body='''package com.yourname.radaraddon.client.screen;
import com.yourname.radaraddon.client.display.RcwsFeedCapture;
import com.yourname.radaraddon.client.rcws.*;
import com.yourname.radaraddon.network.RcwsActionPacket;
import com.yourname.radaraddon.rcws.*;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
public class RcwsStationScreen extends AbstractContainerScreen<RcwsStationMenu> {
    private float yaw,pitch,sens,zoom,leadYaw,leadPitch;
    private int fovStep,heldYaw,heldPitch,seenNetSeq,rangeM;
    private long quietUntil;
    private boolean seeded,stab,wasLocked,wasSlewing,cues,thermal,heavy;
    private Vec3 stabPoint;
    private RcwsStationKind kind;
    public RcwsStationScreen(RcwsStationMenu menu,Inventory inventory,Component title){super(menu,inventory,title);}
    // Unmodified surrounding UI declarations: their implementation is deliberately outside this check.
    private void seedFromStation(){throw new UnsupportedOperationException();}
    private void syncIff(RcwsStationBlockEntity station){throw new UnsupportedOperationException();}
    private boolean iffEditing(){throw new UnsupportedOperationException();}
    private float pitchLo(){throw new UnsupportedOperationException();}
    private float pitchHi(){throw new UnsupportedOperationException();}
    private void preview(){throw new UnsupportedOperationException();}
    private boolean mouseOverFeed(){throw new UnsupportedOperationException();}
    private void send(int op,float a,float b){throw new UnsupportedOperationException();}
    private boolean vis(RcwsElement element){throw new UnsupportedOperationException();}
    private int[] projectSight(Vec3 eye,Vec3 forward,Vec3 world){throw new UnsupportedOperationException();}
    private void ring(GuiGraphics g,int cx,int cy,int radius,int argb){throw new UnsupportedOperationException();}
    protected void renderBg(GuiGraphics g,float partial,int mx,int my){throw new UnsupportedOperationException();}
'''+ '\n\n'.join(methods)+'\n}\n'
    dst=build/'facades/com/yourname/radaraddon/client/screen/RcwsStationScreen.java'
    dst.parent.mkdir(parents=True,exist_ok=True);dst.write_text(body)
    records=[{'source':'src/main/java/com/yourname/radaraddon/client/screen/RcwsStationScreen.java',
              'method':name,'sha256':hashlib.sha256(raw.encode()).hexdigest(),
              'extraction':'JDK parser source span, no body edits; surrounding unchanged UI declarations only'}
             for name,raw in zip(METHODS,methods)]
    return dst,records
