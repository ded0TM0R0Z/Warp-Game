package ru.epoch.magicworld.rpg;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.IdentityHashMap;
import java.util.Set;

/** Deterministic combat rules when supplied with a seeded Random instance. */
public final class CombatSystem {
    public static final class Fighter {
        public final String id;
        public final RpgCharacter character;
        public final int bonusAttack, bonusDefense;
        public Fighter(String id,RpgCharacter character,int bonusAttack,int bonusDefense){
            if(id==null||id.trim().isEmpty()||character==null)throw new IllegalArgumentException("Fighter identity and character are required");
            this.id=id;this.character=character;this.bonusAttack=Math.max(0,bonusAttack);this.bonusDefense=Math.max(0,bonusDefense);
        }
    }
    public static final class SpellCombatResult {
        public final boolean success;
        public final String reason;
        public final int totalDamage;
        public final List<Result> targetResults;
        private SpellCombatResult(boolean success,String reason,int totalDamage,List<Result> results){
            this.success=success;this.reason=reason;this.totalDamage=totalDamage;
            this.targetResults=Collections.unmodifiableList(new ArrayList<>(results));
        }
    }
    public static final class Result {
        public final int damage; public final boolean critical, dodged, defeated;
        private boolean experienceClaimed;
        private final RpgCharacter attacker;
        private Result(int damage,boolean critical,boolean dodged,boolean defeated,RpgCharacter attacker){
            this.damage=damage;this.critical=critical;this.dodged=dodged;this.defeated=defeated;
            this.attacker=attacker;
        }
    }
    private final Random random;
    public CombatSystem(){this(new Random());}
    public CombatSystem(Random random){if(random==null)throw new IllegalArgumentException("Random is required");this.random=random;}

    public static Fighter withEquipment(String id,RpgCharacter character,Equipment equipment){
        return new Fighter(id,character,equipment==null?0:equipment.getAttackBonus(),
            equipment==null?0:equipment.getDefenseBonus());
    }

    public Result attack(Fighter attacker,Fighter defender){
        return attack(attacker,defender,null,0L);
    }

    /**
     * Resolves a physical attack with active status modifiers. Advancing effects
     * first guarantees that expired buffs and due periodic damage are processed
     * before hit chance and damage are calculated.
     */
    public Result attack(Fighter attacker,Fighter defender,StatusEffectSystem effects,long nowMs){
        if(attacker==null||defender==null||attacker.character==defender.character
                ||!attacker.character.isAlive()||!defender.character.isAlive())
            return new Result(0,false,false,false,null);
        if(effects!=null){
            if(nowMs<0)return new Result(0,false,false,false,null);
            effects.advance(nowMs);
            if(!attacker.character.isAlive()||!defender.character.isAlive())
                return new Result(0,false,false,false,null);
        }
        int dodgeChance=defender.character.evasionPercent();
        if(random.nextInt(100)<dodgeChance)return new Result(0,false,true,false,attacker.character);
        int attackModifier=effects==null?0:effects.getAttackModifier(attacker.character);
        int defenseModifier=effects==null?0:effects.getDefenseModifier(defender.character);
        int vulnerability=effects==null?0:effects.getDamageTakenPercent(defender.character);
        long raw=Math.max(1L,(long)attacker.character.physicalDamage()+attacker.bonusAttack+attackModifier);
        boolean critical=random.nextInt(100)<attacker.character.criticalChancePercent();
        if(critical)raw=Math.min(Integer.MAX_VALUE,(long)Math.ceil(raw*1.75));
        long mitigation=Math.max(0L,(long)defender.character.armor()+defender.bonusDefense+defenseModifier);
        long damage=Math.max(1L,raw-mitigation);
        damage=Math.min(Integer.MAX_VALUE,damage*(100L+vulnerability)/100L);
        int applied=(int)damage;
        defender.character.damage(applied);
        return new Result(applied,critical,false,!defender.character.isAlive(),attacker.character);
    }

