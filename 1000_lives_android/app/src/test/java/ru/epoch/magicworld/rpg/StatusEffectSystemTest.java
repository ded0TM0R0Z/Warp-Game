package ru.epoch.magicworld.rpg;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class StatusEffectSystemTest {
    @Test public void poisonTicksOnlyWhenSimulationTimeAdvancesAndExpires() {
        RpgCharacter character = new RpgCharacter();
        StatusEffectSystem effects = new StatusEffectSystem();
        assertTrue(effects.apply(character, StatusEffectSystem.Type.POISON, 7, 3000, 1000, 0));
        assertTrue(effects.advance(999).isEmpty());
        List<StatusEffectSystem.TickResult> first = effects.advance(2000);
        assertEquals(1, first.size());
        assertEquals(2, first.get(0).ticksApplied);
        assertEquals(14, first.get(0).amountApplied);
        assertEquals(86, character.getCurrentHealth());
        try {
            first.clear();
            fail("Tick result collection must be immutable");
        } catch (UnsupportedOperationException expected) {
            assertEquals(2, first.get(0).ticksApplied);
        }
        effects.advance(3000);
        assertFalse(effects.has(character, StatusEffectSystem.Type.POISON));
        assertEquals(79, character.getCurrentHealth());
    }

    @Test public void refreshingEffectExtendsDurationAndKeepsStrongerMagnitude() {
        RpgCharacter character = new RpgCharacter();
        StatusEffectSystem effects = new StatusEffectSystem();
        assertTrue(effects.apply(character, StatusEffectSystem.Type.REGENERATION, 4, 2000, 1000, 0));
        assertTrue(effects.apply(character, StatusEffectSystem.Type.REGENERATION, 2, 4000, 1000, 1000));
        character.damage(50);
        effects.advance(3000);
        assertEquals(62, character.getCurrentHealth());
        assertTrue(effects.has(character, StatusEffectSystem.Type.REGENERATION));
        effects.advance(5000);
        assertFalse(effects.has(character, StatusEffectSystem.Type.REGENERATION));
    }

    @Test public void modifiersAreIndependentAndRemovedOnExpiry() {
        RpgCharacter character = new RpgCharacter();
        StatusEffectSystem effects = new StatusEffectSystem();
        assertTrue(effects.apply(character, StatusEffectSystem.Type.FOCUS, 8, 1000, 0, 0));
        assertTrue(effects.apply(character, StatusEffectSystem.Type.WEAKNESS, 3, 1000, 0, 0));
        assertTrue(effects.apply(character, StatusEffectSystem.Type.GUARD, 5, 1000, 0, 0));
        assertTrue(effects.apply(character, StatusEffectSystem.Type.EXPOSED, 140, 1000, 0, 0));
        assertEquals(5, effects.getAttackModifier(character));
        assertEquals(5, effects.getDefenseModifier(character));
        assertEquals(100, effects.getDamageTakenPercent(character));
        effects.advance(1000);
        assertEquals(0, effects.getAttackModifier(character));
        assertEquals(0, effects.getDefenseModifier(character));
        assertEquals(0, effects.getDamageTakenPercent(character));
    }

    @Test public void immutableSnapshotsExposeRemainingDurationForUi() {
        RpgCharacter character = new RpgCharacter();
        StatusEffectSystem effects = new StatusEffectSystem();
        assertTrue(effects.apply(character, StatusEffectSystem.Type.FOCUS, 9, 5000, 0, 1000));
        List<StatusEffectSystem.EffectSnapshot> snapshots = effects.getActiveEffects(character, 2500);
        assertEquals(1, snapshots.size());
        assertEquals(StatusEffectSystem.Type.FOCUS, snapshots.get(0).type);
        assertEquals(9, snapshots.get(0).magnitude);
        assertEquals(3500L, snapshots.get(0).remainingMs);
        try {
            snapshots.clear();
            fail("Snapshot collection must be immutable");
        } catch (UnsupportedOperationException expected) {
            assertEquals(9, effects.getMagnitude(character, StatusEffectSystem.Type.FOCUS));
        }
        assertTrue(effects.getActiveEffects(character, 7000).isEmpty());
    }

    @Test public void timeAwareQueriesIgnoreExpiredModifiersWithoutAdvance() {
        RpgCharacter character = new RpgCharacter();
        StatusEffectSystem effects = new StatusEffectSystem();
        assertTrue(effects.apply(character, StatusEffectSystem.Type.FOCUS, 8, 1000, 0, 0));
        assertTrue(effects.apply(character, StatusEffectSystem.Type.WEAKNESS, 3, 1000, 0, 0));
        assertTrue(effects.apply(character, StatusEffectSystem.Type.GUARD, 5, 1000, 0, 0));
        assertTrue(effects.apply(character, StatusEffectSystem.Type.EXPOSED, 40, 1000, 0, 0));

        assertEquals(5, effects.getAttackModifier(character, 999));
        assertEquals(5, effects.getDefenseModifier(character, 999));
        assertEquals(40, effects.getDamageTakenPercent(character, 999));
        assertTrue(effects.has(character, StatusEffectSystem.Type.FOCUS, 999));

        assertEquals(0, effects.getAttackModifier(character, 1000));
        assertEquals(0, effects.getDefenseModifier(character, 1000));
        assertEquals(0, effects.getDamageTakenPercent(character, 1000));
        assertEquals(0, effects.getMagnitude(character, StatusEffectSystem.Type.FOCUS, 1000));
        assertFalse(effects.has(character, StatusEffectSystem.Type.FOCUS, 1000));
        assertTrue(effects.has(character, StatusEffectSystem.Type.FOCUS));
    }

    @Test public void invalidPeriodicConfigurationIsRejected() {
        StatusEffectSystem effects = new StatusEffectSystem();
        RpgCharacter character = new RpgCharacter();
        assertFalse(effects.apply(character, StatusEffectSystem.Type.POISON, 5, 1000, 0, 0));
        assertFalse(effects.apply(character, StatusEffectSystem.Type.FOCUS, 5, 1000, 100, 0));
        assertFalse(effects.apply(character, StatusEffectSystem.Type.BURN, 5, 1000, 100, -1));
    }

    @Test public void damageOverTimeCanDefeatAndManaRegenerationRestoresMana() {
        RpgCharacter victim = new RpgCharacter();
        victim.damage(95);
        StatusEffectSystem effects = new StatusEffectSystem();
        assertTrue(effects.apply(victim, StatusEffectSystem.Type.BURN, 3, 2000, 1000, 0));
        List<StatusEffectSystem.TickResult> ticks = effects.advance(1000);
        assertFalse(ticks.get(0).defeated);
        ticks = effects.advance(2000);
        assertTrue(ticks.get(0).defeated);

        RpgCharacter mage = new RpgCharacter();
        mage.spendMana(20);
        assertTrue(effects.apply(mage, StatusEffectSystem.Type.MANA_REGENERATION, 5, 2000, 1000, 0));
        effects.advance(2000);
        assertEquals(30, mage.getCurrentMana());
    }

    @Test public void largeTickCountsAndExtremeTimeDoNotOverflow() {
        RpgCharacter character = new RpgCharacter();
        character.damage(50);
        StatusEffectSystem effects = new StatusEffectSystem();
        assertTrue(effects.apply(character, StatusEffectSystem.Type.REGENERATION,
                Integer.MAX_VALUE, Long.MAX_VALUE, 1, Long.MAX_VALUE - 10));
        effects.advance(Long.MAX_VALUE);
        assertEquals(character.maxHealth(), character.getCurrentHealth());
    }

    @Test public void regenerationCannotReviveACharacterAfterDeath(){
        RpgCharacter character=new RpgCharacter();
        StatusEffectSystem effects=new StatusEffectSystem();
        assertTrue(effects.apply(character,StatusEffectSystem.Type.REGENERATION,20,5000,1000,0));
        character.damage(Integer.MAX_VALUE);
        assertFalse(effects.apply(character,StatusEffectSystem.Type.REGENERATION,5,5000,1000,0));
        assertTrue(effects.advance(3000).isEmpty());
        assertFalse(character.isAlive());
        assertFalse(effects.has(character,StatusEffectSystem.Type.REGENERATION));
    }

    @Test public void regenerationCannotReviveAfterAnotherEffectKillsDuringSameAdvance(){
        RpgCharacter character=new RpgCharacter();
        character.damage(95);
        StatusEffectSystem effects=new StatusEffectSystem();
        assertTrue(effects.apply(character,StatusEffectSystem.Type.POISON,5,3000,1000,0));
        assertTrue(effects.apply(character,StatusEffectSystem.Type.REGENERATION,20,3000,1000,0));
        List<StatusEffectSystem.TickResult> results=effects.advance(1000);
        assertEquals(1,results.size());
        assertTrue(results.get(0).defeated);
        assertFalse(character.isAlive());
        assertFalse(effects.has(character,StatusEffectSystem.Type.REGENERATION));
    }
}
