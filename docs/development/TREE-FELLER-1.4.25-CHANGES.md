# Reapwright 1.4.25-dev — Connected Vanilla Tree Clusters

- Adds grounded-trunk anchor discovery and shared same-species harvesting.
- Connected natural trunks share a deduplicated log/foliage/attachment harvest.
- Each identified grounded tree receives its own captured planting footprint and replant result.
- Ambiguous overlapping 2×2 trunk bases and unmatched grounded columns remain hard stops.
- Larger bounded cluster limits may be configured under `tree-feller.detection.connected-structures`.
- Mushroom-cluster handling from 1.4.24 is unchanged.

## Development limitations

This is experimental, not compiled or runtime-verified. Mixed-material tree clusters
are not merged (e.g., oak + dark oak); detection only follows one log material.
CoreProtect, WorldGuard and bee nest integrations remain unimplemented and block
experimental felling as before. Player structures can sometimes resemble natural
trunks; test only in disposable worlds. This revision does not implement atomic
rollback, per-tree reward rolls, or per-tree durability safeguards.
