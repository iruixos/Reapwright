package com.iruixos.reapwright.landscaping;

import org.bukkit.Material;
import java.time.Instant;
import java.util.*;
import static com.iruixos.reapwright.landscaping.LandscapeConfig.Find;

/** Profiles and the inventory-delivery journal share one transaction with the origin ledger. */
final class FieldRecords {
    record Excavation(UUID owner, LandStore.Pos pos, String worldName, String biome, Material material) {}
    record Finding(String item, long events, long units, long utc, String world, String terrain, String biome,
            int x, int y, int z, String rarity) {}
    record Visit(String category, String name, long count) {}
    record BookData(List<Finding> finds, List<Visit> visits, List<String> milestones) {
        long excavations() {
            return visits.stream().filter(v -> v.category.equals("terrain")).mapToLong(Visit::count).sum();
        }
    }
    private final LandStore db;
    FieldRecords(LandStore db) {
        this.db = db;
    }
    String prepare(Excavation e, List<Find> finds) {
        String id = UUID.randomUUID().toString();
        var p = e.pos();
        db.update("INSERT INTO awards VALUES(?,?,?,?,?,?,?,?)", id, e.owner(), p.world(), p.x(), p.y(), p.z(),
                finds.stream().map(FieldRecords::awardDescription).toList().toString(), Instant.now().getEpochSecond());
        return id;
    }
    private static String awardDescription(Find find) {
        // A pending award is reviewed manually. Keep the actual stack (including its map ID and contents)
        // so that recovering it does not roll a new variant or create a different treasure map.
        String label = find.quantity() + " " + find.discovery();
        return find.prototype() == null ? label
                : label + " stack=" + Base64.getEncoder().encodeToString(find.prototype().serializeAsBytes());
    }
    List<Find> finish(String id, Excavation e, List<Find> finds, LandscapeConfig config) {
        return db.atomic(() -> {
            if (id != null && db.update("DELETE FROM awards WHERE id=? AND owner=?", id, e.owner()) != 1)
                return List.of();
            if (!config.journal)
                return List.of();
            visit(e.owner(), "terrain", e.material().name());
            visit(e.owner(), "family", LandscapeConfig.family(e.material()));
            visit(e.owner(), "biome", e.biome());
            visit(e.owner(), "world", e.pos().world().toString());
            var first = new ArrayList<Find>();
            for (Find f : finds) {
                int changed = db.update("UPDATE finds SET events=events+1, units=units+? WHERE owner=? AND item=?",
                        f.quantity(), e.owner(), f.discovery());
                if (changed != 0)
                    continue;
                var p = e.pos();
                db.update("INSERT INTO finds VALUES(?,?,1,?,?,?,?,?,?,?,?,?,?)", e.owner(), f.discovery(),
                        f.quantity(), Instant.now().getEpochSecond(), p.world(), e.worldName(), e.biome(),
                        e.material().name(), p.x(), p.y(), p.z(), f.rarity());
                first.add(f);
                if (f.item() == Material.HEART_OF_THE_SEA || f.item() == Material.NAUTILUS_SHELL
                        || f.item().name().endsWith("_POTTERY_SHERD"))
                    milestone(e.owner(),
                            f.item().name().endsWith("_POTTERY_SHERD") ? "First pottery sherd"
                                                                       : "First " + label(f.item().name()));
            }
            thresholds(e.owner(), "Excavations", config.blockGoals,
                    db.count("SELECT COALESCE(SUM(n),0) FROM visits WHERE owner=? AND category='terrain'",
                            e.owner()));
            thresholds(e.owner(), "Terrain families", config.terrainGoals,
                    db.count("SELECT COUNT(*) FROM visits WHERE owner=? AND category='family'", e.owner()));
            if (!first.isEmpty())
                thresholds(e.owner(), "Unique finds", config.findGoals,
                        db.count("SELECT COUNT(*) FROM finds WHERE owner=?", e.owner()));
            return List.copyOf(first);
        });
    }
    private void visit(UUID owner, String category, String name) {
        db.update("INSERT INTO visits VALUES(?,?,?,1) ON CONFLICT(owner,category,name) DO UPDATE SET n=n+1", owner,
                category, name);
    }
    private void thresholds(UUID owner, String kind, List<Integer> thresholds, long value) {
        for (int threshold : thresholds)
            if (value >= threshold)
                milestone(owner, kind + " " + threshold);
    }
    private void milestone(UUID owner, String text) {
        db.update("INSERT OR IGNORE INTO milestones VALUES(?,?)", owner, text);
    }
    BookData read(UUID owner) {
        var finds = db.rows("SELECT item,events,units,utc,world_name,terrain,biome,x,y,z,rarity FROM finds WHERE "
                            + "owner=? ORDER BY utc,item",
                r
                -> new Finding(r.getString(1), r.getLong(2), r.getLong(3), r.getLong(4), r.getString(5),
                        r.getString(6), r.getString(7), r.getInt(8), r.getInt(9), r.getInt(10), r.getString(11)),
                owner);
        var visits = db.rows("SELECT category,name,n FROM visits WHERE owner=? ORDER BY category,n DESC,name",
                r -> new Visit(r.getString(1), r.getString(2), r.getLong(3)), owner);
        var goals = db.rows("SELECT goal FROM milestones WHERE owner=? ORDER BY goal", r -> r.getString(1), owner);
        return new BookData(finds, visits, goals);
    }
    static String label(String key) {
        return key.toLowerCase(Locale.ROOT).replace("minecraft:", "").replace('_', ' ');
    }
}