    /** Casts once, then applies the returned per-target damage to living targets in list order. */
    public SpellCombatResult castSpell(MagicSystem magicSystem,MagicSystem.Skill skill,Fighter attacker,
                                       List<Fighter> targets,long nowMs){
        return castSpell(magicSystem,skill,attacker,targets,nowMs,null);
    }

    public SpellCombatResult castSpell(MagicSystem magicSystem,MagicSystem.Skill skill,Fighter attacker,
                                       List<Fighter> targets,long nowMs,StatusEffectSystem effects){
        if(magicSystem==null||attacker==null||targets==null)
            return new SpellCombatResult(false,"Некорректные данные",0,Collections.<Result>emptyList());
        if(effects!=null){
            if(nowMs<0)return new SpellCombatResult(false,"Некорректное время",0,Collections.<Result>emptyList());
            effects.advance(nowMs);
            if(!attacker.character.isAlive())
                return new SpellCombatResult(false,"Персонаж не может колдовать",0,Collections.<Result>emptyList());
        }
        MagicSystem.Spell spell=MagicSystem.getSpell(skill);
        if(spell==null)return new SpellCombatResult(false,"Некорректное заклинание",0,Collections.<Result>emptyList());
        List<Fighter> validTargets=new ArrayList<>();
        Set<RpgCharacter> seenCharacters=Collections.newSetFromMap(
                new IdentityHashMap<RpgCharacter,Boolean>());
        for(Fighter target:targets){
            if(target!=null&&target.character!=attacker.character&&target.character.isAlive()
                    &&seenCharacters.add(target.character)&&validTargets.size()<spell.targets)
                validTargets.add(target);
        }
        if(validTargets.isEmpty())
            return new SpellCombatResult(false,"Нет доступных целей",0,Collections.<Result>emptyList());
        MagicSystem.CastResult cast=magicSystem.cast(skill,attacker.character,validTargets.size(),nowMs);
        if(!cast.success)
            return new SpellCombatResult(false,cast.reason,0,Collections.<Result>emptyList());
        List<Result> results=new ArrayList<>();
        long total=0;
        for(Fighter target:validTargets){
            Result result=castDamage(attacker,target,cast.damage,0,effects);
            results.add(result);
            total=Math.min(Integer.MAX_VALUE,total+result.damage);
        }
        return new SpellCombatResult(true,"Успешно",(int)total,results);
    }

    public Result castDamage(Fighter attacker,Fighter defender,int spellPower,int defensePierce){
        return castDamage(attacker,defender,spellPower,defensePierce,null);
    }

    public Result castDamage(Fighter attacker,Fighter defender,int spellPower,int defensePierce,
                             StatusEffectSystem effects){
        if(attacker==null||defender==null||attacker.character==defender.character
                ||!attacker.character.isAlive()||!defender.character.isAlive())
            return new Result(0,false,false,false,null);
        int attackModifier=effects==null?0:effects.getAttackModifier(attacker.character);
        int defenseModifier=effects==null?0:effects.getDefenseModifier(defender.character);
        int vulnerability=effects==null?0:effects.getDamageTakenPercent(defender.character);
        long mitigation=Math.max(0L,(long)defender.character.armor()+defender.bonusDefense
                +defenseModifier-Math.max(0,defensePierce));
        long raw=Math.max(1L,(long)spellPower+attackModifier);
        long damage=Math.max(1L,raw-mitigation);
        damage=Math.min(Integer.MAX_VALUE,damage*(100L+vulnerability)/100L);
        int applied=(int)damage;
        defender.character.damage(applied);
        return new Result(applied,false,false,!defender.character.isAlive(),attacker.character);
    }

    /** Awards caller-defined encounter XP only when the supplied attack actually defeated its target. */
    public int awardExperienceForDefeat(Fighter victor,Result result,int experienceReward){
        if(victor==null||result==null||!result.defeated||result.attacker!=victor.character
                ||experienceReward<=0)return 0;
        synchronized(result){
            if(result.experienceClaimed)return 0;
            result.experienceClaimed=true;
        }
        return victor.character.addExperience(experienceReward);
    }
}
