# Reapwright 1.4.33-dev — Jungle attachment budget fix

- Fixes a classification-dependent attachment limit: Jungle trees now use the configured `giant-jungle` vine/cocoa budgets even when an irregular 2x2 trunk is classified as 1x1.
- Defaults: 512 vines, 128 cocoa pods, 64-block hanging chains. The combined attachment ceiling is derived from vine + cocoa budgets (640 by default).
- Other tree species retain the existing generic attachment limit.
- No changes to tree ownership, log/leaf harvest planning, or scan authorization.
- Still experimental and not runtime-tested against Paper 26.3.
