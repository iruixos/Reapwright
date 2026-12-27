package com.iruixos.reapwright.landscaping;

import io.papermc.paper.plugin.configuration.PluginMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.yaml.snakeyaml.Yaml;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

public class FortuneConfigUpgradeTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private JavaPlugin plugin;
    private Path path;
    private String legacy;

    @Before
    public void setUp() throws Exception {
        plugin = mock(JavaPlugin.class);
        var meta = mock(PluginMeta.class);
        when(meta.getVersion()).thenReturn("2.4.0-dev.5");
        when(plugin.getPluginMeta()).thenReturn(meta);
        when(plugin.getDataFolder()).thenReturn(folder.getRoot());
        when(plugin.getResource(anyString())).thenAnswer(call ->
                getClass().getResourceAsStream("/" + call.getArgument(0, String.class)));
        path = folder.getRoot().toPath().resolve(LandscapeConfig.FILE);
        try (var in = plugin.getResource(LandscapeConfig.FILE)) {
            var settings = LandscapeConfig.yaml(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            settings.remove("fortune-chance-multipliers");
            // Deliberately empty operator-owned tables make this a real server-free load.
            settings.put("drops", Map.of());
            settings.put("world-drops", Map.of("creative.2", Map.of()));
            settings.put("biome-groups", Map.of());
            settings.put("reward-pools", Map.of());
            settings.put("enabled-blocks", List.of());
            legacy = "# test file 🥕\n" + new Yaml().dump(settings)
                    + "staff-note: '# Fortune scales the quantity of a successful find. The chance stays the same.'\n"
                    + "'fortune-quantity-multipliers': # my custom rates\n  I: 1.25\n  II: 1.75\n  III: 3.5\n";
        }
    }

    private List<Path> backups() throws Exception {
        try (var files = Files.list(folder.getRoot().toPath())) {
            return files.filter(file -> file.toString().endsWith(".bak")).toList();
        }
    }

    @Test
    public void loadTransfersAllCustomMultipliersOnceAndSavesTheExactInput() throws Exception {
        Files.writeString(path, legacy);
        var config = LandscapeConfig.load(plugin);
        assertEquals(1.25, config.multiplier(1), 0);
        assertEquals(1.75, config.multiplier(2), 0);
        assertEquals(3.5, config.multiplier(3), 0);
        String result = Files.readString(path);
        assertEquals(legacy.replace("fortune-quantity-multipliers", "fortune-chance-multipliers"), result);
        assertEquals(1, backups().size());
        assertEquals(legacy, Files.readString(backups().getFirst()));
        assertEquals(3.5, LandscapeConfig.load(plugin).multiplier(3), 0);
        assertEquals(result, Files.readString(path));
        assertEquals(1, backups().size());
    }

    @Test
    public void explicitChanceSettingsWinWhenBothKeysArePresent() throws Exception {
        String both = legacy + "fortune-chance-multipliers: {I: 1.2, II: 1.4, III: 1.6}\n";
        Files.writeString(path, both);
        var config = LandscapeConfig.load(plugin);
        assertEquals(1.2, config.multiplier(1), 0);
        assertEquals(1.4, config.multiplier(2), 0);
        assertEquals(1.6, config.multiplier(3), 0);
        assertEquals(both, Files.readString(path));
        assertTrue(backups().isEmpty());
    }

    @Test
    public void inheritedLegacySettingsRetainTheirAnchorAndGainTheActiveChanceKey() throws Exception {
        String inherited = legacy.substring(0, legacy.indexOf("'fortune-quantity-multipliers':"))
                + "other-module-defaults: &original {fortune-quantity-multipliers: {I: 2, II: 3, III: 4}}\n"
                + "<<: *original\n";
        Files.writeString(path, inherited);
        var loaded = LandscapeConfig.load(plugin);
        assertEquals(4, loaded.multiplier(3), 0);
        var persisted = LandscapeConfig.yaml(Files.readString(path));
        assertEquals(Map.of("I", 2, "II", 3, "III", 4), persisted.get("fortune-chance-multipliers"));
        assertEquals(LandscapeConfig.yaml(inherited).get("other-module-defaults"), persisted.get("other-module-defaults"));
        assertEquals(inherited, Files.readString(backups().getFirst()));
    }

    @Test
    public void invalidMigratedTuningLeavesTheOperatorFileIntact() throws Exception {
        String invalid = legacy.replace("III: 3.5", "III: broken");
        Files.writeString(path, invalid);
        assertThrows(IllegalArgumentException.class, () -> LandscapeConfig.load(plugin));
        assertEquals(invalid, Files.readString(path));
        assertTrue(backups().isEmpty());
    }
}
