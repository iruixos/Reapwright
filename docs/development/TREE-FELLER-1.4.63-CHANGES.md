# 1.4.63-dev — WorldGuard & CoreProtect integration (experimental)

- No longer disables Tree Feller solely because WorldGuard or CoreProtect is installed.
- WorldGuard 7: checks build permissions for every planned removal, special block, replant location and substrate; checks again immediately before asynchronous execution. Respects WorldGuard bypass.
- CoreProtect API v13: logs successful log, leaf, snow, attachment and special-block removals, replanting placements, and Nylium/mud/water conversions with player attribution. Logs delayed orphan-vine removals and leaf block-data changes.
- Delayed cleanup jobs are attributed to the initiating player and do not mutate blocks in WorldGuard-protected areas.
- WorldGuard or CoreProtect API failure disables automated harvesting (fail closed).

## Limitations requiring validation
- Integration has not been compiled against the full Paper 26.3/Java 25 dependency graph or runtime-tested.
- No atomic rollback after a mid-transaction exception; CoreProtect logging is best-effort and not a database transaction. User should test rollback of a single isolated tree before production.
- Preflight checks WorldGuard region build flags; other plugins cancelling individual synthetic break events are not emulated. Replant planting positions are checked but unusual physics changes may affect other blocks.
- CoreProtect API methods may be already logging some original break actions from other event listeners; check for duplicate records when testing.
- All automated changes are on the main server thread; Folia remains unsupported.
- Region checks account for explicit WorldGuard BLOCK_BREAK and BLOCK_PLACE rules, as well as BUILD and bypass.
