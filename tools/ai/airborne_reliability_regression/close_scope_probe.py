#!/usr/bin/env python3
"""Run the actual HUD renderer, diagnostic, console AZ/EL draw and console PPI click with recorded GUI boundaries."""
import argparse
from pathlib import Path
import re
import tempfile

from contact_adapter_probe import java_block
from hud_render_probe import build_sources, HARNESS, HMD, PKG, ROOT
from track_probe import compile_probe, run


STATION = """package com.yourname.radaraddon.client.hmd;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.core.*;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.phys.*;
import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.client.display.*;
import com.yourname.radaraddon.network.*;

class StationFixture {
    final Font font = Minecraft.getInstance().font;
    static class Menu { BlockPos getBlockPos() { return new BlockPos(9_000_000, 2, 3); } }
    final Menu menu = new Menu();
    enum Format { PPI, AZEL, ATTK }
    Format format = Format.PPI;
    int ppiX, ppiY, ppiSize = 240, rangeMeters = 2000;
    float scrScanEl;
    long primaryLockedId, eoLockId, iffFlashUntil;
    boolean powerKnown = true;
    AirborneRadarBlockEntity.AirborneMode mode = AirborneRadarBlockEntity.AirborneMode.TWS;
    List<AirborneRadarTarget> targets;
    List<AirborneMissileTrack> missiles = List.of();
    List<Long> lockedShipIds = List.of(), candidates = List.of();
    Vec3 lastReceivedRadarWorldPos;
    Vec3 ownVel() { return Vec3.ZERO; }
    static class RadarWorkstationUi {
        static int MIL_MUTED, MIL_FRIEND, MIL_PHOS, MIL_AMBER, MIL_WARN;
    }
    static class GuiPpiBlit {
        __CHOOSE_CANVAS__
        __GUI_ORIGIN__
    }
    __ORIGIN__
    __FIND__
    __AZEL__
    boolean pick(int button, double mx, double my) {
        __CLICK__
        return false;
    }
}
"""

