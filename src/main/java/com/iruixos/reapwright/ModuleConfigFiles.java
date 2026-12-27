package com.iruixos.reapwright;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Reads and validates Reapwright configuration before a module applies it. */
public final class ModuleConfigFiles {
    private ModuleConfigFiles() {}

    static YamlConfiguration readMain(Path file) throws IOException, InvalidConfigurationException {
        YamlConfiguration main = new YamlConfiguration();
        main.options().parseComments(true);
        main.load(file.toFile());
        for (String key : java.util.List.of("allowed-tools", "enabled-crops")) {
            if (main.isSet(key) && !main.isList(key)) throw new IOException(key + " must be a list");
        }
        if (main.isSet("harvest-area-size") && !main.isInt("harvest-area-size")) {
            throw new IOException("harvest-area-size must be an integer");
        }
        String chance = "poisonous-potatoes.composting.chance";
        if (main.isSet(chance) && !Double.isFinite(main.getDouble(chance, Double.NaN))) {
            throw new IOException(chance + " must be a finite number");
        }
        for (String key : java.util.List.of("harvest-effects", "poisonous-potatoes",
                "poisonous-potatoes.composting", "poisonous-potatoes.brewing")) {
            if (main.isSet(key) && !main.isConfigurationSection(key)) throw new IOException(key + " must be a mapping");
        }
        checkBooleans(main, "poisonous-potatoes.composting.enabled", "poisonous-potatoes.brewing.enabled",
                "use-inventory-for-replanting", "consume-durability", "insert-drops-into-inventory",
                "fortune-boost-produce", "harvest-effects.particles", "harvest-effects.sound");
        return main;
    }

    public static void checkBooleans(ConfigurationSection config, String... keys) throws IOException {
        for (String key : keys) {
            if (config.isSet(key) && !config.isBoolean(key)) throw new IOException(key + " must be true or false");
        }
    }

    public static boolean useExisting(JavaPlugin plugin, File file, String... legacyNames) throws IOException {
        Path target = file.toPath();
        if (Files.exists(target)) {
            if (!Files.isRegularFile(target)) throw new IOException("Expected a file at " + target);
            return true;
        }
        for (String name : legacyNames) {
            Path previous = target.resolveSibling(name);
            if (Files.notExists(previous)) continue;
            if (!Files.isRegularFile(previous)) throw new IOException("Expected a file at " + previous);
            ConfigVersionComments.copyAsNew(previous, target, plugin.getPluginMeta().getVersion());
            plugin.getLogger().info("Copied " + name + " to " + file.getName() + ". The original was kept as a backup.");
            return true;
        }
        return false;
    }
}
