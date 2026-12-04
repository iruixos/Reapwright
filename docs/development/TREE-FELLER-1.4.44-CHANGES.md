# Reapwright 1.4.44-dev — Orphaned Vine Cleanup

- Extend both delayed, bounded orphan-leaf passes to inspect `VINE` blocks in the felled tree region.
- Remove vines that no longer have valid solid side/overhead support or an upward chain to a supported vine.
- Preserve vines supported by neighbouring trees, foliage, or structures; fail closed when supporting chunks are unloaded or a vine chain exceeds the bounded search.
- Continue preserving persistent leaves and existing leaf-distance repair behaviour.
- Existing `tree-feller.orphan-leaf-cleanup` setting controls both checks. No new settings.
- Unsupported vines are physically removed (vines have no natural leaf-style decay state).
- Full Paper 26.3 / Java 25 Maven build and in-game testing still required.
