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
        assertFalse("A poison tick is not a killing blow by the attacker", result.defeated);
        assertEquals(0, combat.awardExperienceForDefeat(
                new CombatSystem.Fighter("attacker", attacker, 0, 0), result, 500));
    }

    @Test public void spellDamageUsesFocusGuardAndExposureModifiers() {
        RpgCharacter caster = new RpgCharacter();
        RpgCharacter target = new RpgCharacter();
        caster.addExperience(RpgCharacter.experienceRequired(1));
        MagicSystem magic = new MagicSystem();
        assertTrue(magic.learn(MagicSystem.Skill.WIND_SPIRIT, caster));
        StatusEffectSystem effects = new StatusEffectSystem();
        assertTrue(effects.apply(caster, StatusEffectSystem.Type.FOCUS, 10, 5000, 0, 0));
        assertTrue(effects.apply(target, StatusEffectSystem.Type.GUARD, 2, 5000, 0, 0));
        assertTrue(effects.apply(target, StatusEffectSystem.Type.EXPOSED, 100, 5000, 0, 0));

        CombatSystem.SpellCombatResult result = new CombatSystem(new Random(1)).castSpell(
                magic, MagicSystem.Skill.WIND_SPIRIT,
                new CombatSystem.Fighter("caster", caster, 0, 0),
                java.util.Collections.singletonList(new CombatSystem.Fighter("target", target, 0, 0)),
                1000, effects);

        assertTrue(result.success);
        assertEquals(48, result.totalDamage);
        assertEquals(target.maxHealth() - 48, target.getCurrentHealth());
    }

    @Test public void multiTargetSpellDamageTotalSaturatesInsteadOfOverflowing() {
        RpgCharacter caster = new RpgCharacter();
        caster.addExperience(RpgCharacter.experienceRequired(1));
        MagicSystem magic = new MagicSystem();
        assertTrue(magic.learn(MagicSystem.Skill.CHAIN_LIGHTNING, caster));
        RpgCharacter one = new RpgCharacter();
        RpgCharacter two = new RpgCharacter();
        RpgCharacter three = new RpgCharacter();
        RpgCharacter four = new RpgCharacter();
        StatusEffectSystem effects = new StatusEffectSystem();
        assertTrue(effects.apply(caster, StatusEffectSystem.Type.FOCUS,
                Integer.MAX_VALUE, 5000, 0, 0));
        for (RpgCharacter target : new RpgCharacter[] {one, two, three, four}) {
            assertTrue(effects.apply(target, StatusEffectSystem.Type.EXPOSED, 100, 5000, 0, 0));
        }

        CombatSystem.SpellCombatResult result = new CombatSystem(new Random(1)).castSpell(
                magic, MagicSystem.Skill.CHAIN_LIGHTNING,
                new CombatSystem.Fighter("caster", caster, 0, 0),
                java.util.Arrays.asList(
                        new CombatSystem.Fighter("one", one, 0, 0),
                        new CombatSystem.Fighter("two", two, 0, 0),
                        new CombatSystem.Fighter("three", three, 0, 0),
                        new CombatSystem.Fighter("four", four, 0, 0)),
                1000, effects);

        assertTrue(result.success);
        assertEquals(4, result.targetResults.size());
        assertEquals(Integer.MAX_VALUE, result.totalDamage);
    }

    @Test public void alreadyDefeatedTargetCannotProduceASecondKillReward() {
        RpgCharacter attacker = new RpgCharacter();
        RpgCharacter target = new RpgCharacter();
        target.damage(Integer.MAX_VALUE);
        CombatSystem combat = new CombatSystem(new Random(1));
        CombatSystem.Fighter victor = new CombatSystem.Fighter("attacker", attacker, 0, 0);
        CombatSystem.Result result = combat.castDamage(
                victor, new CombatSystem.Fighter("target", target, 0, 0), 100, 0);
        assertEquals(0, result.damage);
        assertFalse(result.defeated);
        assertEquals(0, combat.awardExperienceForDefeat(victor, result, 500));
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
