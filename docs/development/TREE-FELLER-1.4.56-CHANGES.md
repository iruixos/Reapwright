# Reapwright 1.4.56-dev — Nether fungus Nylium restoration

- Replanting a harvested huge Crimson or Warped fungus now accepts an original base of either matching Nylium or Netherrack.
- If the original substrate was Netherrack, restores **only the block beneath the selected fungus base** to the matching Crimson/Warped Nylium when the fungus can be replanted.
- Replanting still consumes a Crimson/Warped Fungus from harvested items or the permitted inventory fallback. No free planting item is created.
- Records the original substrate during inspection and skips planting if it changes before the planting transaction.
- On a placement error, rolls back the newly placed fungus and any repaired Nylium.
- No changes to neighbouring-fungus isolation, loot tables, sapling rates, or other tree species.

**Caveat:** Restoring the substrate to Nylium is an intentional Reapwright quality-of-life behaviour and not vanilla block behaviour. Neither in-game testing nor a full Java 25/Paper build was completed in this environment.
