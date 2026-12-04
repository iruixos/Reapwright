# Reapwright 1.4.40-dev — Uneven 2×2 replanting notice

- If a harvested 2×2 tree cannot be replanted because its four trunk-base positions have mismatched Y coordinates (`UNEVEN_2X2_BASE`), the player who felled it receives a private, plain-language explanation in chat.
- Original ground blocks are not flattened or moved.
- Technical replanting result is preserved for troubleshooting.
- No changes to detection, felling, drops, Domino, or leaf cleanup.
