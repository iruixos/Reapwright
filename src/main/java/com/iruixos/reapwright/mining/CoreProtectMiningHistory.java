package com.iruixos.reapwright.mining;

import net.coreprotect.CoreProtect;
import net.coreprotect.CoreProtectAPI;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

/** Loaded only when the optional CoreProtect plugin is installed. No direct database connection. */
final class CoreProtectMiningHistory implements MiningHistoryCache.Reader {
    private final CoreProtectAPI api;

    private CoreProtectMiningHistory(CoreProtectAPI api) {
        this.api = api;
    }

    static MiningHistoryCache.Reader connect(Plugin plugin) {
        if (!(plugin instanceof CoreProtect cp) || !plugin.isEnabled()) return null;
        CoreProtectAPI api = cp.getAPI();
        return api != null && api.isEnabled() && api.APIVersion() >= 12 ? new CoreProtectMiningHistory(api) : null;
    }

    @Override public String description() {
        return "CoreProtect API " + api.APIVersion();
    }

    @Override public MiningHistory read(MiningHistory.Area area, Location centre, String worldName, int limit) {
        // One bounded query gives one database view. Some versions mutate the supplied action list.
        List<String[]> rows = window(centre, area.width() / 2 + 1, limit);
        if (rows != null && rows.isEmpty() && area.width() == 16) {
            // A real row in the wider area distinguishes a completed read from an ambiguous empty response.
            var wider = window(centre, 32, limit);
            if (wider != null && wider.size() <= limit) rows = wider;
        }
        if (rows == null) return new MiningHistory(area, MiningHistory.Coverage.UNAVAILABLE);
        if (rows.isEmpty()) return new MiningHistory(area, MiningHistory.Coverage.EMPTY);
        if (rows.size() > limit) return new MiningHistory(area, MiningHistory.Coverage.OVERFLOW);
        var result = new MiningHistory(area, MiningHistory.Coverage.COMPLETE);
        for (String[] row : rows) {
            var entry = api.parseResult(row);
            if (entry == null || !worldName.equals(entry.worldName())
                    || (entry.getActionId() != 0 && entry.getActionId() != 1)) {
                return new MiningHistory(area, MiningHistory.Coverage.UNAVAILABLE);
            }
            result.record(entry.getX(), entry.getY(), entry.getZ(), entry.getTimestamp(), entry.getActionId(),
                    entry.getPlayer(), entry.getType(), entry.isRolledBack());
        }
        return result;
    }

    private List<String[]> window(Location centre, int radius, int limit) {
        return api.performPartialLookup(Integer.MAX_VALUE, null, null, null, null,
                new ArrayList<>(List.of(0, 1)), radius, centre, 0, limit + 1);
    }
}
