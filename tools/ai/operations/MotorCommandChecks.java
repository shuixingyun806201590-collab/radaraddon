package com.yourname.radaraddon.campaign.soldier;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraftforge.event.RegisterCommandsEvent;

public class MotorCommandChecks {
    public static void main(String[] args) {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        SoldierCommands.register(new RegisterCommandsEvent(dispatcher, Commands.CommandSelection.ALL, null));
        for (String path : new String[]{"campaign siege motorized","campaign siege motorized status",
                "campaign siege motorized clear","campaign siege soldiers","campaign squad spawn"}) {
            var node = dispatcher.findNode(java.util.List.of(path.split(" ")));
            if (node==null || node.getCommand()==null) throw new AssertionError(path);
            System.out.println("PASS "+path);
        }
    }
}
