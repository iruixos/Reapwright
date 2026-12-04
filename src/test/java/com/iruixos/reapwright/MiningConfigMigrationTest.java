package com.iruixos.reapwright;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.Assert.*;

public class MiningConfigMigrationTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private YamlConfiguration load(String yaml) throws Exception {
        var config = new YamlConfiguration();
        config.options().pathSeparator('/');
        config.loadFromString(yaml);
        return config;
    }

    @Test public void ordinaryMigrationKeepsExistingCustomTablesAndComments() throws Exception {
        Path file = folder.newFile("config-mining.yml").toPath();
        String custom = "# My hand-tuned table\r\nworld-drops:\r\n  survival.1:\r\n    STONE: {}\r\nenabled: true\r\n";
        Files.writeString(file, custom);
        var config = load(custom);
        ConfigVersionComments.addSection(config, "origin-tracking", Map.of("mode","audit"), file, "test");
        String merged = Files.readString(file);
        assertTrue(merged.contains(custom));
        assertTrue(config.isConfigurationSection("world-drops/survival.1/STONE"));
        assertEquals("audit", load(merged).getString("origin-tracking/mode"));
        assertTrue(load(merged).getBoolean("enabled"));
    }

    @Test public void flowStyleRootRetainsValuesAndDottedWorldName() throws Exception {
        Path file = folder.newFile("config-mining.yml").toPath();
        String original = "{enabled: false, world-drops: {survival.1: {STONE: {}}}}";
        Files.writeString(file, original);
        var config = load(original);
        ConfigVersionComments.addSection(config, "origin-tracking", Map.of("mode","audit"), file, "test");
        var migrated = load(Files.readString(file));
        assertFalse(migrated.getBoolean("enabled",true));
        assertTrue(migrated.isConfigurationSection("world-drops/survival.1/STONE"));
        assertEquals("audit", migrated.getString("origin-tracking/mode"));
    }
}
