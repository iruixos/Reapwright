package com.iruixos.reapwright.landscaping;

import com.iruixos.reapwright.mining.MiningOrigin;
import org.bukkit.Material;
import org.bukkit.block.Block;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.function.Supplier;

/** The local ledger commits before loot leaves the plugin. Historical reads never use this connection. */
final class LandStore implements AutoCloseable {
    record Pos(UUID world, int x, int y, int z) {
        static Pos of(Block b) {
            return new Pos(b.getWorld().getUID(), b.getX(), b.getY(), b.getZ());
        }
        Pos shift(int dx, int dy, int dz) {
            return new Pos(world, x + dx, y + dy, z + dz);
        }
    }
    record State(MiningOrigin origin, long revision, long epoch, boolean sampled) {
        State(MiningOrigin origin, long revision, long epoch) { this(origin, revision, epoch, false); }
        String description() { return sampled ? "PRESUMED_NATURAL (terrain sample)" : origin.name(); }
    }
    record Move(Pos from, Pos to, Material material, State state, State destination) {}
    record Flight(String token, String material, String kind, String world, long epoch, boolean sampled) {}

    private record Section(UUID world, int x, int y, int z) {
        static Section of(Pos p) {
            return new Section(p.world, p.x >> 4, p.y >> 4, p.z >> 4);
        }
    }
    private record Area(UUID world, int x, int z) {}
    private record Cell(MiningOrigin kind, String material, long epoch, long revision, boolean sampled) {}
    private final Map<Section, Map<Integer, Cell>> pages = new LinkedHashMap<>(128, .75f, true);
    private final Map<Area, String> coverageCache = new LinkedHashMap<>(128, .75f, true);
    private final Map<Area, Boolean> barrierCache = new LinkedHashMap<>(128, .75f, true);
    private static int index(int x, int y, int z) {
        return ((y & 15) << 8) | ((z & 15) << 4) | (x & 15);
    }
    private final Connection connection;
    private final ExecutorService commitWorker;
    private CompletableFuture<Void> pendingCommit = CompletableFuture.completedFuture(null);
    private final Map<String, PreparedStatement> statements = new HashMap<>();
    private long epoch;
    private volatile boolean healthy = true;
    private boolean nested;
    private boolean closed;

