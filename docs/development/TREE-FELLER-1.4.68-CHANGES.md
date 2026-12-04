# Reapwright 1.4.68-dev

- Adds a single-use, player-specific, 15-second clickable durability-warning acknowledgement.
- Uses a revalidated tree harvest with WorldGuard/CoreProtect checks still enforced.
- Only logs up to the durability-breaking use are removed. The axe is removed from the hand on break; the remainder is preserved.
- Disables full-tree bonus loot, foliage harvest and replanting when the axe breaks before all planned logs are removed.
- Makes `/reapwright` executable by ordinary users for the secure acknowledgement subcommand; reload and debug remain permission-checked internally.
- Partial-harvest rollback and live protection testing remain deferred.
