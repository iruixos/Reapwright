# Reapwright 1.4.71-dev — Chat notice cooldown

- Added per-player, per-message 10-second repeat suppression for Tree Feller skip notices.
- Added deduplication for uneven 2×2 replant warnings with a stable message key, avoiding duplicate explanations for each planting site.
- Config: `tree-feller.message-repeat-cooldown-seconds: 10` (clamped to 0–60; 0 disables).
- Different warnings and clickable axe-break offers remain unaffected.
- No changes to tree detection, drops, protection hooks, durability, or replant behavior.
- Source-level checks only; full JDK 25 Maven build and live tests outstanding.
