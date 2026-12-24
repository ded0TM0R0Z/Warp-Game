# Living-agent rendering contract

The simulation owns authoritative world coordinates and movement decisions. Rendering must not write back to agent positions.

## Residents

After advancing `ResidentSimulationCore`, read its interpolation factor once per rendered frame:

```java
float alpha = residentSimulation.interpolationAlpha();
float x = resident.renderX(alpha);
float z = resident.renderZ(alpha);
float heading = resident.renderHeadingRadians(alpha);
```

- Use `renderX`, `renderZ`, and `renderHeadingRadians` for drawing.
- Keep `x()`, `z()`, and `headingRadians()` for AI, collision, and simulation logic.
- `headingRadians()` is `atan2(deltaZ, deltaX)`: zero points along world +X, positive angles turn toward world +Z.
- Convert that world heading to the model's forward axis in the renderer. Do not infer direction from the camera.

## Wildlife

After `WildlifeSimulation.update(...)`, use the same interpolation alpha for all wildlife instances:

```java
float alpha = wildlife.interpolationAlpha();
float x = wildlife.renderX(index);
float z = wildlife.renderZ(index);
float heading = wildlife.renderHeading(index);
```

Predator render accessors are `predatorRenderX(index)`, `predatorRenderZ(index)`, and `predatorRenderHeading(index)`.

## Timing rules

- Read interpolation alpha once after the simulation update, then use it consistently for every agent in that frame.
- Do not render raw simulation coordinates at the slower map redraw cadence; that reintroduces visible stepping even when the simulation itself runs at 30 Hz.
- Do not rotate a walking model independently of its movement heading. Apply the heading to the model's yaw, with only the fixed offset required by the model's local forward axis.
- The interpolation is shortest-arc for angles, so crossing from +pi to -pi does not cause a full spin.
