# AION 0.46.7 — responsive decision loop
- Exact menu OCR with independent context skips duplicate crops; partial and ambiguous readings retain refinement, modal handling, two-frame validation, and original menu state machine.
- Confirmed menus no longer run the battlefield inference pipeline; menu polling is scheduled sooner while respecting Android screenshot cadence.
- Dyrroth's own ready/geometry-based combo planner has priority over generic opening basic attacks; retain recast verification, evasion, tower and action gates.
- Hero-specific PUCT uses 24 simulations (8 for a single legal action), sharing transitions and council scores between equivalent aim variants. Sequence forecasts are reused within each four-step search.
- Confirmed continuous combat movement replans within 420 ms. Long safe travel and finite movement diagnosis are unchanged.
- The signing workflow keeps certificate verification for persistent-signed builds. When unavailable, it emits a separately named TEST debug APK, not an upgrade-compatible release.
