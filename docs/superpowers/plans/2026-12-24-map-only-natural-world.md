# Map-only natural world implementation plan

> **For agentic workers:** execute task-by-task with TDD; keep all work on the map-only branch.

**Goal:** Replace the running simulation with a smooth, natural 3D map and no residents, AI or buildings.

**Architecture:** Add pure Java deterministic geography and verify river topology independently. Render terrain and natural decoration through 48 persistent static chunks in a dedicated OpenGL ES 2.0 view; launch that view directly instead of constructing the simulation renderer.

**Tech Stack:** Java 17, Android OpenGL ES 2.0, JUnit 4.13.2.

**Spec:** `docs/superpowers/specs/2026-12-24-map-only-design.md`

## Global Constraints
- Android app stays native Java/OpenGL ES 2.0; no WebView or Godot.
- Keep applicationId `ru.epoch.magicworld.preview.v07`, versionCode 70 and versionName `0.7.0-preview`.
- Do not change main, Sagodel branch or existing simulation code outside this map-only launch path.

## Review Focus
- Camera frustum near/far clipping at minimum and maximum zoom.
- Water/land seams at chunk borders.
- Old preview installations retain the same package and preferences; this map-only screen must not read or write simulation saves.
- EGL context recreation must rebuild VBOs without leaking or drawing empty buffers.
- Touch pointer-up transitions must not jump the camera.

---

### Task 1: Deterministic geography and river topology

**Files:**
- Create: `1000_lives_android/app/src/main/java/ru/epoch/magicworld/MapGeography.java`
- Test: `1000_lives_android/app/src/test/java/ru/epoch/magicworld/MapGeographyTest.java`

**Produces:** `MapGeography.mainRiverCenterline()`, `tributaryCenterline()`, `lakes()`, `terrainHeight(x,z)`, and `biomeAt(x,z)`.

- [ ] Add failing tests for river simplicity, single tributary mouth, lake clearance, terrain relief, biome variety and 8 × 6 chunk constants.
- [ ] Run `gradle --no-daemon -p 1000_lives_android testDebugUnitTest`; confirm compilation fails because MapGeography is absent.
- [ ] Implement MapGeography with sampled cubic Bezier river centerlines, fixed seed, distance-based channel carving, smooth low-frequency terrain and irregular biome regions.
- [ ] Run the full unit suite; all tests pass.

### Task 2: Dedicated static map renderer

**Files:**
- Create: `1000_lives_android/app/src/main/java/ru/epoch/magicworld/TerrainMapView.java`

**Consumes:** MapGeography APIs from Task 1.

- [ ] Build a terrain grid of 128 × 72 cells in 8 × 6 chunks.
- [ ] Bake shaded terrain, tree silhouettes, bushes, flowers, stones and rocks into one static VBO per chunk; upload each chunk once per GL context.
- [ ] Build a separate static river/lake mesh with bank geometry and no self-crossing polylines.
- [ ] Extract frustum planes from the view-projection matrix and skip chunks outside the camera.
- [ ] Implement one-finger pan and two-finger yaw/pinch; no zoom buttons.
- [ ] Keep frame loop free of mesh generation, random generation and simulation updates.

### Task 3: Map-only app entry point

**Files:**
- Modify: `1000_lives_android/app/src/main/java/ru/epoch/magicworld/MainActivity.java`
- Modify: `1000_lives_android/app/src/main/AndroidManifest.xml`
- Modify: `.github/workflows/1000-lives-android.yml`

- [ ] Launch only TerrainMapView; remove resident panels, AI/simulation controls and building/settlement UI.
- [ ] Do not instantiate WorldView, ResidentAI, resource nodes or saved simulation state.
- [ ] Add the map-only branch to the Android build workflow.
- [ ] Run `gradle --no-daemon -p 1000_lives_android testDebugUnitTest` and `assembleDebug`.
- [ ] Verify the uploaded APK artifact belongs to this branch/commit and inspect its package metadata.
