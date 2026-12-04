package com.iruixos.reapwright.treefeller;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.plugin.PluginManager;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class ToolWearTest {
    @Test public void ignoresUnbreakableAndRespectsCustomMaximum() {
        ItemStack axe = mock(ItemStack.class);
        Damageable meta = mock(Damageable.class);
        when(axe.getItemMeta()).thenReturn(meta);
        when(meta.hasMaxDamage()).thenReturn(true);
        when(meta.getMaxDamage()).thenReturn(40);
        when(meta.isUnbreakable()).thenReturn(true);
        assertEquals(40, ToolWear.maximum(axe));
        assertEquals(0, AxeWear.count(ToolWear.roll(axe,32),32));
    }

    @Test public void downstreamListenerCanCancelPreRolledAxeWear() {
        ItemStack axe = mock(ItemStack.class);
        Damageable meta = mock(Damageable.class);
        when(axe.getItemMeta()).thenReturn(meta);
        Player player = mock(Player.class);
        PluginManager manager = mock(PluginManager.class);
        doAnswer(invocation -> {
            PlayerItemDamageEvent event = invocation.getArgument(0);
            assertSame(axe, event.getItem());
            assertEquals(3, event.getDamage());
            event.setCancelled(true);
            return null;
        }).when(manager).callEvent(any(PlayerItemDamageEvent.class));
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(manager);
            ToolWear.apply(player, axe, 3, false);
        }
        verify(manager).callEvent(any(PlayerItemDamageEvent.class));
        verify(meta, never()).setDamage(anyInt());
    }
}
