# Reapwright 1.4.30-dev — Grounded-column veto removal

- Removed GroundedCompletenessGuard and both pre-/post-scheduling rejection calls.
- Removed obsolete grounded-completeness configuration.
- ConnectedTreePlanner now ignores unmatched grounded columns for *planting anchor* selection instead of refusing a validated log harvest. Such logs still participate in the harvest when the inspector included them.
- If no reliable planting anchor exists, harvesting is allowed and the replant message explicitly reports skipped planting. No saplings are generated.
- Kept inspector tree detection, hard scan limits, chunk and block revalidation, sensitive block checks, WorldGuard/CoreProtect experimental restrictions, and unsupported bee-nest restrictions.

**Note:** this deliberately removes the safeguard against omitted lower columns, so incomplete tree harvesting remains possible if the main inspector misses logs. Test in a disposable world and use backups. This is not a claim that every vanilla tree is fully detected or that production auditing/protection is implemented.
