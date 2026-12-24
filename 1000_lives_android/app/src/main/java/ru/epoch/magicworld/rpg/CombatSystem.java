package ru.epoch.magicworld.rpg;

import java.util.Random;

/** Deterministic combat rules when supplied with a seeded Random instance. */
public final class CombatSystem {
    public static final class Fighter {
        public final String id;
        public final RpgCharacter character;
        public final int bonusAttack, bonusDefense;
        public Fighter(String id,RpgCharacter character,int bonusAttack,int bonusDefense){
            if(id==null||character==null)throw new IllegalArgumentException("Fighter identity and character are required");
            this.id=id;this.character=character;this.bonusAttack=bonusAttack;this.bonusDefense=bonusDefense;
        }
    }
    public static final class Result {
        public final int damage; public final boolean critical, dodged, defeated;
        private Result(int damage,boolean critical,boolean dodged,boolean defeated){
            this.damage=damage;this.critical=critical;this.dodged=dodged;this.defeated=defeated;
        }
    }
    private final Random random;
    public CombatSystem(){this(new Random());}
    public CombatSystem(Random random){if(random==null)throw new IllegalArgumentException("Random is required");this.random=random;}

    public Result attack(Fighter attacker,Fighter defender){
        if(attacker==null||defender==null||!attacker.character.isAlive()||!defender.character.isAlive())
            return new Result(0,false,false,defender!=null&&!defender.character.isAlive());
        int dodgeChance=defender.character.evasionPercent();
        if(random.nextInt(100)<dodgeChance)return new Result(0,false,true,false);
        boolean critical=random.nextInt(100)<attacker.character.criticalChancePercent();
        int raw=Math.max(1,attacker.character.physicalDamage()+attacker.bonusAttack);
        if(critical)raw=(int)Math.ceil(raw*1.75);
        int mitigated=Math.max(1,raw-defender.character.armor()-defender.bonusDefense);
        defender.character.damage(mitigated);
        return new Result(mitigated,critical,false,!defender.character.isAlive());
    }

    public Result castDamage(Fighter attacker,Fighter defender,int spellPower,int defensePierce){
        if(attacker==null||defender==null||!attacker.character.isAlive()||!defender.character.isAlive())
            return new Result(0,false,false,defender!=null&&!defender.character.isAlive());
        int damage=Math.max(1,spellPower+attacker.character.spellPower()-Math.max(0,defender.character.armor()-Math.max(0,defensePierce)));
        defender.character.damage(damage);
        return new Result(damage,false,false,!defender.character.isAlive());
    }
}
