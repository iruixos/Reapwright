# Reapwright 2.4.3

![Reapwright 2.4.3 Release](https://raw.githubusercontent.com/iruixos/Reapwright/a6aecb058997ad93e12d11ce003b891c6f078e83/assets/releases/reapwright-2.4.3.png)

This main build targets Java 25 and Paper 26.4.1 build 88 beta. It follows published 2.3.2 and the local 2.4.2 build. Use the earlier compatible build on Paper 26.3.

## Before upgrading

Stop Paper and back up the world, player data and Reapwright folder together. Replace the old JAR with `reapwright-2.4.3.jar`. Keep the existing data folder. Run one Reapwright JAR at a time.

**Landscaping is exclusive to beta.** Main leaves its files untouched and has no Landscaping listeners, recipes, commands, permissions, journal protection or history tracking. Store any pilot journals safely before switching. Edits made under main create a history gap for a future beta. Keep a matched backup before returning to beta.

## Changes

- Mature crops no longer show a false blocked-harvest warning when Paper sends a denied follow-up to the same click. Replanting protects customized items and safely handles fixed-size drop collections.
- Harvest area selection reuses its search buffers. Tree inspection avoids repeated block reads and skips unsupported trunks early. Mining avoids unnecessary tool and history lookups.
- Composter deposits honor interaction denials, Paper compost events and the full composter’s ripening period. A queued hopper payment checks its source again.
- Tree Feller checks the complete work area before scheduling and takes a fresh reading of WorldGuard regions before execution. Crops and cooking pots also use fresh permission checks. Incomplete harvests skip replanting, bonus loot and cleanup. Delayed cleanup rechecks the player, permissions and settings.
- Non-destructive explosions leave Mining origins unchanged. Rejected configuration loads retain working settings and report the files to check.
- Maven supplies the plugin version and config headers. The release check compares the proposed tag, JAR, branch and source.

Tree Feller, Mining bonuses and Hearthkeeper remain opt-in. Test Tree Feller on a backup before enabling it in protected worlds. An interruption after world changes begin can still leave part of a tree behind.
