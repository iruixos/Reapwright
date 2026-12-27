package com.iruixos.reapwright.landscaping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.*;

public class LandscapeStockTest {
    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(Map<String, Object> map, String key) {
        assertTrue("Missing section " + key, map.get(key) instanceof Map);
        return (Map<String, Object>) map.get(key);
    }

    private Map<String, Object> stock() throws IOException {
        try (var stream = getClass().getResourceAsStream("/config-landscaping.yml")) {
            assertNotNull(stream);
            return LandscapeConfig.yaml(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private void rate(Map<String, Object> entry, double percent, String group) {
        assertEquals(percent, ((Number) entry.get("chance")).doubleValue(), 1e-14);
        assertEquals(group, entry.get("biome-group"));
    }

    @Test
    public void desertSherdsAndOceanTreasuresKeepTheirSeparateRolls() throws IOException {
        var stock = stock();
        var tables = section(section(stock, "drops"), "overworld");
        var sand = section(tables, "SAND");
        var gravel = section(tables, "GRAVEL");
        for (String sherd : List.of("archer", "miner")) {
            var row = section(sand, sherd + "-sherd");
            rate(row, .1, "desert");
            assertEquals(sherd.toUpperCase(java.util.Locale.ROOT) + "_POTTERY_SHERD", row.get("item"));
            assertFalse(row.containsKey("pool"));
        }
        rate(section(gravel, "angler-sherd"), .2, "river");
        rate(section(sand, "heart-of-the-sea"), .002, "coastal");
        assertFalse(gravel.containsKey("heart-of-the-sea"));
        for (var block : List.of(sand, gravel)) {
            var trident = section(block, "trident");
            rate(trident, .001, "coastal");
            assertEquals(20, trident.get("enchant-chance"));
        }
        assertEquals(Map.of("COPPER_NAUTILUS_ARMOR", 60, "IRON_NAUTILUS_ARMOR", 25,
                        "GOLDEN_NAUTILUS_ARMOR", 12, "DIAMOND_NAUTILUS_ARMOR", 3),
                section(section(stock, "reward-pools"), "nautilus-armor"));
        rate(section(sand, "nautilus-armor"), .008, "shore");
    }

    @Test
    public void stockBottlesHaveTheSpecifiedFormsRatesAndBiomes() throws IOException {
        var tables = section(section(stock(), "drops"), "overworld");
        bottle(tables, "SAND", "empty-bottle", "GLASS_BOTTLE", null, .4, "shore");
        bottle(tables, "GRAVEL", "empty-bottle", "GLASS_BOTTLE", null, .4, "river");
        bottle(tables, "SAND", "water-bottle", "POTION", "water", .2, "desert");
        bottle(tables, "COARSE_DIRT", "water-bottle", "POTION", "water", .2, "savanna");
        bottle(tables, "GRAVEL", "water-breathing", "POTION", "water_breathing", .04, "ocean");
        bottle(tables, "GRAVEL", "night-vision", "POTION", "night_vision", .04, "dripstone");
        bottle(tables, "MUD", "splash-weakness", "SPLASH_POTION", "weakness", .02, "swamp");
    }

    private void bottle(Map<String, Object> tables, String block, String name, String material,
            String potion, double chance, String group) {
        var row = section(section(tables, block), name);
        rate(row, chance, group);
        assertEquals(material, row.get("item"));
        assertEquals(potion, row.get("potion-type"));
        assertEquals(potion == null ? null : "potion", row.get("variant"));
        assertEquals(1, row.get("min"));
        assertEquals(1, row.get("max"));
    }

    @Test
    public void stockTrimsCoverEachBiomeOnceAndAllStockRewardsScale() throws IOException {
        var stock = stock();
        assertEquals(Boolean.FALSE, stock.get("enabled"));
        var groups = section(stock, "biome-groups");
        var biomes = new java.util.HashSet<String>();
        for (Object members : groups.values())
            for (Object biome : (List<?>) members) biomes.add((String) biome);
        biomes.add("custom:unlisted");
        var tables = section(section(stock, "drops"), "overworld");
        for (String block : tables.keySet()) {
            var entries = section(tables, block);
            var counts = new java.util.HashMap<String, Integer>();
            for (String name : entries.keySet()) {
                var entry = section(entries, name);
                assertNotEquals(block + "/" + name, Boolean.FALSE, entry.get("fortune-scaled"));
                if (!String.valueOf(entry.get("item")).endsWith("_ARMOR_TRIM_SMITHING_TEMPLATE")) continue;
                assertEquals(.001, ((Number) entry.get("chance")).doubleValue(), 0);
                var allowed = entry.get("biome-group");
                var excluded = (List<?>) entry.getOrDefault("exclude-biome-groups", List.of());
                for (String biome : biomes) {
                    if (allowed != null && !((List<?>) groups.get(allowed)).contains(biome)) continue;
                    if (excluded.stream().anyMatch(group -> ((List<?>) groups.get(group)).contains(biome))) continue;
                    counts.merge(biome, 1, Integer::sum);
                }
            }
            for (String biome : biomes) assertEquals(block + "/" + biome, Integer.valueOf(1), counts.get(biome));
        }
    }
}
