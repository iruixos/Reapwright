# Reapwright 1.4.41-dev — Per-species loot and sapling rates

- Separated `tree-feller.sapling-drops` (per harvested natural leaf) from `tree-feller.bonus-loot.trees` (per successfully felled tree).
- Default base planting item rates: 7.5% for normal saplings (including Jungle and Azalea variants); 2.5% for Mangrove propagules.
- Controlled sapling rolls replace only the relevant natural sapling entry in the calculated vanilla leaf drop collection; other items (sticks, apples, etc.) are preserved. Unconfigured rates retain vanilla behavior.
- Fortune I/II/III scales configured base planting item rates 1.25x/1.667x/2x (clamped at 100%). Silk Touch keeps vanilla drops.
- Generated planting items remain available for existing automatic replanting before surplus is dropped.
- Bonus loot tables now correspond to tree species. No Overworld/Nether global fallback is applied; migrate old custom reward entries to `bonus-loot.trees`.
- The normal 1.4.40-dev harvesting scope and 2x2 uneven-terrain notice are preserved.

**Existing installations:** Bukkit does not rewrite saved `config.yml`. Copy new sections into your current file; old `overworld`/`nether` reward sections no longer participate in bonus rolls. Mangrove and Nether fungi are shown in config for completeness, but Tree Feller's supported species list in this development build still excludes these forms, so their tables are inactive pending harvesting support.

**Validation note:** Full Java 25/Paper API Maven compilation and in-game integration tests still required.
