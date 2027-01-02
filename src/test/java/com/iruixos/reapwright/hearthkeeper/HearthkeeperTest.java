package com.iruixos.reapwright.hearthkeeper;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class HearthkeeperTest {
    private final HearthRecipe stew = new HearthRecipe("Harvest Stew",
            Map.of(Material.CARROT, 2, Material.POTATO, 1), 2, 2, Material.BEETROOT_SOUP);

    @Test public void countsMixedContributionsInAnyOrderAndRejectsExcess() {
        var inputs = List.of(Material.CARROT, Material.POTATO, Material.CARROT);
        assertEquals(stew.ingredients(), HearthRecipe.counts(inputs));
        assertEquals(stew.ingredients(), HearthRecipe.counts(inputs.reversed()));
        assertTrue(stew.fits(HearthRecipe.counts(inputs.subList(1, 3))));
        assertFalse(stew.fits(Map.of(Material.CARROT, 3)));
        assertFalse(stew.fits(Map.of(Material.RED_MUSHROOM, 1)));
    }

    @Test public void inspectionListsOnlyWhatIsStillNeeded() {
        assertEquals(Map.of(Material.POTATO, 1), stew.missing(Map.of(Material.CARROT, 2)));
        assertTrue(stew.missing(stew.ingredients()).isEmpty());
    }

    @Test public void pendingIngredientsAreAnIndependentSnapshot() {
        var inputs = new ArrayList<>(List.of(Material.CARROT));
        var pot = new CookingPot.Ingredients(inputs);
        inputs.add(Material.POTATO);
        assertEquals(List.of(Material.CARROT), pot.items());
    }

    @Test public void cookingRetainsOriginalOutputAndLastServingEmptiesThePot() {
        var cooking = CookingPot.Batch.start(stew);
        assertThrows(IllegalStateException.class, cooking::serve);
        assertFalse(cooking.simmer().ready());
        var ready = cooking.simmer().simmer();
        assertTrue(ready.ready());
        var last = (CookingPot.Batch) ready.serve();
        assertEquals("Harvest Stew", last.name());
        assertEquals(Material.BEETROOT_SOUP, last.bowlItem());
        assertEquals(1, last.servings());
        assertNull(last.serve());
    }

    @Test public void invalidSavedMealsCannotGrantItemsOrInfiniteServings() {
        assertThrows(IllegalArgumentException.class, () -> new CookingPot.Batch("bad", Material.GOLD_BLOCK, 0, 1));
        for (int count : new int[]{-1, 0, 65, Integer.MAX_VALUE})
            assertThrows(IllegalArgumentException.class,
                    () -> new CookingPot.Batch("bad", Material.BEETROOT_SOUP, 0, count));
        assertThrows(IllegalArgumentException.class,
                () -> new CookingPot.Ingredients(java.util.Collections.nCopies(65, Material.CARROT)));
        assertThrows(IllegalArgumentException.class,
                () -> new CookingPot.Batch("bad", Material.BEETROOT_SOUP, -1, 1));
    }

    @Test public void requestsAccessForEachBlockAndRejectsDisabledGuard() {
        var plugin = mock(org.bukkit.plugin.java.JavaPlugin.class);
        when(plugin.namespace()).thenReturn("reapwright");
        var plugins = mock(org.bukkit.plugin.PluginManager.class);
        var server = mock(org.bukkit.Server.class);
        when(server.getPluginManager()).thenReturn(plugins);
        when(plugin.getServer()).thenReturn(server);
        var player = mock(org.bukkit.entity.Player.class);
        var pot = mock(org.bukkit.block.Block.class);
        var fire = mock(org.bukkit.block.Block.class);
        var world = mock(org.bukkit.World.class);
        var border = mock(org.bukkit.WorldBorder.class);
        when(world.getWorldBorder()).thenReturn(border);
        when(border.isInside(any())).thenReturn(true);
        when(pot.getLocation()).thenReturn(new org.bukkit.Location(world, 4, 65, 2));
        when(fire.getLocation()).thenReturn(new org.bukkit.Location(world, 4, 64, 2));
        var kitchen = new Hearthkeeper(plugin);
        try (var bukkit = mockStatic(org.bukkit.Bukkit.class); var access = mockStatic(HearthRegion.class)) {
            bukkit.when(org.bukkit.Bukkit::getPluginManager).thenReturn(plugins);
            assertTrue(kitchen.mayUse(player, pot));
            var guard = mock(org.bukkit.plugin.Plugin.class);
            when(plugins.getPlugin("WorldGuard")).thenReturn(guard);
            assertFalse(kitchen.mayUse(player, pot));
            when(guard.isEnabled()).thenReturn(true);
            access.when(() -> HearthRegion.mayUse(player, pot)).thenReturn(true);
            assertTrue(kitchen.mayUse(player, pot));
            assertFalse(kitchen.mayUse(player, fire));
            when(plugins.getPlugin("LWC")).thenReturn(mock(org.bukkit.plugin.Plugin.class));
            assertFalse(kitchen.mayUse(player, pot));
        }
    }

    @Test public void malformedRecipeListsAreRejectedBeforeTheyCanReplaceCurrentSettings() {
        var config = new YamlConfiguration();
        assertThrows(IllegalArgumentException.class, () -> HearthRecipe.load(config));
        config.set("recipes.bad", "invalid");
        assertThrows(IllegalArgumentException.class, () -> HearthRecipe.load(config));
        config.set("recipes.bad", null);
        config.set("recipes.bad.name", "Missing bowl");
        assertThrows(IllegalArgumentException.class, () -> HearthRecipe.load(config));
    }

    @Test public void chunkPositionsRoundTripBelowAndAboveSeaLevel() {
        Chunk chunk = mock(Chunk.class);
        for (int y : List.of(-64, -1, 0, 319)) {
            int position = (y << 8) | (13 << 4) | 8;
            PotStorage.fireAt(chunk, position);
            verify(chunk).getBlock(8, y, 13);
        }
    }
}
