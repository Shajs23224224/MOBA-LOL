# AION 0.39.0 — Perception and tracking
Follow-up to the section 2 audit roadmap: perception and advanced tracking.
- Predictive multi-target association with relative motion, mutual uniqueness, bounded history, and ambiguity rejection. Short occlusions break reward continuity; filtered speed informs the existing combat lead.
- Minimap self-ring disambiguation using temporal evidence, short-lived estimated self and opponent positions strictly separated from direct observations; navigation can search last-known enemy positions, never attack from an icon.
- Health bar geometry evidence reduces position drift as visible health shrinks.
- YOLO fusion associates boxes with current independent HUD bars; conflicting classes become non-actionable. No enemy can be invented from an unconfirmed detection.
- Online visual appearance is advisory for target ordering after current-screen corroboration; near-duplicate training/validation samples rejected. Existing checkpoint retained.
- Localized OCR ping telemetry alongside existing text interpretation; model and HUD signals remain distinct.
- Prior neural architecture, memory, and combat learning retained. No new external trained weights bundled; YOLO remains optional and requires a compatible model. No physical-device FPS or professional performance claims.
- Regression suite includes multi-target crossing, occlusion, velocity, map ambiguity/hint expiry, conflicting detector classes, near-duplicate validation, and metadata safety.
