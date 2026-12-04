package com.iruixos.reapwright.mining;

import org.bukkit.Material;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Immutable after a complete database read. Only the local tracking listener grants observed-natural status. */
final class MiningHistory {
    record Area(UUID world, int x, int z, int width) {
        static Area at(UUID world, int x, int z, int width) {
            return new Area(world, Math.floorDiv(x, width) * width, Math.floorDiv(z, width) * width, width);
        }

        boolean contains(int bx, int bz) {
            return bx >= x && bx < x + width && bz >= z && bz < z + width;
        }

        private int position(int bx, int by, int bz) {
            return (by << 8) | ((bz - z) << 4) | (bx - x);
        }
    }

    enum Coverage { COMPLETE, EMPTY, OVERFLOW, UNAVAILABLE }
    private record Change(long time, Material material, MiningOrigin origin) {}

    final Coverage coverage;
    private final Area area;
    private final Map<Integer, Change> changed = new HashMap<>();
    private final Set<Integer> possiblePistonDestinations = new HashSet<>();

    MiningHistory(Area area, Coverage coverage) {
        this.area = area;
        this.coverage = coverage;
    }

    void record(int x, int y, int z, long time, int action, String actor, Material material, boolean rolledBack) {
        if (action != 0 && action != 1) return;
        boolean piston = "#piston".equalsIgnoreCase(actor);
        if (piston && action == 0 && (material == null || MiningBonusLoot.tracked(material))) {
            markNeighbour(x - 1, y, z);
            markNeighbour(x + 1, y, z);
            markNeighbour(x, y - 1, z);
            markNeighbour(x, y + 1, z);
            markNeighbour(x, y, z - 1);
            markNeighbour(x, y, z + 1);
        }
        if (!area.contains(x, z)) return;
        MiningOrigin origin = MiningOrigin.DISTURBED;
        if (rolledBack || piston) {
            origin = MiningOrigin.UNKNOWN;
        } else if (action == 1 && actor != null && !actor.isBlank() && !actor.startsWith("#")) {
            origin = MiningOrigin.PLACED;
        }
        Change incoming = new Change(time, material, origin);
        changed.merge(area.position(x, y, z), incoming, MiningHistory::latest);
    }

    private void markNeighbour(int x, int y, int z) {
        if (area.contains(x, z)) possiblePistonDestinations.add(area.position(x, y, z));
    }

    private static Change latest(Change first, Change second) {
        if (first.time() != second.time()) return first.time() > second.time() ? first : second;
        if (first.equals(second)) return first;
        return new Change(first.time(), null, MiningOrigin.UNKNOWN);
    }

    MiningOrigin resolve(int x, int y, int z, Material current, boolean trustDayOne) {
        int position = area.position(x, y, z);
        Change entry = changed.get(position);
        if (entry != null) {
            if (entry.origin() == MiningOrigin.PLACED && entry.material() != current) return MiningOrigin.DISTURBED;
            return entry.origin();
        }
        if (coverage != Coverage.COMPLETE || !trustDayOne || possiblePistonDestinations.contains(position)) {
            return MiningOrigin.UNKNOWN;
        }
        return MiningOrigin.PRESUMED_NATURAL;
    }
}
