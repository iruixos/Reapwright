package com.iruixos.reapwright.landscaping;

import net.coreprotect.CoreProtect;
import net.coreprotect.CoreProtectAPI;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;
import java.util.*;

/**
 * Only loaded if CoreProtect is present. The final bounded read verifies the paged view before it can certify
 * terrain.
 */
final class LandscapeCoreProtect implements LandHistory.Reader {
    private static final int PAGE = 512, LIMIT = 8192;
    private final CoreProtectAPI api;
    private LandscapeCoreProtect(CoreProtectAPI api) {
        this.api = api;
    }
    static LandHistory.Reader connect(Plugin plugin) {
        if (!(plugin instanceof CoreProtect cp))
            return null;
        var api = cp.getAPI();
        return api != null && api.isEnabled() && api.APIVersion() >= 13 ? new LandscapeCoreProtect(api) : null;
    }
    static boolean loggingCovers(Plugin cp, String world) {
        var base = cp.getDataFolder().toPath();
        var worldFile = base.resolve(world + ".yml").normalize();
        if (!base.equals(worldFile.getParent()))
            return false;
        try {
            var global = new org.bukkit.configuration.file.YamlConfiguration();
            global.load(base.resolve("config.yml").toFile());
            var local = new org.bukkit.configuration.file.YamlConfiguration();
            if (java.nio.file.Files.exists(worldFile))
                local.load(worldFile.toFile());
            for (String setting : List.of("block-place", "block-break", "natural-break", "block-movement",
                         "pistons", "dispensers", "explosions", "entity-change", "tree-growth", "worldedit",
                         "buckets", "water-flow", "lava-flow"))
                if (!local.getBoolean(setting, global.getBoolean(setting, false)))
                    return false;
            return true;
        } catch (Exception e) {
            return false;
        }
    }
    public List<LandHistory.Row> read(Location center, String world) {
        List<LandHistory.Row> out = new ArrayList<>();
        for (int offset = 0; offset <= LIMIT; offset += PAGE) {
            var page = readPage(center, world, offset, PAGE);
            if (page == null || out.size() + page.size() > LIMIT)
                return null;
            out.addAll(page);
            if (page.size() < PAGE) {
                if (offset == 0 || out.equals(readPage(center, world, 0, LIMIT + 1)))
                    return out;
                return null;
            }
        }
        return null;
    }
    private List<LandHistory.Row> readPage(Location center, String world, int offset, int limit) {
        var raw = api.performPartialLookup(Integer.MAX_VALUE, null, null, null, null,
                new ArrayList<>(List.of(0, 1)), 16, center, offset, limit);
        if (raw == null || raw.size() > limit)
            return null;
        var rows = new ArrayList<LandHistory.Row>(raw.size());
        for (var line : raw) {
            var e = api.parseResult(line);
            if (e == null || !world.equals(e.worldName()) || e.getActionId() != 0 && e.getActionId() != 1)
                return null;
            var material = e.getType();
            rows.add(new LandHistory.Row(e.getX(), e.getY(), e.getZ(), e.getActionId(), e.getPlayer(),
                    e.isRolledBack(), e.getTimestamp(), material == null ? "" : material.name()));
        }
        return rows;
    }
}
