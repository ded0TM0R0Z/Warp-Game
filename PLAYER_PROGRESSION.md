# Player progression and first-person RPG

## Player camera and presentation

- Switching between the map camera and first-person camera is animated on the render thread.
- The player world position is preserved while the camera rises away from the character; the player avatar remains visible in map view.
- First-person movement uses a fixed-base joystick, swipe look, jump and uphill grade limits.
- First-person view includes visible empty hands. Equipment rendering can replace the empty-hand pose as weapon models become available.
- The player sheet opens in the center of the screen. A character preview is shown on the left; overview, attributes, inventory and magic skills are on the right.
- The player sheet is available in both map and first-person modes.
- Attribute points can be spent directly from the stats tab; weapon and armor items can be equipped from inventory; learned magic skills can be learned/upgraded in the skills tab.
- Equipped weapons appear in the first-person hand overlay; unarmed characters keep both empty hands visible.

## Attribute model

- Endurance is the primary source of maximum health: `100 + endurance * 15`.
- Strength is the primary source of physical damage: `5 + strength * 3 + dexterity / 4`.
- Wisdom is the primary source of mana: `40 + wisdom * 12 + intelligence * 2 + magic * 2`.
- Spell power uses wisdom, intelligence and magic: `4 + wisdom * 2 + intelligence + magic * 2`.
- Sustained meditation also develops intelligence at a slower interval.
- Attribute-point upgrades and action-based training use the same derived-stat formulas.

## Action-based progression

- Strength locations require five deliberate strike actions for one strength increase.
- Endurance locations train automatically while the player remains inside the zone.
- If endurance is below the location's danger requirement, each completed interval damages health instead of granting endurance.
- Meditation restores mana over time and increases wisdom; sustained meditation also increases intelligence. Wisdom training is faster at wisdom locations when the character meets the site's minimum wisdom requirement.
- Training locations have minimum attribute gates. Entering an endurance site without the required endurance causes health damage instead of attribute progress.
- Training-site XP is capped at 240 per visit, with a 60-second rest period after leaving a site.
- Training uses the deterministic locations from `AttributeTrainingZones`; their geometry remains owned by the map/world branch.

## Combat and magic

- Two persistent hotbar slots can be assigned only to learned spells; long-press a slot to change its spell.
- Casting uses the existing mana and cooldown system and calculates spell damage.
- Actual target lookup and damage application are waiting for the living-world combat adapter in issue #51. The RPG branch does not create duplicate NPC or monster health/AI systems.
- The physical strike action trains strength at strength locations; applying player damage to living targets uses the same pending adapter.

## Resource harvesting

- Visible generated trees and fallen logs provide wood.
- Visible rocks and desert rocks provide stone.
- Visible ore veins provide copper ore.
- The player must be close to a resource and use the harvest action; a short first-person hand action plays on harvesting and training strikes.
- Items are added to the player's existing slot- and weight-limited inventory.
- A failed inventory pickup rolls the resource amount back.
- Remaining resource amounts are stored locally so harvested trees, rocks and ore veins stay depleted after reload.
- Visual depletion and collision removal are handed off to the map/graphics owner in issue #50; the RPG branch does not duplicate the renderer or collision engine.

## Death and respawn

- Reaching zero health opens a dedicated death overlay.
- Respawning restores health and mana without resetting earned attributes, level, inventory or learned skills.
- All new players and respawns use the shared deterministic forest spawn point in `PlayerSpawnPoint`.

## Explicit exclusions

- Do not add doors or other nonexistent interactive objects.
- Do not implement swimming.
- Do not add a separate object collision or resident AI system.
