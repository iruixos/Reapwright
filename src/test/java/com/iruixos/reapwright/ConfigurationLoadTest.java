package com.iruixos.reapwright;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.Assert.*;

public class ConfigurationLoadTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private Path file(String name) {
        return folder.getRoot().toPath().resolve(name);
    }

    private YamlConfiguration migrate() throws Exception {
        var defaults = new YamlConfiguration();
        defaults.loadFromString("""
                tree-feller:
                  enabled: false
                  auto-replant: true
                  sapling-drops:
                    rates: {OAK: 5, BIRCH: 5}
                  bonus-loot:
                    trees: {OAK: {}, BIRCH: {}}
                """);
        var main = ModuleConfigFiles.readMain(file("config.yml"));
        return TreeFellerConfigFiles.load(folder.getRoot().toPath(), main, defaults, "test", Logger.getAnonymousLogger());
    }

    @Test public void migratingKeepsCustomLootTablesAndBacksUpOriginalOnce() throws Exception {
        Path main = file("config.yml");
        String legacy = """
                # User settings
                harvest-area-size: 3
                tree-feller:
                  enabled: true
                  sapling-drops:
                    rates: {OAK: 1.5}
                  bonus-loot:
                    trees: {OAK: {}}
                    eligible-tools: {diamond-fortune-3: false}
                """;
        Files.writeString(main, legacy);
        var config = migrate();
        assertTrue(config.getBoolean("tree-feller.enabled"));
        assertTrue(config.getBoolean("tree-feller.auto-replant"));
        assertFalse(config.getBoolean("tree-feller.bonus-loot.eligible-tools.diamond", true));
        assertEquals(1.5, config.getDouble("tree-feller.sapling-drops.rates.OAK"), 0);
        assertFalse(config.isSet("tree-feller.sapling-drops.rates.BIRCH"));
        assertFalse(config.isSet("tree-feller.bonus-loot.trees.BIRCH"));
        assertEquals(3, ModuleConfigFiles.readMain(main).getInt("harvest-area-size"));
        assertFalse(ModuleConfigFiles.readMain(main).isSet("tree-feller"));
        String written = Files.readString(file("config-treefeller.yml"));
        migrate();
        assertEquals(written, Files.readString(file("config-treefeller.yml")));
        assertEquals(legacy, Files.readString(file("config.yml.before-treefeller-migration.bak")));
    }

    @Test public void invalidModuleCannotEraseLegacyValuesOrTriggerMigration() throws Exception {
        String legacy = "tree-feller: {enabled: true}\n";
        String broken = "tree-feller: {enabled: maybe}\n";
        Files.writeString(file("config.yml"), legacy);
        Files.writeString(file("config-treefeller.yml"), broken);
        assertThrows(IOException.class, this::migrate);
        assertEquals(legacy, Files.readString(file("config.yml")));
        assertEquals(broken, Files.readString(file("config-treefeller.yml")));
        assertTrue(Files.notExists(file("config.yml.before-treefeller-migration.bak")));
    }

    @Test public void rejectMalformedYamlAndMistypedCoreSettingsBeforeAnyWrite() throws Exception {
        Path main = file("config.yml");
        Files.writeString(main, "bad: [\n");
        assertThrows(InvalidConfigurationException.class, this::migrate);
        for (String broken : new String[]{"allowed-tools: DIAMOND_HOE", "harvest-area-size: many",
                "consume-durability: broken", "poisonous-potatoes: {composting: {chance: .NaN}}",
                "poisonous-potatoes: {brewing: no-map}", "tree-feller: {enabled: sometimes}"}) {
            Files.writeString(main, broken);
            assertThrows(broken, IOException.class, this::migrate);
            assertEquals(broken, Files.readString(main));
            assertTrue(Files.notExists(file("config-treefeller.yml")));
        }
    }
}
