package com.iruixos.reapwright.landscaping;

import com.iruixos.reapwright.mining.MiningOrigin;
import org.bukkit.Material;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.Assert.*;

public class DeferredCommitTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final LandStore.Pos pos = new LandStore.Pos(UUID.randomUUID(), 0, 60, 0);
    private Path file() {
        return folder.getRoot().toPath().resolve("field.sqlite");
    }
    private long independentRead(String sql) throws Exception {
        try (var reader = DriverManager.getConnection("jdbc:sqlite:" + file());
                var statement = reader.createStatement(); var row = statement.executeQuery(sql)) {
            assertTrue(row.next());
            return row.getLong(1);
        }
    }
    private static ThreadFactory heldWorker(CountDownLatch release) {
        return work -> Thread.ofPlatform().daemon().unstarted(() -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            work.run();
        });
    }

    @Test
    public void cachedSpendIsImmediateAndOtherTransactionsFollowTheDurableCommit() throws Exception {
        var release = new CountDownLatch(1);
        try (var db = new LandStore(file(), heldWorker(release))) {
            try {
                db.covered(pos.world(), 0, 0, "NATURAL");
                var original = db.state(pos, Material.SAND, false);
                var owner = Thread.currentThread();
                var commit = db.commitLater(() -> {
                    assertSame(owner, Thread.currentThread());
                    assertTrue(db.atomic(() -> db.spend(pos, Material.SAND, original)));
                    db.update("INSERT INTO awards(id) VALUES('pending')");
                });
                assertFalse(commit.isDone());
                assertEquals(0, independentRead("SELECT COUNT(*) FROM awards"));
                assertEquals(0, independentRead("SELECT COUNT(*) FROM cells"));
                var cached = CompletableFuture.supplyAsync(() -> db.state(pos, Material.SAND, false));
                assertEquals(MiningOrigin.DISTURBED, cached.get(5, TimeUnit.SECONDS).origin());
                assertFalse(db.current(pos, original));

                var started = new CountDownLatch(1);
                var following = CompletableFuture.supplyAsync(() -> {
                    started.countDown();
                    return db.atomic(() -> db.count("SELECT COUNT(*) FROM awards"));
                });
                assertTrue(started.await(5, TimeUnit.SECONDS));
                assertThrows(TimeoutException.class, () -> following.get(100, TimeUnit.MILLISECONDS));
                release.countDown();
                commit.get(5, TimeUnit.SECONDS);
                assertEquals(1, following.get(5, TimeUnit.SECONDS).longValue());
                assertEquals(1, independentRead("SELECT COUNT(*) FROM cells WHERE kind='DISTURBED'"));
                assertEquals(1, independentRead("SELECT COUNT(*) FROM awards"));
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    public void closeWaitsEvenWhenTheCallerCancelsItsNotification() throws Exception {
        var release = new CountDownLatch(1);
        try (var db = new LandStore(file(), heldWorker(release))) {
            try {
                assertTrue(db.commitLater(() -> db.mark(pos, MiningOrigin.PLACED, Material.DIRT)).cancel(false));
                var close = CompletableFuture.runAsync(() -> {
                    try {
                        db.close();
                    } catch (java.sql.SQLException e) {
                        throw new CompletionException(e);
                    }
                });
                assertThrows(TimeoutException.class, () -> close.get(100, TimeUnit.MILLISECONDS));
                assertEquals(1, independentRead("SELECT dirty FROM meta"));
                release.countDown();
                close.get(5, TimeUnit.SECONDS);
                assertEquals(0, independentRead("SELECT dirty FROM meta"));
                assertEquals(1, independentRead("SELECT COUNT(*) FROM cells WHERE kind='PLACED'"));
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    public void failedCommitRollsBackBothSpendAndAwardAndKeepsDirtyMarker() throws Exception {
        var db = new LandStore(file());
        try {
            db.update("PRAGMA foreign_keys=ON");
            db.update("CREATE TABLE owners(id INTEGER PRIMARY KEY)");
            db.update("CREATE TABLE required_owner(id INTEGER REFERENCES owners(id) DEFERRABLE INITIALLY DEFERRED)");
            var failed = db.commitLater(() -> {
                db.mark(pos, MiningOrigin.DISTURBED, Material.SAND);
                db.update("INSERT INTO awards(id) VALUES('pending')");
                db.update("INSERT INTO required_owner VALUES(1)");
            });
            assertThrows(CompletionException.class, failed::join);
            assertFalse(db.healthy());
            assertThrows(CompletionException.class, db::awaitCommit);
        } finally {
            assertThrows(CompletionException.class, db::close);
        }
        assertEquals(1, independentRead("SELECT dirty FROM meta"));
        assertEquals(0, independentRead("SELECT COUNT(*) FROM cells"));
        assertEquals(0, independentRead("SELECT COUNT(*) FROM awards"));
        try (var reopened = new LandStore(file())) {
            assertEquals(2, reopened.epoch());
            assertTrue(reopened.samplingBlocked(pos));
        }
    }

    @Test
    public void failedStagingNeverSubmitsAPartialTransaction() throws Exception {
        try (var db = new LandStore(file())) {
            assertThrows(IllegalStateException.class, () -> db.commitLater(() -> {
                db.mark(pos, MiningOrigin.DISTURBED, Material.SAND);
                db.commitLater(() -> db.update("INSERT INTO awards(id) VALUES('nested')"));
            }));
            assertFalse(db.healthy());
            assertThrows(IllegalStateException.class, () -> db.state(pos, Material.SAND, false));
        }
        assertEquals(1, independentRead("SELECT dirty FROM meta"));
        assertEquals(0, independentRead("SELECT COUNT(*) FROM cells"));
        assertEquals(0, independentRead("SELECT COUNT(*) FROM awards"));
    }

    @Test
    public void failedStandaloneMarkPreservesTheLandingAndSuspendsTheLedger() throws Exception {
        try (var db = new LandStore(file())) {
            db.update("INSERT INTO landed VALUES(?,?,?,?,?,?,?)", pos.world(), pos.x(), pos.y(), pos.z(),
                    UUID.randomUUID(), "flight", "SAND");
            db.update("CREATE TRIGGER fail_mark BEFORE INSERT ON cells BEGIN SELECT RAISE(ABORT,'fixture'); END");
            assertThrows(IllegalStateException.class, () -> db.mark(pos, MiningOrigin.PLACED, Material.DIRT));
            assertFalse(db.healthy());
        }
        assertEquals(1, independentRead("SELECT COUNT(*) FROM landed"));
        assertEquals(0, independentRead("SELECT COUNT(*) FROM cells"));
        assertEquals(1, independentRead("SELECT dirty FROM meta"));
    }
}
