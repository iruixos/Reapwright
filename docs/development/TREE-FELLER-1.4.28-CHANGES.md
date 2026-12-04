# Reapwright 1.4.28-dev — Grounded trunk recovery (experimental)

- Separate bounded vertical tree scan height from horizontal canopy radius; tall trees clicked near the top can now be inspected down to their bases.
- During inspection, before tree classification and harvest planning, search near the lowest discovered logs for actual grounded 3-high columns. Recover a column only if its log run physically connects to the selected log component.
- Include recovered logs in the normal species, foliage, attachment, trunk-anchor, and drop planning pipeline.
- Retain finite log-count, horizontal-radius and unloaded-chunk hard stops.
- Keep the final completeness guard as a last-resort protection when a connected lower component still could not be planned.

## Verification scope

ZIP format and source-level structural checks only. Java 25/Maven build and Paper 26.3 runtime tests were not available in this environment. Behaviour remains experimental. WorldGuard/CoreProtect and bee-nest integrations remain unfinished.
