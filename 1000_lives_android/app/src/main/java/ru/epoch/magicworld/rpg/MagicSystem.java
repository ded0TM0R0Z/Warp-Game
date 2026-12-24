package ru.epoch.magicworld.rpg;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Three learnable active skills; cooldowns are tracked per character runtime. */
public final class MagicSystem {
    public enum Skill { WIND_SPIRIT, EARTHEN_RIFT, CHAIN_LIGHTNING }
    public static final class Spell {
        public final Skill skill; public final String name; public final int manaCost, basePower, cooldownMs, targets;
        private Spell(Skill skill,String name,int manaCost,int basePower,int cooldownMs,int targets){
            this.skill=skill;this.name=name;this.manaCost=manaCost;this.basePower=basePower;this.cooldownMs=cooldownMs;this.targets=targets;
        }
    }
    public static final class CastResult {
        public final boolean success; public final String reason; public final int damage; public final int targetsHit;
        private CastResult(boolean success,String reason,int damage,int targetsHit){
            this.success=success;this.reason=reason;this.damage=damage;this.targetsHit=targetsHit;
        }
    }
    private static final Map<Skill,Spell> SPELLS;
    static {
        Map<Skill,Spell> spells=new LinkedHashMap<>();
        spells.put(Skill.WIND_SPIRIT,new Spell(Skill.WIND_SPIRIT,"Дух ветра",8,12,3500,1));
        spells.put(Skill.EARTHEN_RIFT,new Spell(Skill.EARTHEN_RIFT,"Земляной разлом",18,28,9000,3));
        spells.put(Skill.CHAIN_LIGHTNING,new Spell(Skill.CHAIN_LIGHTNING,"Цепная молния",24,22,12000,4));
        SPELLS=Collections.unmodifiableMap(spells);
    }
    private final Map<Skill,Long> readyAt=new LinkedHashMap<>();
    private final Map<Skill,Integer> ranks=new LinkedHashMap<>();
    public static Spell getSpell(Skill skill){return SPELLS.get(skill);}
    public static Map<Skill,Spell> getAllSpells(){return SPELLS;}
    public int getRank(Skill skill){Integer rank=ranks.get(skill);return rank==null?0:rank;}
    public boolean learn(Skill skill,RpgCharacter character){
        if(skill==null||character==null||getRank(skill)>0||character.getUnspentSkillPoints()<1)return false;
        if(!character.spendSkillPoint())return false;
        ranks.put(skill,1);
        return true;
    }
    public boolean upgrade(Skill skill,RpgCharacter character){
        int rank=getRank(skill);
        if(character==null||rank<1||rank>=5||character.getUnspentSkillPoints()<1)return false;
        if(!character.spendSkillPoint())return false;
        ranks.put(skill,rank+1);
        return true;
    }
    public long getRemainingCooldown(Skill skill,long nowMs){
        if(nowMs<0)return 0;
        return Math.max(0,(readyAt.containsKey(skill)?readyAt.get(skill):0L)-nowMs);
    }
    public CastResult cast(Skill skill,RpgCharacter caster,int targetsHit,long nowMs){
        Spell spell=SPELLS.get(skill);
        if(spell==null||caster==null)return new CastResult(false,"Некорректное заклинание",0,0);\n        if(!caster.isAlive())return new CastResult(false,"Персонаж не может колдовать в бессознательном состоянии",0,0);
        int rank=getRank(skill);
        if(rank==0)return new CastResult(false,"Навык не изучен",0,0);
        if(nowMs<0)return new CastResult(false,"Некорректное время",0,0);
        if(getRemainingCooldown(skill,nowMs)>0)return new CastResult(false,"Навык перезаряжается",0,0);
        if(targetsHit<1||targetsHit>spell.targets)return new CastResult(false,"Недопустимое число целей",0,0);
        if(!caster.spendMana(spell.manaCost))return new CastResult(false,"Недостаточно маны",0,0);
        long cooldownEnd=nowMs>Long.MAX_VALUE-spell.cooldownMs?Long.MAX_VALUE:nowMs+spell.cooldownMs;
        readyAt.put(skill,cooldownEnd);
        int damage=spell.basePower+(rank-1)*spell.basePower/2+caster.spellPower();
        return new CastResult(true,"Успешно",damage,targetsHit);
    }
    public void restoreRank(Skill skill,int rank){
        if(skill==null)return;
        int safeRank=Math.max(0,Math.min(5,rank));
        if(safeRank==0)ranks.remove(skill);else ranks.put(skill,safeRank);
    }
    public void restoreCooldowns(){readyAt.clear();}
}
