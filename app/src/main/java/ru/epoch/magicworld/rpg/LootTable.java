package ru.epoch.magicworld.rpg;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Data-driven loot rolls; enemy definitions can supply their own immutable tables. */
public final class LootTable {
    public static final class DropRule {
        public final String itemId;
        public final int minimumQuantity,maximumQuantity,chancePercent;
        public DropRule(String itemId,int minimumQuantity,int maximumQuantity,int chancePercent){
            if(ItemCatalog.get(itemId)==null||minimumQuantity<1||maximumQuantity<minimumQuantity
                    ||maximumQuantity>10000||chancePercent<0||chancePercent>100)
                throw new IllegalArgumentException("Invalid loot rule");
            this.itemId=itemId;
            this.minimumQuantity=minimumQuantity;
            this.maximumQuantity=maximumQuantity;
            this.chancePercent=chancePercent;
        }
    }

    public static final class Drop {
        public final Item item;
        public final int quantity;
        private Drop(Item item,int quantity){this.item=item;this.quantity=quantity;}
    }

    public static final class GrantResult {
        public final int acceptedQuantity;
        public final List<Drop> remainder;
        private GrantResult(int acceptedQuantity,List<Drop> remainder){
            this.acceptedQuantity=acceptedQuantity;
            this.remainder=Collections.unmodifiableList(new ArrayList<>(remainder));
        }
    }

    private final List<DropRule> rules;
    public LootTable(List<DropRule> rules){
        if(rules==null||rules.size()>64)throw new IllegalArgumentException("Invalid loot table");
        List<DropRule> copy=new ArrayList<>();
        for(DropRule rule:rules){
            if(rule==null)throw new IllegalArgumentException("Loot rules cannot be null");
            copy.add(rule);
        }
        this.rules=Collections.unmodifiableList(copy);
    }

    public List<Drop> roll(Random random){
        if(random==null)throw new IllegalArgumentException("Random source is required");
        List<Drop> result=new ArrayList<>();
        for(DropRule rule:rules){
            if(rule.chancePercent==0||random.nextInt(100)>=rule.chancePercent)continue;
            int range=rule.maximumQuantity-rule.minimumQuantity+1;
            int quantity=rule.minimumQuantity+(range==1?0:random.nextInt(range));
            result.add(new Drop(ItemCatalog.get(rule.itemId),quantity));
        }
        return Collections.unmodifiableList(result);
    }

    /** Adds as much as fits and returns all uncollected quantities without discarding them. */
    public static GrantResult grant(List<Drop> drops,Inventory inventory){
        if(drops==null||inventory==null)throw new IllegalArgumentException("Loot grant arguments are required");
        int acceptedTotal=0;
        List<Drop> remainder=new ArrayList<>();
        for(Drop drop:drops){
            if(drop==null||drop.item==null||drop.quantity<1)continue;
            int accepted=inventory.add(drop.item,drop.quantity);
            acceptedTotal+=accepted;
            if(accepted<drop.quantity)remainder.add(new Drop(drop.item,drop.quantity-accepted));
        }
        return new GrantResult(acceptedTotal,remainder);
    }
}
