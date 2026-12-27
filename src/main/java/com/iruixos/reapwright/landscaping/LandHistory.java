package com.iruixos.reapwright.landscaping;

import com.iruixos.reapwright.mining.MiningOrigin;
import org.bukkit.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
import java.util.function.Supplier;

/** One background job at a time, scoped to a loaded chunk and its movement neighbours. */
final class LandHistory {
    record Area(UUID world, int x, int z) {}
    record Row(int x, int y, int z, int action, String actor, boolean rolled, long time, String material) {}
    interface Reader {
        List<Row> read(Location center, String world);
    }
    private record Job(Area area, long epoch, LandscapeConfig config, Reader provider) {}
    private final JavaPlugin plugin;
    private final LandStore db;
    private final Supplier<LandscapeConfig> settings;
    private final Set<Area> waiting = new LinkedHashSet<>();
    private record ReadResult(long until, boolean complete) {}
    private final Map<Area, ReadResult> recent = new LinkedHashMap<>();
    private Reader reader;
    private Set<String> verified = Set.of();
    private Job active;
    private boolean discardActive;
    private String last = "idle";
    private String provider = "unavailable";
    LandHistory(JavaPlugin plugin, LandStore db, Supplier<LandscapeConfig> settings) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
    }
    void reset() {
        waiting.clear();
        recent.clear();
        reader = null;
        verified = Set.of();
        provider = "unavailable";
        discardActive = active != null;
        var cp = Bukkit.getPluginManager().getPlugin("CoreProtect");
        if (cp == null || !cp.isEnabled())
            return;
        try {
            reader = LandscapeCoreProtect.connect(cp);
            if (reader != null) {
                provider = "CoreProtect API 13+";
                var c = settings.get();
                if (c != null && c.history && c.reconcile) {
                    var allowed = new HashSet<String>();
                    for (String name : c.verified)
                        if (LandscapeCoreProtect.loggingCovers(cp, name))
                            allowed.add(name);
                    verified = Set.copyOf(allowed);
                }
            }
        } catch (RuntimeException | LinkageError ex) {
            last = ex.toString();
        }
    }
    boolean trusted(World w) {
        return reader != null && verified.contains(w.getName());
    }
    boolean pending(World world, int x, int z) {
        var area = new Area(world.getUID(), x, z);
        return waiting.contains(area) || active != null && active.area.equals(area);
    }
    boolean readyForSample(World w, int chunkX, int chunkZ, String coverage) {
        var area = new Area(w.getUID(), chunkX, chunkZ);
        if (pending(w, chunkX, chunkZ))
            return false;
        if (!trusted(w) || coverage.equals("HISTORY"))
            return true;
        var lastRead = recent.get(area);
        if (lastRead != null && lastRead.until > System.nanoTime())
            return lastRead.complete;
        request(w, area.x, area.z, false);
        return false;
    }
    String status() {
        String worlds = verified.size() + (verified.size() == 1 ? " verified world" : " verified worlds");
        if (!verified.isEmpty())
            worlds += " " + new TreeSet<>(verified);
        return provider + ", " + worlds + ", " + waiting.size() + " queued, "
                + (active == null ? "idle" : "reading") + ", last: " + last;
    }
    boolean request(World w, int cx, int cz, boolean manual) {
        var c = settings.get();
        if (db == null || !db.healthy() || c == null || !(c.enabled || c.track) || !c.history || !c.reconcile
                || reader == null || !w.isChunkLoaded(cx, cz))
            return false;
        var area = new Area(w.getUID(), cx, cz);
        if (active != null && active.area.equals(area))
            return true;
        var lastRead = recent.get(area);
        if (!manual && (!trusted(w) || lastRead != null && lastRead.until > System.nanoTime()))
            return false;
        if (waiting.size() >= 32)
            return false;
        if (manual)
            db.suspendHistory(w.getUID(), cx, cz);
        waiting.add(area);
        return true;
    }
    void unload(Chunk chunk) {
        var area = new Area(chunk.getWorld().getUID(), chunk.getX(), chunk.getZ());
        waiting.remove(area);
        if (active != null && active.area.equals(area))
            discardActive = true;
    }
    void tick() {
        if (active != null || waiting.isEmpty() || reader == null || !db.healthy())
            return;
        var i = waiting.iterator();
        var area = i.next();
        i.remove();
        var world = Bukkit.getWorld(area.world);
        if (world == null || !world.isChunkLoaded(area.x, area.z))
            return;
        var j = new Job(area, db.epoch(), settings.get(), reader);
        active = j;
        var center = new Location(world, (area.x << 4) + 8, 0, (area.z << 4) + 8);
        var name = world.getName();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<Row> rows = null;
            String error = null;
            try {
                rows = j.provider.read(center, name);
            } catch (RuntimeException | LinkageError e) {
                error = e.toString();
            }
            final var results = rows;
            final var failure = error;
            if (plugin.isEnabled())
                Bukkit.getScheduler().runTask(plugin, () -> finish(j, name, results, failure));
        });
    }
    private void finish(Job job, String name, List<Row> rows, String error) {
        if (active != job)
            return;
        active = null;
        if (discardActive) {
            discardActive = false;
            return;
        }
        var world = Bukkit.getWorld(job.area.world);
        if (world == null || !world.isChunkLoaded(job.area.x, job.area.z))
            return;
        if (job.config != settings.get() || job.provider != reader || !db.healthy() || db.epoch() != job.epoch)
            return;
        if (recent.size() >= 256)
            recent.remove(recent.keySet().iterator().next());
        recent.put(job.area, new ReadResult(System.nanoTime() + 60_000_000_000L, error == null && rows != null));
        if (error != null || rows == null || rows.isEmpty()) {
            last = error != null ? error : rows == null ? "changing or incomplete history" : "empty history";
            if (error == null && rows != null)
                db.clearPendingHistory(job.area.world, job.area.x, job.area.z);
            return;
        }
        var evidence = classify(job.area, rows);
        boolean certified = verified.contains(name);
        db.imported(job.area.world, job.area.x, job.area.z, evidence, job.epoch, certified);
        last = name + " " + job.area.x + "," + job.area.z + ": " + evidence.size() + " changed cells; "
                + (certified ? "static terrain reconciled" : "exclusions only; world coverage unverified");
    }
    static Map<LandStore.Pos, MiningOrigin> classify(Area area, List<Row> rows) {
        var evidence = new HashMap<LandStore.Pos, MiningOrigin>();
        for (var row : rows) {
            var p = new LandStore.Pos(area.world, row.x, row.y, row.z);
            boolean piston = "#piston".equalsIgnoreCase(row.actor);
            if (piston && row.action == 0) {
                for (int[] d : new int[][] {{0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}})
                    collect(area, p.shift(d[0], d[1], d[2]), MiningOrigin.UNKNOWN, evidence);
            }
            var kind = row.rolled || piston                                              ? MiningOrigin.UNKNOWN
                    : row.action == 1 && row.actor != null && !row.actor.startsWith("#") ? MiningOrigin.PLACED
                                                                                         : MiningOrigin.DISTURBED;
            collect(area, p, kind, evidence);
        }
        return evidence;
    }
    private static void collect(Area a, LandStore.Pos p, MiningOrigin kind, Map<LandStore.Pos, MiningOrigin> map) {
        if (p.x() >> 4 == a.x && p.z() >> 4 == a.z)
            map.merge(p, kind, (first, second) -> first == second ? first : MiningOrigin.UNKNOWN);
    }
}
