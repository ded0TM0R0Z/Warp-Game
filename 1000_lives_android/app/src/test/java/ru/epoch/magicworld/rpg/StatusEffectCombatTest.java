package ru.epoch.magicworld.rpg;

import org.junit.Test;
import java.util.Random;
import static org.junit.Assert.*;

public class StatusEffectCombatTest {
    @Test public void attackUsesFocusGuardAndExposureModifiers() {
        RpgCharacter attacker = new RpgCharacter();
        RpgCharacter defender = new RpgCharacter();
        StatusEffectSystem effects = new StatusEffectSystem();
        assertTrue(effects.apply(attacker, StatusEffectSystem.Type.FOCUS, 10, 5000, 0, 0));
        assertTrue(effects.apply(defender, StatusEffectSystem.Type.GUARD, 2, 5000, 0, 0));
        assertTrue(effects.apply(defender, StatusEffectSystem.Type.EXPOSED, 100, 5000, 0, 0));

        CombatSystem combat = new CombatSystem(new Random(1));
        CombatSystem.Result result = combat.attack(
                new CombatSystem.Fighter("attacker", attacker, 0, 0),
                new CombatSystem.Fighter("defender", defender, 0, 0),
                effects, 1000);

        assertEquals(26, result.damage);
        assertEquals(defender.maxHealth() - 26, defender.getCurrentHealth());
    }

    @Test public void periodicDamageIsAppliedBeforeAttackAndCanStopDeadFighter() {
        RpgCharacter attacker = new RpgCharacter();
        RpgCharacter defender = new RpgCharacter();
        defender.damage(95);
        StatusEffectSystem effects = new StatusEffectSystem();
        assertTrue(effects.apply(defender, StatusEffectSystem.Type.POISON, 5, 2000, 1000, 0));
        CombatSystem combat = new CombatSystem(new Random(1));
        CombatSystem.Result result = combat.attack(
                new CombatSystem.Fighter("attacker", attacker, 0, 0),
                new CombatSystem.Fighter("defender", defender, 0, 0),
                effects, 1000);
        assertEquals(0, result.damage);
        assertFalse(defender.isAlive());
        assertTrue(result.defeated);
    }

    @Test public void invalidSimulationTimeDoesNotConsumeRandomOrApplyAttack() {
        RpgCharacter attacker = new RpgCharacter();
        RpgCharacter defender = new RpgCharacter();
        StatusEffectSystem effects = new StatusEffectSystem();
        CombatSystem combat = new CombatSystem(new Random(1));
        CombatSystem.Result result = combat.attack(
                new CombatSystem.Fighter("attacker", attacker, 0, 0),
                new CombatSystem.Fighter("defender", defender, 0, 0),
                effects, -1);
        assertEquals(0, result.damage);
        assertEquals(defender.maxHealth(), defender.getCurrentHealth());
    }
}
