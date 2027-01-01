package com.yourname.radaraddon.client;

import org.junit.Test;
import static org.junit.Assert.*;

public class EjectionInputTest {
    @Test public void separationDoesNotReuseHeldJump(){
        var input=new EjectionInput();
        input.sync(17,true);
        assertTrue(input.ready());
        for(int i=0;i<20;i++)assertEquals(0,input.poll(true,true,true));
        assertEquals(0,input.poll(false,true,true));
        assertEquals(17,input.poll(true,true,true));
        assertEquals(0,input.poll(true,true,true));
        input.sync(0,false);
        assertFalse(input.ready());
        assertEquals(0,input.poll(true,true,true));
    }

    @Test public void aPressBeforeDescentOrInsideGuiCannotCarryOver(){
        var input=new EjectionInput();
        input.sync(23,false);
        assertEquals(0,input.poll(true,true,false));
        assertEquals(0,input.poll(true,true,true));
        assertEquals(0,input.poll(false,false,true));
        assertEquals(0,input.poll(true,false,true));
        assertEquals(0,input.poll(true,true,true));
        assertEquals(0,input.poll(false,true,true));
        assertEquals(23,input.poll(true,true,true));
    }

    @Test public void firstFreshPressAndExplicitRetryUseCurrentSeat(){
        var input=new EjectionInput();
        input.sync(40,false);
        assertEquals(40,input.poll(true,true,true));
        assertEquals(0,input.poll(false,true,true));
        assertEquals(40,input.poll(true,true,true));
        input.sync(41,false);
        assertEquals(41,input.poll(true,true,true));
    }
}
