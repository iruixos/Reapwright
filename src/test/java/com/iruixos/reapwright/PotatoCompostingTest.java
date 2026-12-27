package com.iruixos.reapwright;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Levelled;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import static org.mockito.Mockito.*;

public class PotatoCompostingTest {
    private final Plugin plugin = mock(Plugin.class);
    private final PotatoComposting compost = new PotatoComposting(plugin);
    private final InventoryMoveItemEvent transfer = mock(InventoryMoveItemEvent.class);
    private final Inventory source = mock(Inventory.class);
    private final Inventory dest = mock(Inventory.class);
    private final Levelled level = mock(Levelled.class);
    private final BukkitScheduler scheduler = mock(BukkitScheduler.class);

    @Before public void setup() {
        compost.configure(new YamlConfiguration());
        when(transfer.getDestination()).thenReturn(dest);
    }

    @Test public void disabledModuleSkipsStackAndLocationReads() {
        var config = new YamlConfiguration();
        config.set("poisonous-potatoes.composting.enabled", false);
        compost.configure(config);
        compost.onHopper(transfer);
        verify(transfer, never()).getItem();
        verify(dest, never()).getLocation();
        verify(transfer, never()).setCancelled(true);
    }

    @Test public void explicitItemOrBlockDenialPreventsComposting() {
        for (boolean denyItem : new boolean[]{true, false}) {
            var click = mock(PlayerInteractEvent.class);
            when(click.getAction()).thenReturn(Action.RIGHT_CLICK_BLOCK);
            when(click.getHand()).thenReturn(EquipmentSlot.HAND);
            when(click.useInteractedBlock()).thenReturn(denyItem ? Event.Result.ALLOW : Event.Result.DENY);
            when(click.useItemInHand()).thenReturn(denyItem ? Event.Result.DENY : Event.Result.ALLOW);
            compost.onCompost(click);
            verify(click, never()).getPlayer();
            verify(click, never()).setCancelled(true);
        }
    }

    private Runnable pending() {
        Server server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        var location = mock(Location.class);
        var block = mock(Block.class);
        var world = mock(World.class);
        when(dest.getLocation()).thenReturn(location);
        when(location.isWorldLoaded()).thenReturn(true);
        when(location.getBlock()).thenReturn(block);
        when(block.getWorld()).thenReturn(world);
        when(world.isChunkLoaded(0,0)).thenReturn(true);
        when(block.getType()).thenReturn(Material.COMPOSTER);
        when(block.getBlockData()).thenReturn(level);
        var moving = mock(ItemStack.class);
        var expected = mock(ItemStack.class);
        when(transfer.getSource()).thenReturn(source);
        when(transfer.getItem()).thenReturn(moving);
        when(moving.getType()).thenReturn(Material.POISONOUS_POTATO);
        when(moving.asOne()).thenReturn(expected);
        when(source.getSize()).thenReturn(1);
        when(source.getItem(0)).thenReturn(moving);
        when(moving.isSimilar(moving)).thenReturn(true);
        when(expected.isSimilar(moving)).thenReturn(true);
        compost.queueTransfer(transfer);
        verify(transfer).setCancelled(true);
        when(transfer.isCancelled()).thenReturn(true);
        var task = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).runTask(eq(plugin), task.capture());
        return task.getValue();
    }

    @Test public void replacingSourceWithNamedPotatoDoesNotSpendIt() {
        var task = pending();
        ItemStack named = mock(ItemStack.class);
        when(named.getType()).thenReturn(Material.POISONOUS_POTATO);
        when(named.getAmount()).thenReturn(1);
        when(source.getItem(0)).thenReturn(named);
        task.run();
        verify(source, never()).setItem(anyInt(), any());
        verify(level, never()).setLevel(anyInt());
    }

    @Test public void alreadyRipeningComposterRejectsDelayedTransfer() {
        var task = pending();
        when(level.getLevel()).thenReturn(7);
        task.run();
        verify(source, never()).setItem(anyInt(), any());
        verify(level, never()).setLevel(anyInt());
    }

    @Test public void disablingCompostingCancelsPendingTransfer() {
        var task = pending();
        var config = new YamlConfiguration();
        config.set("poisonous-potatoes.composting.enabled", false);
        compost.configure(config);
        task.run();
        verify(source, never()).setItem(anyInt(), any());
    }
}