PROBE = '''package com.yourname.radaraddon.client.hmd;
import java.util.*;
import net.minecraft.client.gui.*;
import net.minecraft.world.phys.*;
import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.client.display.*;
import probe.Record;

public class CloseScopeProbe extends HudRenderProbe {
    static int checks;
    static final List<String> failures = new ArrayList<>();

    static void check(boolean passed, String name) {
        checks++;
        if (!passed) failures.add(name);
    }

    static int[] mark() {
        for (var event : Record.calls)
            if ("scope_mark".equals(event.get("type"))) return new int[]{(int)event.get("x"), (int)event.get("y")};
        return null;
    }

    static int[] hud(SensorFeedCache.AirborneFeed feed, int view) throws Exception {
        Record.clear();
        set(HudRadarScope.class, "viewMode", view);
        HudRadarScope.render(new GuiGraphics(), MC.font, MC, POS, feed, 1f, true, -100, -100, false);
        return mark();
    }

    static int[] station(StationFixture screen) {
        Record.clear();
        screen.drawAzEl(new GuiGraphics());
        return mark();
    }

    public static void main(String[] args) throws Exception {
        for (int distance : new int[]{1, 3, 8, 15, 16, 25, 39, 50, 120, 300, 800}) {
            for (Vec3 receiver : new Vec3[]{new Vec3(5000,90,300), Vec3.ZERO}) {
                StationFixture screen = new StationFixture();
                var feed = reset(0);
                feed.displayRange = screen.rangeMeters;
                feed.radarPos = screen.lastReceivedRadarWorldPos = receiver;
                feed.scan.userAzWorld = feed.scan.volAzWorld = 0;
                feed.scan.userElWorld = feed.scan.volElWorld = 0;
                // Both vehicles move sideways at the same speed. Every received relative bearing is straight ahead.
                var contact = target(7,receiver.add(distance,0,0),new Vec3(0,0,1000),distance,0,0,false,false);
                screen.targets = feed.targets = List.of(contact);
                int[][] reference = new int[3][];
                int[] origin = StationFixture.GuiPpiBlit.airborneOrigin(screen.ppiSize,feed);
                int[] ppiPixel = new int[2];
                AirbornePpiGeom.toPixels(distance,0,0,(double)origin[2]/screen.rangeMeters,origin[0],origin[1],ppiPixel);
                for (int delay : new int[]{0,350,700,1000}) {
                    feed.observationUpdatedAtMs = probe.Clock.millis()-delay;
                    String id = " distance="+distance+" worldOrigin="+(receiver==Vec3.ZERO)+" delay="+delay;
                    for (int view=0;view<3;view++) {
                        int[] pixel = hud(feed,view);
                        if (delay == 0) reference[view] = pixel;
                        var layout = HudRadarScope.lastLayout();
                        int center = layout.gx + (layout.gw-1)/2;
                        check(pixel != null && pixel[0] == center && Arrays.equals(pixel, reference[view]),
                                "HUD view="+view+id);
                        check(pixel != null && layout.hits.stream().anyMatch(h -> h.id().equals("TGT")
                                && h.shipId()==7 && (h.x0()+h.x1())/2==pixel[0] && (h.y0()+h.y1())/2==pixel[1]),
                                "HUD pick view="+view+id);
                    }
                    String diagnostic = HudRadarScope.contactDiagnostic(POS,7);
                    check(diagnostic.contains("rel=0.0/0.0") && diagnostic.endsWith("gate=shown"), "diagnostic"+id);
                    check(Arrays.equals(station(screen), new int[]{screen.ppiSize/2,screen.ppiSize/2}), "console AZ/EL"+id);
                    Record.clear();
                    check(screen.pick(0,ppiPixel[0],ppiPixel[1]) && Record.commands.size()==1, "console PPI pick"+id);
                }
            }
        }
        var feed = reset(0);
        feed.radarPos = new Vec3(500,90,300);
        for (boolean friend : new boolean[]{false,true}) {
            feed.targets = List.of(target(7,feed.radarPos.add(8,0,0),Vec3.ZERO,8,0,0,false,friend));
            check(hud(feed,1)!=null, "8-block reported friend="+friend);
            check(HudRadarScope.contactDiagnostic(POS,7).endsWith("gate=shown"),
                    "8-block diagnostic friend="+friend);
        }
        check(hud(feed,1)!=null, "IFF before expiry");
        feed.targets = List.of(target(7,feed.radarPos.add(120,0,0),Vec3.ZERO,120,0,0,false,false));
        feed.observationUpdatedAtMs = probe.Clock.millis()-120_000;
        check(hud(feed,1)==null && HudRadarScope.contactDiagnostic(POS,7).endsWith("gate=expired"), "expired RF");
        for (int distance : new int[]{1,3,8,15,16,25,39,40}) {
            feed = reset(0);
            feed.targets = List.of(target(71,new Vec3(distance,0,0),Vec3.ZERO,distance,0,0,false,false),
                                   target(72,new Vec3(500,0,20),Vec3.ZERO,500,0,0,false,false),
                                   target(73,new Vec3(10,0,0),Vec3.ZERO,10,0,0,false,true));
            HudRadarScope.tickCues(MC, POS, false);
            check(HudRadarScope.isCue(71), "near candidate with another contact at " + distance);
            check(!HudRadarScope.isCue(73), "friendly excluded at " + distance);
        }
        System.out.println("close scopes "+(checks-failures.size())+"/"+checks);
        if (!failures.isEmpty()) throw new AssertionError(failures.size()+" failed: "+failures.subList(0,Math.min(8,failures.size())));
    }
}
'''


