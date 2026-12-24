# Map-only phase design

## Intent
Replace the current simulation scene with a dedicated natural-world map prototype. The current launch path constructs 100 residents, initializes AI and resource reservation grids, and draws dynamic actors. That work is irrelevant to the requested map-first iteration and makes it harder to diagnose rendering cost.

## Goals
- Show only natural geography: rolling terrain, two clean waterways (one trunk and one tributary), two separate lakes, forests, meadows, wetlands, shrubs, flowers, stones and rock clusters.
- Keep the river network topologically clean: no self-intersections, no crossing between waterways except the tributary mouth, and no lakes intersecting the river network.
- Remove residents, AI, resource simulation, camps, tents, ruins and other buildings from the running app.
- Improve visual depth with smooth relief, slope-aware lighting and natural biome variation; do not use a noisy grass texture.
- Keep rendering smooth on Realme 14 using a compact world, 8 × 6 static chunks, one-time CPU mesh generation and persistent GPU buffers.
- Preserve touch navigation: one finger pans; two fingers rotate and pinch-zoom. No on-screen plus/minus controls.

## Non-goals
This phase does not include inhabitants, simulation, buildings, combat, resources or world progression. Existing simulation code may remain in the repository but must not be instantiated or referenced by the launched map screen.

## Architecture
A pure Java MapGeography class owns deterministic river curves, lake placements, biome classification and terrain height. A separate TerrainMapView creates a 128 × 72 terrain grid split into 48 static chunks; each chunk uploads one interleaved vertex buffer once and is drawn only when its bounding sphere intersects the camera frustum. Water is built into a small number of static buffers and drawn after terrain. Vegetation and rocks are baked into the chunk buffers, rather than represented as per-frame Java draw calls.

## Visual decisions
Use a 384 × 216 world. Build a single smooth main river and one tributary with an exact shared mouth. Use muted natural greens and ochres, a few rolling hills and two mountain areas, irregular forest patches, and dense but selective forest silhouettes. Grass blades are small localized accents, not a continuous noisy carpet.
