# Reapwright 1.4.65-dev — release-candidate preparation

- Fixed axe wear: one independent Unbreaking roll per log/stem actually removed (not leaves, attachments or snow). Pre-roll occurs before any tree modification and prevents spending the last durability point.
- Preserved Silk Touch, Fortune, Mending/XP, crop hoe wear and bonus-loot behavior; no changes to tree detection or special-block harvesting.
- Updated stale comments in default `config.yml` (current bee rules and Mangrove 1% rate), `plugin.yml` description, and replaced outdated README claims with current features and candid release risks.
- **Deferred**: partial-harvest transactional rollback and live WorldGuard/CoreProtect testing.
- Validation: static source/config/archive checks only in the authoring environment. Compile with JDK 25 and perform server tests before production use.