def execute(root):
    source = root / 'src/main/java'
    with tempfile.TemporaryDirectory(prefix='close-scope-') as directory:
        work = Path(directory)
        paths, _, _ = build_sources(root, work)
        stubs = work / 'stubs'
        # Keep the original HUD fixture and add only the diagnostic and drawing calls this scenario needs.
        hud_path = stubs / HMD / 'HudRadarScope.java'
        hud_source = (source / HMD / 'HudRadarScope.java').read_text()
        diagnostic = java_block(hud_source, 'public static String contactDiagnostic')
        scope = hud_path.read_text()
        # Run cue selection on the real server-reported contact list as well as rendering it.
        selection = java_block(hud_source, 'public static void tickCues(Minecraft mc, BlockPos radarPos, boolean sync)')
        scope = scope.replace('public static void tickCues(Minecraft m,BlockPos p,boolean sync){probe.Record.count("cue_tick");}', selection)
        helpers = [java_block(hud_source, sig) for sig in (
            'private static int twsCueMax(', 'private static long lockedId(',
            'private static boolean inFeed(', 'private static double lookDot(')]
        hud_path.write_text(scope.rstrip()[:-1] + diagnostic.replace(
            'System.currentTimeMillis()', 'probe.Clock.millis()') + '\n' + '\n'.join(helpers) + '\n}')
        cues = stubs / PKG / 'network/SetHudCuesPacket.java'
        cues.write_text('package com.yourname.radaraddon.network; public record SetHudCuesPacket('
                        'net.minecraft.core.BlockPos position, java.util.List<Long> contacts) {}')
        paths.append(cues)
        # A live resolver on the moving ship is far from the valid packet origin (0,0,0).
        boundary = stubs / HMD / 'AirborneHmdHud.java'
        boundary.write_text(boundary.read_text().replace('radarWorldPos(Level l,BlockPos p){return Vec3.ZERO;}',
                'radarWorldPos(Level l,BlockPos p){return new Vec3(9_000_000,2,3);}'))
        graphics = stubs / 'net/minecraft/client/gui/GuiGraphics.java'
        graphics.write_text(graphics.read_text().replace('public class GuiGraphics {',
                'public class GuiGraphics { public void drawString(Font f,String t,int x,int y,int c,boolean s){}'))
        packet = stubs / PKG / 'network/LockAirborneTargetPacket.java'
        packet.write_text(packet.read_text().replace('public static final int CUE',
                'public LockAirborneTargetPacket(net.minecraft.core.BlockPos p,long id){this(p,id,false);}public static final int CUE'))
        config = stubs / PKG / 'combat/CombatRangeConfig.java'
        minimum = re.search(r'SEARCH_MIN_EFFECTIVE\s*=\s*(\d+)',
                (source / PKG / 'combat/CombatRangeConfig.java').read_text()).group(1)
        config.write_text(re.sub(r'SEARCH_MIN_EFFECTIVE=\d+', 'SEARCH_MIN_EFFECTIVE='+minimum, config.read_text()))
        code = (source / PKG / 'client/screen/AirborneRadarScreen.java').read_text()
        click = java_block(code, 'if (button == 0 && mx >= ppiX && mx <= ppiX + ppiSize && my >= ppiY && my <= ppiY + ppiSize')
        station = STATION.replace('__CLICK__', click).replace('__AZEL__',
                java_block(code, 'private void drawAzEl').replace('private void', 'void',1)).replace('__FIND__',
                java_block(code,'private AirborneRadarTarget findTarget')).replace('__ORIGIN__',
                java_block(code,'private Vec3 pictureOrigin') if 'private Vec3 pictureOrigin' in code else '')
        blit = (source / PKG / 'client/display/GuiPpiBlit.java').read_text()
        station = station.replace('__CHOOSE_CANVAS__', java_block(blit,'private static int chooseCanvas'))
        station = station.replace('__GUI_ORIGIN__', java_block(blit,'public static int[] airborneOrigin'))
        compile_probe(work, paths, {
            'HudRenderProbe': HARNESS.replace('__LANG_SETUP__','').replace('System.currentTimeMillis()', 'probe.Clock.millis()'),
            'StationFixture': station.replace('System.currentTimeMillis()', 'probe.Clock.millis()'),
            'CloseScopeProbe': PROBE,
        })
        print(run(['java','-cp',str(work/'classes'),'com.yourname.radaraddon.client.hmd.CloseScopeProbe']).stdout.strip())


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=ROOT)
    execute(parser.parse_args().root)
