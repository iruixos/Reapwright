# Reapwright 1.4.48-dev — Mangrove side-attached vines

- Mangrove harvesting now selects `VINE` blocks attached to the NORTH, SOUTH, EAST or WEST faces of the selected tree's logs and foliage, not solely vines directly beneath a selected block.
- Follows each recognized hanging vine column downwards (bounded to 64 blocks), without flood-filling sideways into adjacent tree canopies.
- Existing nearest-trunk ownership checks, limited scan regions, propagule detection, moss carpet collection, and orphan leaf/vine cleanup remain in place.
- Leaves vines on unrelated supports and neighbouring trees outside the selected ownership scope alone.
- No config or bonus-loot changes.

**Testing required:** full Java 25 / Paper 26.3 compilation and in-game verification have not been performed. Test dense and isolated Mangroves, especially vines supported by overlapping canopies. Pre-existing floating vines are only removed when the existing delayed orphan scan determines they lack support.
