package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.SiegeSightings;
import java.util.UUID;
import static com.yourname.radaraddon.campaign.siege.SiegeSightings.*;

public final class FilmCheck {
    public static void main(String[] args){
        UUID one=UUID.randomUUID(),two=UUID.randomUUID();
        assert !FilmMode.hidden(one);
        assert FilmMode.change(one,true);
        assert FilmMode.hidden(one) && !FilmMode.hidden(two);
        assert !FilmMode.change(one,true);
        assert FilmMode.change(two,true);
        assert FilmMode.change(one,false);
        assert !FilmMode.hidden(one) && FilmMode.hidden(two);
        FilmMode.stopped(null);
        assert !FilmMode.hidden(two);
        SiegeSightings.clear();
        for(int town=0;town<2;town++){
            report(town,PERSON,42,1,2,3,10,TANK);
            report(town,PERSON,43,1,2,3,10,TANK);
            report(town,HULL,42,1,2,3,10,SOLDIER);
            assert fresh(town,PERSON,42,10,40,0)>=0;
        }
        forgetPerson(42);
        for(int town=0;town<2;town++){
            assert fresh(town,PERSON,42,10,40,0)==-1;
            assert fresh(town,PERSON,43,10,40,0)>=0;
            assert fresh(town,HULL,42,10,40,0)>=0;
        }
        System.out.println("Film session, two users, two towns and same-id vehicle PASS");
        var command=FilmMode.commands().build();
        var target=command.getChild("player");
        assert command.getName().equals("film") && target.getCommand()!=null;
        for(String action:new String[]{"on","off","status"})assert target.getChild(action).getCommand()!=null;
        System.out.println("Brigadier film <player> [on|off|status] PASS");
    }
}
