# Reapwright 1.4.59-dev — Bee Nests and Creaking Hearts

- Recognize selected-tree natural Bee Nests and natural Creaking Hearts as special harvest blocks, rather than rejecting the entire tree.
- Bee Nests drop Silk Touch-equivalent nest items using captured hive block state, preserving the honey state. If sedated by campfire smoke, stored bees are retained; otherwise resident bees are released before removing the nest. Nearby bees with a matching hive location are considered within 12 blocks, up to three occupants.
- Without smoke, each associated bee has a 25% aggression chance; with smoke, zero intentional aggression.
- A natural Creaking Heart is harvested via Bukkit's normal block-break operation to trigger Creaking removal and Minecraft's Silk Touch / Fortune loot table. Natural Heart experience is explicitly awarded at 20–24 XP in Survival.
- Special blocks are owned by and prevalidated with the selected tree; player-placed Creaking Hearts are not automatically removed.
- No changes to tree connectivity, leaf selection, sapling rates, bonus-loot probabilities or Nether replanting.

## Important validation limits

- **Not yet tested on a live Paper 26.3 server**. In particular, test serialization of resident bees and honey into Bee Nest item block-state meta, Creaking lifecycle effects, nearby bee associations and item/XP quantities in a disposable world.
- The wider WorldGuard/CoreProtect safety gate is still in place. Do not enable automatic harvesting in protected production areas until those integrations are implemented.
- Transactional rollback on a failed special block operation is not yet implemented; no guarantee of atomic rollback across blocks.
