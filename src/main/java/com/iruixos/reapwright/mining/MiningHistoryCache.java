package com.iruixos.reapwright.mining;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Only the read runs off-thread. The server thread owns the queue, cache, world access and all decisions. */
final class MiningHistoryCache {
    interface Reader {
        MiningHistory read(MiningHistory.Area area, Location centre, String worldName, int limit);
        String description();
    }

    private static final int MAX_AREAS = 128;
    private static final int MAX_QUEUED = 64;
    private static final long RETRY = TimeUnit.SECONDS.toNanos(8);
    private static final long REFRESH = TimeUnit.MINUTES.toNanos(2);
    private final JavaPlugin plugin;
    private final Map<MiningHistory.Area, Slot> areas = new LinkedHashMap<>(16, 0.75f, true);
    private final ArrayDeque<MiningHistory.Area> queue = new ArrayDeque<>();
    private Reader reader;
    private boolean configured;
    private boolean trustDayOne;
    private int rowLimit;
    private Job active;
    private long lastWarning;
    private long reads;

    private static final class Slot {
        MiningHistory result;
        long expires;
    }

    private static final class Job {
        final MiningHistory.Area area;
        final Slot slot;
        volatile MiningHistory result;
        volatile String error;
        Job(MiningHistory.Area area, Slot slot) {
            this.area = area;
            this.slot = slot;
        }
    }

    MiningHistoryCache(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void configure(boolean enable, boolean trust, int limit) {
        configured = enable;
        trustDayOne = trust;
        rowLimit = limit;
        resetProvider();
    }

    void detach() {
        areas.clear();
        queue.clear();
        reader = null;
    }

    void resetProvider() {
        detach();
        if (!configured) return;
        Plugin installed = Bukkit.getPluginManager().getPlugin("CoreProtect");
        if (installed == null || !installed.isEnabled()) return;
        try {
            reader = CoreProtectMiningHistory.connect(installed);
        } catch (RuntimeException | LinkageError failure) {
            plugin.getLogger().warning("Mining history provider unavailable: " + failure);
        }
    }

    void forget(UUID world, int chunkX, int chunkZ) {
        if (areas.isEmpty()) return;
        areas.keySet().removeIf(a -> a.world().equals(world) && a.x() >> 4 == chunkX && a.z() >> 4 == chunkZ);
        queue.removeIf(a -> !areas.containsKey(a));
    }

    boolean available() {
        return reader != null;
    }

    String provider() {
        return reader != null ? reader.description() : configured ? "unavailable" : "disabled";
    }

    String status() {
        return provider() + ", " + reads + " completed reads, " + (queue.size() + (active == null ? 0 : 1))
                + " waiting or running, " + areas.size() + " cached areas";
    }

    void warm(World world, int x, int z) {
        if (reader != null) request(MiningHistory.Area.at(world.getUID(), x, z, 16));
    }

    MiningOrigin resolve(Block block) {
        if (reader == null) return MiningOrigin.UNKNOWN;
        int x = block.getX(), y = block.getY(), z = block.getZ();
        UUID world = block.getWorld().getUID();
        for (int width = 16; width >= 1; width /= 2) {
            var slice = request(MiningHistory.Area.at(world, x, z, width));
            if (slice == null) return MiningOrigin.UNKNOWN;
            if (slice.coverage != MiningHistory.Coverage.OVERFLOW) {
                return slice.resolve(x, y, z, block.getType(), trustDayOne);
            }
        }
        return MiningOrigin.UNKNOWN;
    }

    private MiningHistory request(MiningHistory.Area key) {
        var slot = areas.get(key);
        if (slot != null) {
            if (slot.result == null || System.nanoTime() < slot.expires) return slot.result;
        }
        if (queue.size() >= MAX_QUEUED) return null;
        if (slot == null) {
            if (areas.size() >= MAX_AREAS) {
                var oldest = areas.keySet().iterator();
                var keyToEvict = oldest.next();
                oldest.remove();
                queue.remove(keyToEvict);
            }
            slot = new Slot();
            areas.put(key, slot);
        }
        slot.result = null;
        queue.add(key);
        return null;
    }

    void tick() {
        if (active != null) {
            MiningHistory result = active.result;
            if (result == null) return;
            if (areas.get(active.area) == active.slot) {
                active.slot.result = result;
                active.slot.expires = System.nanoTime() + switch (result.coverage) {
                    case EMPTY, UNAVAILABLE -> RETRY;
                    default -> REFRESH;
                };
            }
            if (active.error != null && (lastWarning == 0 || System.nanoTime() - lastWarning >= REFRESH)) {
                plugin.getLogger().warning("Mining history lookup failed; legacy origin is unknown. " + active.error);
                lastWarning = System.nanoTime();
            }
            reads++;
            active = null;
        }
        if (reader == null) return;
        while (!queue.isEmpty()) {
            var area = queue.removeFirst();
            var slot = areas.get(area);
            if (slot == null) continue;
            World world = Bukkit.getWorld(area.world());
            if (world == null || !world.isChunkLoaded(area.x() >> 4, area.z() >> 4)) {
                areas.remove(area);
                continue;
            }
            var job = new Job(area, slot);
            var centre = new Location(world, area.x() + area.width() / 2, 0, area.z() + area.width() / 2);
            var worldName = world.getName();
            var service = reader;
            int limit = rowLimit;
            active = job;
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    job.result = service.read(area, centre, worldName, limit);
                } catch (RuntimeException | LinkageError failure) {
                    job.error = failure.toString();
                    job.result = new MiningHistory(area, MiningHistory.Coverage.UNAVAILABLE);
                }
            });
            return;
        }
    }
}
