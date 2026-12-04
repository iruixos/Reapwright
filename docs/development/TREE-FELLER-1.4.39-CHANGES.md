# Reapwright 1.4.39-dev — Dark Oak / Pale Oak Isolation

- Preserves the 1.4.38 single-tree harvesting pipeline, leaf cleanup, and Domino configuration.
- Detects 2×2 grounded trunk columns on uneven terrain independently rather than requiring four logs at one Y coordinate.
- Deduplicates overlapping 2×2 candidate bases and uses base-centre distances to split ownership of physically touching log networks.
- Treats other grounded columns as possible tree boundaries, not additional harvesting targets.
- This is deliberately limited to Dark Oak and Pale Oak; ordinary Oak, Birch, Jungle, Spruce and other profiles retain the prior selection algorithm.

## Testing / limitations

This is a safety-oriented ownership heuristic, not a provenance system. Minecraft does not retain which tree generated each log. Very close intertwined 2×2 trees can still have ambiguous branch ownership. Test two touching Dark Oaks and Pale Oaks with Domino disabled. The detector should prefer leaving disputed branches rather than removing a neighbour's grounded trunk.
