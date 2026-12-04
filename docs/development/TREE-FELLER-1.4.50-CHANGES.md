# Tree Feller 1.4.50-dev — Mangrove branch and orphan-vine follow-up

- Enable the existing delayed orphan-leaf/vine cleanup for successfully felled Mangroves. It had been excluded by the `!exotic` guard, leaving unsupported vines after the immediate harvest.
- Add a conservative two-pass reconciliation for detached Mangrove branch logs embedded within foliage already assigned to the selected tree. Candidates require nearby previously selected logs, at least three nearby selected leaves, an elevated position, and ownership against detected competing trunks.
- Limit detached-branch additions to 32 and never acquire separate tall grounded trunk columns.
- Keep all original per-species loot, sapling rates, replant logic, and existing config settings.

## Testing / limitations

This is a heuristic: disconnected logs have no persistent native tree ID. Test with neighbouring Mangroves before deploying on a production world. Logs farther than four blocks from the selected structure, or ambiguous candidates, remain untouched. The existing orphan cleanup only scans a bounded area after a successful harvest and does not remove arbitrary unattached logs.

No full Java 25 Maven compilation or Paper runtime test has been performed in this environment.
