# Reapwright 1.4.55-dev — Mangrove root-triggered harvesting

- Allow a player to initiate Mangrove Tree Feller by breaking either `MANGROVE_ROOTS` or `MUDDY_MANGROVE_ROOTS` using the existing eligible axe and permission checks.
- Follow a bounded face-connected root network to identify candidate `MANGROVE_LOG` trunks without loading chunks; check at most six distinct trunk candidates.
- Accept only a uniquely identified, fully validated Mangrove whose planned attachments contain the exact root broken. If no trunk can be established, or the roots may belong to multiple trees, defer to normal vanilla root breaking.
- Preserve the existing single-tree planner, neighbouring-tree ownership checks, root-to-Mud conversions, waterlogging handling, replanting, loot, leaf/vine cleanup, and all other species.
- No new user-facing configuration options.

## Testing notes

Test `MANGROVE_ROOTS` and `MUDDY_MANGROVE_ROOTS` on isolated trees and shared-root thickets. Ensure rejected roots break normally, and no two trees are harvested from one root. Full Paper 26.3 Java 25 runtime validation is still required.
