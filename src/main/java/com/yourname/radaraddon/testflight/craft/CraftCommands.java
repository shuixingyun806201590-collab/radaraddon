package com.yourname.radaraddon.testflight.craft;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
public final class CraftCommands {
    public static LiteralArgumentBuilder<CommandSourceStack> tree(){
        return Commands.literal("craft").requires(s->s.hasPermission(2))
            .executes(c->say(c.getSource(),"控制学：craft mouse [目标m/s]；craft manual；craft speed <m/s>；craft status；craft off。手动模式不能悬停。"))
            .then(Commands.literal("mouse").executes(c->start(c.getSource(),false,null))
                .then(Commands.argument("speed",DoubleArgumentType.doubleArg(1,1000)).executes(c->start(c.getSource(),false,DoubleArgumentType.getDouble(c,"speed")))))
            .then(Commands.literal("manual").executes(c->start(c.getSource(),true,null)))
            .then(Commands.literal("speed").then(Commands.argument("speed",DoubleArgumentType.doubleArg(1,1000)).executes(c->{var p=c.getSource().getPlayerOrException();String error=CraftSessions.speed(p,DoubleArgumentType.getDouble(c,"speed"));if(error!=null){c.getSource().sendFailure(Component.literal(error));return 0;}return say(c.getSource(),CraftSessions.status(p));})))
            .then(Commands.literal("status").executes(c->say(c.getSource(),CraftSessions.status(c.getSource().getPlayerOrException()))))
            .then(Commands.literal("off").executes(c->{CraftSessions.stop(c.getSource().getPlayerOrException());return say(c.getSource(),"已交还飞机原有控制学飞控。");}));
    }
    private static int start(CommandSourceStack s,boolean manual,Double speed)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
        var p=s.getPlayerOrException();
        String error=speed==null?CraftSessions.enableDefault(p,manual):CraftSessions.enable(p,manual,speed);
        if(error!=null){s.sendFailure(Component.literal(error));return 0;}
        return say(s,"已接入控制学飞控："+(manual?"键盘手动":"鼠标辅助")+"。方向键俯仰/滚转，W/S抬头低头、A/D滚转、Q/E方向舵、滚轮调速、右Ctrl切换油门、Home管理，H一键回平，右Alt切换模式；均可在按键设置调整。off交还原控制器。");
    }
    private static int say(CommandSourceStack s,String text){s.sendSuccess(()->Component.literal(text),false);return 1;}
}
