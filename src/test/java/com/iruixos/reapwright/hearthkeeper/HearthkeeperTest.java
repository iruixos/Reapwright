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
