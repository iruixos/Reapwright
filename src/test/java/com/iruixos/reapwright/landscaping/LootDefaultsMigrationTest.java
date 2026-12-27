package com.iruixos.reapwright.landscaping;

import org.junit.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class LootDefaultsMigrationTest {
    private static String resource(String name) throws IOException {
        try (var in = LootDefaultsMigrationTest.class.getResourceAsStream("/" + name)) {
            assertNotNull(in);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String migrate(String source) throws IOException {
        String bundled = resource(LandscapeConfig.FILE);
        var defaults = LandscapeConfig.yaml(bundled);
        String renamed = LootDefaultsMigration.renameFortuneMultipliers(source);
        var values = LandscapeConfig.yaml(renamed);
        boolean firstReview = !values.containsKey(LootDefaultsMigration.REVISION);
        boolean upgraded = LootDefaultsMigration.replaceStock(values, defaults,
                LandscapeConfig.yaml(resource(LootDefaultsMigration.REFERENCE)));
        boolean changed = LandscapeConfig.merge(values, defaults, "");
        return changed || upgraded || !renamed.equals(source)
                ? LootDefaultsMigration.render(renamed, bundled, values, firstReview, upgraded, "dev.5") : source;
    }

    private static String legacyConfig() throws IOException {
        String bundled = resource(LandscapeConfig.FILE);
        String settings = bundled.substring(0, bundled.indexOf("biome-groups:\n"))
                .replace("stock-loot-revision: 4\n", "").replace("fortune-chance-multipliers:", "fortune-quantity-multipliers:")
                .replace("enabled: false", "enabled: true")
                .replace("mode: enforce", "mode: audit").replace("    verified-worlds: []", "    verified-worlds: [Farm]");
        return settings + resource(LootDefaultsMigration.REFERENCE)
                + bundled.substring(bundled.indexOf("journal:\n")).replace("crafting-enabled: true", "crafting-enabled: false");
    }

    @Test
    public void stockUpgradeKeepsActiveSettingsAndReadableTablesAndRunsOnce() throws Exception {
        String original = legacyConfig() + "# operator comment 🏖\n";
        String migrated = migrate(original);
        var values = LandscapeConfig.yaml(migrated);
        var defaults = LandscapeConfig.yaml(resource(LandscapeConfig.FILE));
        assertEquals(4, values.get(LootDefaultsMigration.REVISION));
        assertFalse(values.containsKey("fortune-quantity-multipliers"));
        assertEquals(defaults.get("fortune-chance-multipliers"), values.get("fortune-chance-multipliers"));
        for (String key : List.of("drops", "biome-groups", "reward-pools", "world-drops"))
            assertEquals(defaults.get(key), values.get(key));
        for (String key : List.of("enabled", "origin", "journal"))
            assertEquals(LandscapeConfig.yaml(original).get(key), values.get(key));
        assertTrue(migrated.contains("# operator comment 🏖"));
        assertTrue(migrated.contains("<<: [*soil, *trims]"));
        assertEquals(migrated, migrate(migrated));
        String reverted = original.replace("fortune-quantity-multipliers:", "fortune-chance-multipliers:")
                + "stock-loot-revision: 4\n";
        assertEquals(reverted, migrate(reverted));
        assertEquals(resource(LandscapeConfig.FILE), migrate(resource(LandscapeConfig.FILE)));
    }

    @Test
    public void preservesAnyCustomizedLootSectionOrWorldOverride() throws Exception {
        String old = legacyConfig();
        for (String changed : List.of(
                old.replace("chance: 0.002", "chance: 0.02"),
                old.replace("minecraft:beach, minecraft:snowy_beach", "minecraft:snowy_beach"),
                old.replace("ANGLER_POTTERY_SHERD: 1", "ANGLER_POTTERY_SHERD: 2"),
                old.replace("world-drops: {}", "world-drops: {Farm: {}}"))) {
            var expected = LandscapeConfig.yaml(changed);
            expected.put(LootDefaultsMigration.REVISION, 4);
            expected.put("fortune-chance-multipliers", expected.remove("fortune-quantity-multipliers"));
            String migrated = migrate(changed);
            assertEquals(expected, LandscapeConfig.yaml(migrated));
            assertEquals(migrated, migrate(migrated));
        }
    }

    @Test
    public void preservesIntentionallyEmptyTablesAndKeepsComments() throws Exception {
        String customized = legacyConfig().replaceFirst("(?ms)^biome-groups:.*?^world-drops: \\{\\}",
                "biome-groups: {}\nreward-pools: {}\ndrops: {} # empty by design\nworld-drops: {}");
        String migrated = migrate(customized + "...\n");
        assertTrue(migrated.contains("drops: {} # empty by design"));
        assertTrue(migrated.endsWith("stock-loot-revision: 4\n...\n"));
        assertEquals(Map.of(), LandscapeConfig.yaml(migrated).get("drops"));
    }

    @Test
    public void handlesNonstandardOrderingMissingFieldsAndFlowRoot() throws Exception {
        var stock = LandscapeConfig.yaml(legacyConfig());
        var drops = stock.remove("drops");
        stock.put("drops", drops);
        stock.remove("bonus-loot");
        var migrated = LandscapeConfig.yaml(migrate(new Yaml().dump(stock)));
        var defaults = LandscapeConfig.yaml(resource(LandscapeConfig.FILE));
        assertEquals(defaults.get("drops"), migrated.get("drops"));
        assertEquals(defaults.get("bonus-loot"), migrated.get("bonus-loot"));

        stock.put("drops", Map.of());
        stock.put("bonus-loot", defaults.get("bonus-loot"));
        var options = new org.yaml.snakeyaml.DumperOptions();
        options.setDefaultFlowStyle(org.yaml.snakeyaml.DumperOptions.FlowStyle.FLOW);
        String source = "# flow root preserves this comment 🥕\n" + new Yaml(options).dump(stock);
        String flowResult = migrate(source);
        assertTrue(flowResult.startsWith("# flow root preserves this comment 🥕\n{"));
        assertEquals(Map.of(), LandscapeConfig.yaml(flowResult).get("drops"));
    }

    @Test
    public void preservesSharedCustomTablesWhenMergingAnotherMissingSetting() throws Exception {
        String original = resource(LandscapeConfig.FILE).replace("chance: 0.001,", "chance: 0.75,")
                .replace("    historical-reconciliation: true\n", "")
                .replace("world-drops: {}", "world-drops: {Farm: {}}");
        String migrated = migrate(original);
        var expected = LandscapeConfig.yaml(original);
        LandscapeConfig.merge(expected, LandscapeConfig.yaml(resource(LandscapeConfig.FILE)), "");
        assertEquals(expected, LandscapeConfig.yaml(migrated));
        assertEquals(migrated, migrate(migrated));
    }
}
