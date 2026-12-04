# Reapwright 1.4.61-dev — Bee Nest honey preservation

- Fixed Silk Touch Bee Nest and Beehive harvesting so `honey_level` is preserved using Minecraft/Paper's normal block loot calculation, rather than relying on `BlockStateMeta` alone.
- Before removing the block, validates the calculated dropped hive's `BLOCK_DATA` honey level against the original world block. If it cannot be verified, leaves the block intact rather than dropping a nest with silently lost honey.
- Retains 1.4.60-dev's resident-bee behavior and nearby-bee aggression design. Runtime validation of item bee contents and honey levels is still required.
- No change to non-Silk Touch honeycomb behavior, tree detection, bonus loot, or configuration.

## Test matrix

1. Place/obtain natural Bee Nests at `honey_level=3` and `honey_level=5`, each with bees inside. Fell tree using a Silk Touch axe; verify item tooltip and honey after re-placement, as well as bee count.
2. Repeat with a Beehive at nonzero honey.
3. Repeat without Silk Touch, verifying honeycombs and aggressive released bees.
4. If a hive remains unbroken with Silk Touch, its normal calculated loot lacked verifiable honey state; collect server evidence rather than bypassing the safety check.

Compilation against Paper 26.3/Java 25 and runtime testing are not completed.
