# Reapwright 1.4.60-dev — Bee Nest and Beehive enchantment behavior

- Tree-attached **Bee Nests** and **Beehives** are treated as special structures during harvest.
- **Silk Touch:** drops the original nest or hive item with captured block-state data (honey and resident bees); does not release resident bees. Outdoors bees whose hive location matches the harvested block, within a 12-block search, become angry at the initiating player.
- **Without Silk Touch:** releases resident bees, drops 1–3 Honeycombs (no hive item), and makes both released residents and linked nearby bees aggressive toward the initiating player.
- Campfire smoke does not suppress this feature's retaliation rules. No random 25% aggression checks and no capture of outdoor bees into the item.
- Bee anger lasts at least 600 ticks (30 seconds); bees that have already stung cannot attack again.
- This replaces the earlier 1.4.59-dev behaviour. Creaking Hearts and all other Tree Feller functionality remain unchanged.

## Validation still required

- Test both materials with and without Silk Touch, with active residents and nearby linked bees, with/without smoke. In particular, confirm restored item contains bees when placed again.
- This is a source change pending full Java 25/Paper 26.3 compilation and live validation. Existing protection/audit-plugin gate remains in effect; partial transactional rollback is not implemented.
