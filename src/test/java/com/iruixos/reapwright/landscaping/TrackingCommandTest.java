package com.iruixos.reapwright.landscaping;

import org.junit.Test;
import static org.junit.Assert.*;

public class TrackingCommandTest {
    @Test public void commandDetectionHandlesNamespacesNestedExecutionAndEmptyTails() {
        assertTrue(LandOrigins.disruptive("  /Minecraft:FiLl 1 2 3 4 5 6 air"));
        assertTrue(LandOrigins.disruptive("/execute at @p run minecraft:execute as @s run minecraft:setblock ~ ~ ~ dirt"));
        assertTrue(LandOrigins.disruptive("coreprotect:co rollback u:someone"));
        assertTrue(LandOrigins.disruptive("execute as @a run coreprotect:co purge t:5d"));
        assertFalse(LandOrigins.disruptive("execute if block ~ ~ ~ air run say fill"));
        assertFalse(LandOrigins.disruptive("execute run"));
        assertFalse(LandOrigins.disruptive("coreprotect:co lookup"));
        assertFalse(LandOrigins.disruptive("tell someone execute as @s run setblock"));
        assertFalse(LandOrigins.disruptive("/"));
    }

    @Test public void deeplyNestedExecutionKeepsAConstantCallStack() {
        assertTrue(LandOrigins.disruptive("execute run ".repeat(1500) + "fill ~ ~ ~ ~ ~ ~ stone"));
    }
}
