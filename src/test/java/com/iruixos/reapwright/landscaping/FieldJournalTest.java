package com.iruixos.reapwright.landscaping;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.UUID;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class FieldJournalTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final JavaPlugin plugin = mock(JavaPlugin.class);
    private final Player player = mock(Player.class);
    private final PlayerInventory inventory = mock(PlayerInventory.class);
    private final UUID owner = UUID.randomUUID();
    private final UUID copy = UUID.randomUUID();

    @Before public void setup() {
        when(plugin.namespace()).thenReturn("reapwright");
        when(player.getUniqueId()).thenReturn(owner);
        when(player.isOnline()).thenReturn(true);
        when(player.getInventory()).thenReturn(inventory);
    }

    @Test public void noRecoveryWorkForPlayersWithoutClaims() {
        var db = mock(LandStore.class);
        when(db.healthy()).thenReturn(true);
        var journal = new FieldJournal(plugin, db, () -> null);
        clearInvocations(db);
        journal.recover(player);
        verifyNoInteractions(db, inventory);
    }

    @Test public void restartRecognizesAnAlreadyDeliveredBookEvenWithFullInventory() throws Exception {
        var path = folder.getRoot().toPath().resolve("field.sqlite");
        try (var db = new LandStore(path)) {
            db.update("INSERT INTO recoveries VALUES(?,?,?,'delivering')",copy,owner,"Explorer");
        }
        try (var db = new LandStore(path)) {
            var journal = new FieldJournal(plugin, db, () -> null);
            when(inventory.firstEmpty()).thenReturn(-1);
            when(inventory.getContents()).thenReturn(new ItemStack[36]);
            journal.recover(player);
            assertEquals(1,db.count("SELECT COUNT(*) FROM recoveries WHERE state='delivering'"));
            var pdc = mock(PersistentDataContainer.class);
            var book = mock(ItemStack.class);
            var meta = mock(BookMeta.class);
            when(book.getType()).thenReturn(Material.WRITTEN_BOOK);
            when(book.hasItemMeta()).thenReturn(true);
            when(book.getItemMeta()).thenReturn(meta);
            when(meta.getPersistentDataContainer()).thenReturn(pdc);
            var versionKey = new NamespacedKey(plugin,"field_journal_version");
            var ownerKey = new NamespacedKey(plugin,"field_journal_owner");
            var copyKey = new NamespacedKey(plugin,"field_journal_copy");
            when(pdc.getOrDefault(versionKey,PersistentDataType.INTEGER,0)).thenReturn(1);
            when(pdc.get(ownerKey,PersistentDataType.STRING)).thenReturn(owner.toString());
            when(pdc.get(copyKey,PersistentDataType.STRING)).thenReturn(copy.toString());
            when(inventory.getContents()).thenReturn(new ItemStack[]{book});
            journal.recover(player);
            journal.recover(player);
            assertEquals(1,db.count("SELECT COUNT(*) FROM recoveries WHERE state='returned'"));
            verify(player,times(1)).saveData();
            verify(inventory,never()).setItem(anyInt(),any());
        }
    }
}
