package com.iruixos.reapwright.landscaping;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.Test;

public class DelayedRewardTest {
    @Test public void rechecksCurrentAuthorityBeforeRecordingAnAward() {
        var player = mock(Player.class);
        var world = mock(World.class);
        when(player.getWorld()).thenReturn(world);
        when(player.isOnline()).thenReturn(true);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.hasPermission("reapwright.landscaping")).thenReturn(true, false);
        assertTrue(Landscaping.stillEligible(player, world));
        assertFalse(Landscaping.stillEligible(player, world));
        when(player.hasPermission("reapwright.landscaping")).thenReturn(true);
        assertFalse(Landscaping.stillEligible(player, mock(World.class)));
        when(player.getGameMode()).thenReturn(GameMode.CREATIVE);
        assertFalse(Landscaping.stillEligible(player, world));
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.isOnline()).thenReturn(false);
        assertFalse(Landscaping.stillEligible(player, world));
    }
}
