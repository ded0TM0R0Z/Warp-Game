# Player progression and first-person RPG

## Attribute development

- Attribute development is action-based and runs on real elapsed time, not accelerated world time.
- Walking through the world grants endurance: one point per 60 seconds of actual movement outside endurance sites. At an eligible endurance site, its multiplier shortens the interval.
- Every deliberate unarmed strike, including a strike into empty air, grants one strength point. A 900 ms anti-spam interval prevents button-mashing exploits. Strength sites multiply the gain after their stat requirement is met.
- Sitting meditation grants one wisdom point every 30 seconds, restores mana every 2 seconds, and grants one intelligence point every 3 minutes. Wisdom sites accelerate meditation according to their multiplier.
- Attribute gains display a compact notification at the top center of the screen for about 2.2 seconds.
- Zone requirements are intentionally long-term milestones: strength 100 / 500 / 1,500; endurance 100 / 400 / 1,000 / 2,500; wisdom 50 / 300 / 1,200.
- Zone multipliers: strength ×2 / ×5 / ×10; endurance ×2 / ×4 / ×8 / ×15; wisdom ×2 / ×7 / ×18.
- Training progress is calculated using real time. Leaving a site starts the existing 60-second rest period. Site geometry remains owned by the map/world branch.

## Derived attributes

- Endurance is the primary source of maximum health: `100 + endurance * 15`.
- Strength is the primary source of physical damage: `5 + strength * 3 + dexterity / 4`.
- Wisdom is the primary source of mana: `40 + wisdom * 12 + intelligence * 2 + magic * 2`.
- Spell power uses wisdom, intelligence and magic: `4 + wisdom * 2 + intelligence + magic * 2`.

## Combat, magic, inventory, death and respawn

- Two persistent hotbar slots can be assigned only to learned spells.
- Actual target lookup and damage application remain with the living-world combat adapter; this branch does not create duplicate NPC or monster health/AI systems.
- Resource harvesting uses the existing inventory and resource nodes.
- Reaching zero health opens the death overlay. Respawning restores health and mana without resetting earned attributes, level, inventory or learned skills.
- All new players and respawns use the shared forest spawn point.

## Explicit exclusions

- Do not add nonexistent doors or interactive objects.
- Do not implement swimming.
- Do not add a separate object collision or resident AI system.
