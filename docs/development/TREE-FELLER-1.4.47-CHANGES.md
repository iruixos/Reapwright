# Reapwright 1.4.47-dev — Mangrove moss carpet attachments

- Includes naturally present `MOSS_CARPET` directly above a selected Mangrove tree’s harvested leaves, logs, or removable non-muddy roots.
- Does not target moss carpet resting on terrain, retained muddy-root-to-mud replacements, or neighbouring trees.
- Uses the existing attachment verification and harvest/drop pipeline so carpet cleanup is tied to a successful tree harvest, not a general chunk sweep.
- Preserves all existing 1.4.46-dev species logic, loot tables, sapling rates and delayed leaf/vine cleanup.

## Validation
- Source inspection and ZIP/YAML sanity checks only. Full Paper 26.3/Java 25 compilation and in-game validation are not available here.