    LandStore(Path file) throws SQLException, IOException {
        this(file, Thread.ofPlatform().daemon().name("Reapwright Landscaping commit").factory());
    }
    LandStore(Path file, ThreadFactory commitThreads) throws SQLException, IOException {
        Files.createDirectories(file.getParent());
        connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (var s = connection.createStatement()) {
            s.execute("PRAGMA journal_mode=WAL");
            s.execute("PRAGMA synchronous=FULL");
            s.execute("PRAGMA busy_timeout=1500");
            try (var r = s.executeQuery("PRAGMA user_version")) {
                int version = r.getInt(1);
                if (version != 0 && version != 1)
                    throw new SQLException("Unsupported Landscaping schema " + version);
            }
            connection.setAutoCommit(false);
            for (String sql : SCHEMA) s.execute(sql);
            s.execute("PRAGMA user_version=1");
            s.execute("INSERT OR IGNORE INTO meta VALUES (1,1,0)");
            try (var r = s.executeQuery("SELECT epoch,dirty FROM meta WHERE id=1")) {
                epoch = r.getLong(1) + r.getInt(2);
            }
            if (epoch > 1)
                update("INSERT OR IGNORE INTO sample_barriers VALUES('*')");
            update("UPDATE meta SET epoch=?,dirty=1 WHERE id=1", epoch);
            connection.commit();
            connection.setAutoCommit(true);
        } catch (SQLException | RuntimeException problem) {
            connection.close();
            throw problem;
        }
        commitWorker = Executors.newSingleThreadExecutor(commitThreads);
    }
    private static final List<String> SCHEMA = List.of("CREATE TABLE IF NOT EXISTS meta(id INTEGER PRIMARY KEY, "
                                                       + "epoch INTEGER NOT NULL, dirty INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS world_clock(w TEXT PRIMARY KEY,tick INTEGER)",
            "CREATE TABLE IF NOT EXISTS chunks(w TEXT,cx INTEGER,cz INTEGER,epoch INTEGER,kind TEXT,PRIMARY "
            + "KEY(w,cx,cz)) WITHOUT ROWID",
            "CREATE TABLE IF NOT EXISTS cells(w TEXT,x INTEGER,y INTEGER,z INTEGER,kind TEXT,mat TEXT,epoch "
            + "INTEGER,rev INTEGER, PRIMARY KEY(w,x,y,z)) WITHOUT ROWID",
            "CREATE INDEX IF NOT EXISTS cell_sections ON cells(w,(x>>4),(y>>4),(z>>4))",
            "CREATE TABLE IF NOT EXISTS transit(id TEXT PRIMARY KEY, token TEXT,w TEXT,x INTEGER,y INTEGER,z "
            + "INTEGER,mat TEXT,kind TEXT,epoch INTEGER)",
            "CREATE TABLE IF NOT EXISTS landed(w TEXT,x INTEGER,y INTEGER,z INTEGER,id TEXT,token TEXT,mat "
            + "TEXT,PRIMARY KEY(w,x,y,z)) WITHOUT ROWID",
            "CREATE TABLE IF NOT EXISTS awards(id TEXT PRIMARY KEY,owner TEXT,w TEXT,x INTEGER,y INTEGER,z "
            + "INTEGER,detail TEXT,utc INTEGER)",
            "CREATE TABLE IF NOT EXISTS visits(owner TEXT,category TEXT,name TEXT,n INTEGER,PRIMARY "
            + "KEY(owner,category,name)) WITHOUT ROWID",
            "CREATE TABLE IF NOT EXISTS finds(owner TEXT,item TEXT,events INTEGER,units INTEGER,utc INTEGER,world "
            + "TEXT,world_name TEXT,biome TEXT,terrain TEXT,x INTEGER,y INTEGER,z INTEGER,rarity TEXT,PRIMARY "
            + "KEY(owner,item)) WITHOUT ROWID",
            "CREATE TABLE IF NOT EXISTS milestones(owner TEXT,goal TEXT,PRIMARY KEY(owner,goal)) WITHOUT ROWID",
            "CREATE TABLE IF NOT EXISTS recoveries(copy TEXT PRIMARY KEY,owner TEXT,name TEXT,state TEXT)",
            "CREATE INDEX IF NOT EXISTS recovery_owner ON recoveries(owner,state)",
            // Keep the v1 rows readable by older releases, which see sampled movement as UNKNOWN.
            "CREATE TABLE IF NOT EXISTS sampled_cells(w TEXT,x INTEGER,y INTEGER,z INTEGER,rev INTEGER,epoch INTEGER, PRIMARY KEY(w,x,y,z)) WITHOUT ROWID",
            "CREATE TABLE IF NOT EXISTS sampled_flights(token TEXT PRIMARY KEY)",
            "CREATE TRIGGER IF NOT EXISTS forget_sampled_cell AFTER UPDATE ON cells WHEN OLD.kind='UNKNOWN' BEGIN DELETE FROM sampled_cells WHERE w=OLD.w AND x=OLD.x AND y=OLD.y AND z=OLD.z; END",
            "CREATE TRIGGER IF NOT EXISTS forget_sampled_flight AFTER DELETE ON transit BEGIN DELETE FROM sampled_flights WHERE token=OLD.token; END",
            "CREATE TABLE IF NOT EXISTS sample_barriers(w TEXT PRIMARY KEY)",
            "CREATE TABLE IF NOT EXISTS sample_reviews(w TEXT,cx INTEGER,cz INTEGER,epoch INTEGER,PRIMARY KEY(w,cx,cz)) WITHOUT ROWID");
    boolean healthy() {
        return healthy;
    }
    synchronized long epoch() {
        return epoch;
    }
    synchronized void invalidate() {
        atomic(() -> {
            update("UPDATE meta SET epoch=epoch+1 WHERE id=1");
            update("INSERT OR IGNORE INTO sample_barriers VALUES('*')");
            return null;
        });
        epoch++;
        coverageCache.clear();
        barrierCache.clear();
    }
    synchronized boolean resumed(UUID world, long tick) {
        var saved = rows("SELECT tick FROM world_clock WHERE w=?", r -> r.getLong(1), world);
        if (saved.isEmpty() || saved.getFirst() == tick)
            return true;
        atomic(() -> {
            update("INSERT OR IGNORE INTO sample_barriers VALUES(?)", world);
            update("DELETE FROM sample_reviews WHERE w=?", world);
            update("DELETE FROM chunks WHERE w=?", world);
            update("DELETE FROM sampled_cells WHERE w=?", world);
            update("UPDATE cells SET kind='UNKNOWN',rev=rev+1 WHERE w=? AND kind IN "
                   + "('NATURAL','PRESUMED_NATURAL')",
                    world);
            update("DELETE FROM landed WHERE w=?", world);
            update("DELETE FROM transit WHERE w=?", world);
            checkpoint(world, tick);
            return null;
        });
        pages.keySet().removeIf(k -> k.world.equals(world));
        coverageCache.keySet().removeIf(k -> k.world.equals(world));
        barrierCache.keySet().removeIf(k -> k.world.equals(world));
        return false;
    }
    synchronized void checkpoint(UUID world, long tick) {
        update("INSERT OR REPLACE INTO world_clock VALUES(?,?)", world, tick);
    }
    synchronized<T> T atomic(Supplier<T> work) {
        if (nested)
            return work.get();
        T result = stage(work);
        commitStaged();
        return result;
    }
    /** Stage game-thread work together. Only the JDBC commit runs on the worker. */
    synchronized CompletableFuture<Void> commitLater(Runnable work) {
        if (nested)
            throw new IllegalStateException("Cannot defer a nested Landscaping transaction");
        stage(() -> {
            work.run();
            return null;
        });
        try {
            pendingCommit = CompletableFuture.runAsync(this::commitStaged, commitWorker);
        } catch (RuntimeException | Error failure) {
            throw abort(failure);
        }
        // A caller cancelling its notification must not release the connection early.
        return pendingCommit.copy();
    }
    synchronized void awaitCommit() {
        pendingCommit.join();
    }
    private void requireHealthy() {
        if (!healthy)
            throw new IllegalStateException("Landscaping database is suspended");
    }
    private<T> T stage(Supplier<T> work) {
        awaitCommit();
        requireHealthy();
        try {
            connection.setAutoCommit(false);
            nested = true;
            T result = work.get();
            requireHealthy();
            return result;
        } catch (SQLException | RuntimeException | Error failure) {
            throw abort(failure);
        } finally {
            nested = false;
        }
    }
    // May run while another thread holds the store monitor waiting for pendingCommit.
    // Never acquire that monitor from this method or abort().
    private void commitStaged() {
        try {
            connection.commit();
            connection.setAutoCommit(true);
        } catch (SQLException | RuntimeException | Error failure) {
            throw abort(failure);
        }
    }
    private IllegalStateException abort(Throwable failure) {
        healthy = false;
        try {
            connection.rollback();
        } catch (SQLException | RuntimeException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
        // Switching autocommit on after a failed rollback could commit the failed work.
        // Close the suspended connection with its original dirty marker intact.
        if (failure instanceof Error error)
            throw error;
        return new IllegalStateException("Landscaping database transaction failed", failure);
    }
    private PreparedStatement statement(String sql, Object... args) throws SQLException {
        awaitCommit();
        requireHealthy();
        var p = statements.get(sql);
        if (p == null) {
            p = connection.prepareStatement(sql);
            statements.put(sql, p);
        }
        p.clearParameters();
        for (int i = 0; i < args.length; i++)
            p.setObject(i + 1, args[i] instanceof UUID id ? id.toString() : args[i]);
        return p;
    }
    synchronized int update(String sql, Object... args) {
        try {
            return statement(sql, args).executeUpdate();
        } catch (SQLException ex) {
            healthy = false;
            throw new IllegalStateException(ex);
        }
    }
    @FunctionalInterface
    interface Read<T> {
        T read(ResultSet row) throws SQLException;
    }
    synchronized<T> List<T> rows(String sql, Read<T> read, Object... args) {
        try (var r = statement(sql, args).executeQuery()) {
            var result = new ArrayList<T>();
            while (r.next()) result.add(read.read(r));
            return result;
        } catch (SQLException ex) {
            healthy = false;
            throw new IllegalStateException(ex);
        }
    }
    synchronized long count(String sql, Object... args) {
        return rows(sql, r -> r.getLong(1), args).getFirst();
    }
    synchronized String coverage(Pos p) {
        requireHealthy();
        var a = new Area(p.world, p.x >> 4, p.z >> 4);
        String cached = coverageCache.get(a);
        if (cached != null)
            return cached;
        String value = rows("SELECT kind,epoch FROM chunks WHERE w=? AND cx=? AND cz=?",
                r -> r.getLong(2) == epoch ? r.getString(1) : "INVALIDATED", a.world, a.x, a.z)
                               .stream()
                               .findFirst()
                               .orElse("UNKNOWN");
        cacheCoverage(a, value);
        return value;
    }
    private void cacheCoverage(Area area, String value) {
        if (coverageCache.size() >= 256)
            coverageCache.remove(coverageCache.keySet().iterator().next());
        coverageCache.put(area, value);
    }
    private Cell cell(Pos p) {
        requireHealthy();
        var key = Section.of(p);
        var page = pages.get(key);
        if (page == null) {
            var fresh = new HashMap<Integer, Cell>();
            rows("SELECT c.x,c.y,c.z,c.kind,c.mat,c.epoch,c.rev,s.rev IS NOT NULL FROM cells c INDEXED BY cell_sections "
                    + "LEFT JOIN sampled_cells s USING(w,x,y,z,rev,epoch) WHERE c.w=? AND (c.x>>4)=? AND (c.y>>4)=? AND (c.z>>4)=?",
                    r
                    -> {
                        fresh.put(index(r.getInt(1), r.getInt(2), r.getInt(3)),
                                new Cell(MiningOrigin.valueOf(r.getString(4)), r.getString(5), r.getLong(6),
                                        r.getLong(7), r.getBoolean(8)));
                        return true;
                    },
                    key.world, key.x, key.y, key.z);
            if (pages.size() >= 192)
                pages.remove(pages.keySet().iterator().next());
            pages.put(key, fresh);
            page = fresh;
        }
        return page.get(index(p.x, p.y, p.z));
    }
    synchronized void unload(UUID world, int x, int z) {
        pages.keySet().removeIf(s -> s.world.equals(world) && s.x == x && s.z == z);
        coverageCache.remove(new Area(world, x, z));
        barrierCache.remove(new Area(world, x, z));
    }
    synchronized void covered(UUID world, int cx, int cz, String kind) {
        update("INSERT OR REPLACE INTO chunks VALUES(?,?,?,?,?)", world, cx, cz, epoch, kind);
        cacheCoverage(new Area(world, cx, cz), kind);
    }
    synchronized boolean samplingBlocked(Pos p) {
        requireHealthy();
        var area = new Area(p.world, p.x >> 4, p.z >> 4);
        var cached = barrierCache.get(area);
        if (cached != null)
            return cached;
        boolean blocked = count("SELECT EXISTS(SELECT 1 FROM sample_barriers WHERE w IN ('*',?)) AND "
                + "NOT EXISTS(SELECT 1 FROM sample_reviews WHERE w=? AND cx=? AND cz=? AND epoch=?)",
                p.world, p.world, area.x, area.z, epoch) != 0;
        if (barrierCache.size() >= 256)
            barrierCache.remove(barrierCache.keySet().iterator().next());
        barrierCache.put(area, blocked);
        return blocked;
    }
    synchronized boolean canSample(Pos p) {
        String coverage = coverage(p);
        return (coverage.equals("UNKNOWN") || coverage.equals("HISTORY")) && cell(p) == null && !samplingBlocked(p);
    }
    synchronized void reviewTerrain(UUID world, int cx, int cz) {
        var p = new Pos(world, cx << 4, 0, cz << 4);
        atomic(() -> {
            update("INSERT OR REPLACE INTO sample_reviews VALUES(?,?,?,?)", world, cx, cz, epoch);
            if (Set.of("INVALIDATED", "PENDING").contains(coverage(p)))
                covered(world, cx, cz, "UNKNOWN");
            return null;
        });
        barrierCache.remove(new Area(world,cx,cz));
    }
    synchronized State state(Pos p, Material type, boolean trustHistory) {
        return state(p, type, trustHistory, false);
    }
    synchronized State state(Pos p, Material type, boolean trustHistory, boolean sampleLegacy) {
        var cell = cell(p);
        if (cell != null) {
            if (cell.sampled && sampleLegacy && cell.epoch == epoch && type.name().equals(cell.material))
                return new State(MiningOrigin.PRESUMED_NATURAL, cell.revision, epoch, true);
            var kind = cell.kind;
            if (kind.eligible()
                    && (cell.epoch != epoch || !type.name().equals(cell.material)
                            || kind == MiningOrigin.PRESUMED_NATURAL && !trustHistory))
                kind = MiningOrigin.UNKNOWN;
            return new State(kind, cell.revision, epoch);
        }
        var kind = switch (coverage(p)) {
            case "NATURAL" -> MiningOrigin.NATURAL;
            case "HISTORY" ->
                trustHistory && !LandscapeConfig.gravity(type) ? MiningOrigin.PRESUMED_NATURAL
                                                               : MiningOrigin.UNKNOWN;
            default -> MiningOrigin.UNKNOWN;
        };
        return new State(kind, 0, epoch);
    }
    synchronized void mark(Pos p, MiningOrigin kind, Material type) {
        // A landing and its replacement revision are one change, including standalone WorldEdit callbacks.
        atomic(() -> {
            update("DELETE FROM landed WHERE w=? AND x=? AND y=? AND z=?", p.world, p.x, p.y, p.z);
            update("INSERT INTO cells VALUES(?,?,?,?,?,?,?,1) ON CONFLICT(w,x,y,z) DO UPDATE SET "
                   + "kind=excluded.kind,mat=excluded.mat,epoch=excluded.epoch,rev=cells.rev+1",
                    p.world, p.x, p.y, p.z, kind.name(), type.name(), epoch);
            var page = pages.get(Section.of(p));
            if (page != null) {
                int index = index(p.x, p.y, p.z);
                var old = page.get(index);
                page.put(index, new Cell(kind, type.name(), epoch, old == null ? 1 : old.revision + 1, false));
            }
            return null;
        });
    }
    private void markTransferred(Pos pos, MiningOrigin kind, Material material, boolean sampled) {
        mark(pos, sampled ? MiningOrigin.UNKNOWN : kind, material);
        if (sampled) {
            update("INSERT OR REPLACE INTO sampled_cells SELECT w,x,y,z,rev,epoch FROM cells WHERE w=? AND x=? AND y=? AND z=?",
                    pos.world, pos.x, pos.y, pos.z);
            var page = pages.get(Section.of(pos));
            if (page != null) {
                var old = page.get(index(pos.x, pos.y, pos.z));
                page.put(index(pos.x, pos.y, pos.z), new Cell(old.kind, old.material, old.epoch, old.revision, true));
            }
        }
    }
    synchronized boolean current(Pos p, State state) {
        if (state.epoch != epoch)
            return false;
        var current = cell(p);
        return (current == null ? 0 : current.revision) == state.revision;
    }
    synchronized boolean spend(Pos p, Material material, State before) {
        if (!current(p, before))
            return false;
        mark(p, MiningOrigin.DISTURBED, material);
        return true;
    }
    synchronized String launch(UUID entity, Pos p, Material material, State state) {
        return atomic(() -> {
            if (!current(p, state) || count("SELECT COUNT(*) FROM transit WHERE id=?", entity) > 0)
                return null;
            String token = UUID.randomUUID().toString();
            mark(p, MiningOrigin.DISTURBED, material);
            update("INSERT INTO transit VALUES(?,?,?,?,?,?,?,?,?)", entity, token, p.world, p.x, p.y, p.z,
                    material.name(), state.sampled ? MiningOrigin.UNKNOWN.name() : state.origin.name(), epoch);
            if (state.sampled)
                update("INSERT INTO sampled_flights VALUES(?)", token);
            return token;
        });
    }
    synchronized void land(UUID entity, String token, Pos p, Material material, State before) {
        atomic(() -> {
            var flights = rows("SELECT t.token,t.mat,t.kind,t.w,t.epoch,s.token IS NOT NULL FROM transit t "
                            + "LEFT JOIN sampled_flights s USING(token) WHERE t.id=?",
                    r
                    -> new Flight(r.getString(1), r.getString(2), r.getString(3), r.getString(4), r.getLong(5), r.getBoolean(6)),
                    entity);
            update("DELETE FROM transit WHERE id=?", entity);
            if (!current(p, before))
                return null;
            if (flights.isEmpty() && token != null
                    && count("SELECT COUNT(*) FROM landed WHERE w=? AND x=? AND y=? AND z=? AND id=? AND token=? "
                             + "AND mat=?",
                               p.world, p.x, p.y, p.z, entity, token, material.name())
                            != 0)
                return null;
            MiningOrigin kind = MiningOrigin.UNKNOWN;
            boolean sampled = false;
            if (!flights.isEmpty()) {
                var f = flights.getFirst();
                if (f.epoch == epoch && f.token.equals(token) && f.material.equals(material.name())
                        && f.world.equals(p.world.toString())) {
                    kind = MiningOrigin.valueOf(f.kind);
                    sampled = f.sampled;
                }
            }
            markTransferred(p, kind, material, sampled);
            if (!flights.isEmpty() && token != null && flights.getFirst().token.equals(token))
                update("INSERT INTO landed VALUES(?,?,?,?,?,?,?)", p.world, p.x, p.y, p.z, entity, token,
                        material.name());
            return null;
        });
    }
    synchronized void abandon(UUID id) {
        update("DELETE FROM transit WHERE id=?", id);
    }
    synchronized void moved(List<Move> moves) {
        atomic(() -> {
            boolean[] sourceValid = new boolean[moves.size()], destinationValid = new boolean[moves.size()];
            for (int i = 0; i < moves.size(); i++) {
                var m = moves.get(i);
                sourceValid[i] = current(m.from, m.state);
                destinationValid[i] = current(m.to, m.destination);
            }
            for (int i = 0; i < moves.size(); i++)
                if (sourceValid[i]) {
                    var m = moves.get(i);
                    mark(m.from, MiningOrigin.DISTURBED, m.material);
                }
            for (int i = 0; i < moves.size(); i++)
                if (destinationValid[i]) {
                    var m = moves.get(i);
                    MiningOrigin kind = sourceValid[i] ? m.state.origin : MiningOrigin.UNKNOWN;
                    // A piston-built stone foundation cannot establish natural ground for a legacy find.
                    if (kind.eligible() && !LandscapeConfig.SUPPORTED.contains(m.material))
                        kind = MiningOrigin.DISTURBED;
                    markTransferred(m.to, kind, m.material, sourceValid[i] && m.state.sampled);
                }
            return null;
        });
    }
    synchronized void suspendHistory(UUID world, int cx, int cz) {
        update("UPDATE chunks SET kind='PENDING' WHERE w=? AND cx=? AND cz=? AND kind='HISTORY'", world, cx, cz);
        coverageCache.remove(new Area(world, cx, cz));
    }
    synchronized void clearPendingHistory(UUID world, int cx, int cz) {
        update("UPDATE chunks SET kind='UNKNOWN' WHERE w=? AND cx=? AND cz=? AND epoch=? AND kind='PENDING'",
                world, cx, cz, epoch);
        coverageCache.remove(new Area(world, cx, cz));
    }
    synchronized void imported(
            UUID world, int cx, int cz, Map<Pos, MiningOrigin> evidence, long cutoffEpoch, boolean certified) {
        if (cutoffEpoch != epoch)
            return;
        atomic(() -> {
            for (var e : evidence.entrySet()) {
                Pos p = e.getKey();
                if (cell(p) != null && cell(p).sampled)
                    mark(p, e.getValue(), Material.AIR);
                else
                    update("INSERT OR IGNORE INTO cells VALUES(?,?,?,?,?,'',?,1)", world, p.x, p.y, p.z,
                        e.getValue().name(), epoch);
            }
            unload(world, cx, cz);
            Pos first = new Pos(world, cx << 4, 0, cz << 4);
            if (certified && !coverage(first).equals("NATURAL"))
                covered(world, cx, cz, "HISTORY");
            else if (!certified)
                clearPendingHistory(world, cx, cz);
            return null;
        });
    }
    @Override
    public synchronized void close() throws SQLException {
        if (closed)
            return;
        try {
            awaitCommit();
            if (healthy)
                update("UPDATE meta SET dirty=0 WHERE id=1");
        } finally {
            closed = true;
            healthy = false;
            commitWorker.shutdown();
            connection.close();
        }
    }
}
