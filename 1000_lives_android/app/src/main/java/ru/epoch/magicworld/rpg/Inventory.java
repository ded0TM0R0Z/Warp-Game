package ru.epoch.magicworld.rpg;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/** Slot- and weight-limited inventory with multiple stacks per item type. */
public final class Inventory {
    public static final class Stack {
        private final Item item;
        private int quantity;
        private Stack(Item item,int quantity){this.item=item;this.quantity=quantity;}
        public Item getItem(){return item;}
        public int getQuantity(){return quantity;}
    }

    private final int slotLimit;
    private final double weightLimit;
    private final List<Stack> stacks=new ArrayList<>();

    public Inventory(int slotLimit,double weightLimit){
        if(slotLimit<1||(Double.isNaN(weightLimit)||Double.isInfinite(weightLimit))||weightLimit<0)
            throw new IllegalArgumentException("Invalid inventory capacity");
        this.slotLimit=slotLimit;
        this.weightLimit=weightLimit;
    }

    public int getSlotLimit(){return slotLimit;}
    public double getWeightLimit(){return weightLimit;}
    public int getUsedSlots(){return stacks.size();}
    public double getCurrentWeight(){return currentWeightDecimal().doubleValue();}

    private BigDecimal currentWeightDecimal(){
        BigDecimal total=BigDecimal.ZERO;
        for(Stack stack:stacks){
            total=total.add(BigDecimal.valueOf(stack.item.getWeight())
                    .multiply(BigDecimal.valueOf(stack.quantity)));
        }
        return total;
    }
    public double getFreeWeight(){return Math.max(0,weightLimit-getCurrentWeight());}
    public int count(String itemId){
        if(itemId==null)return 0;
        long total=0;
        for(Stack stack:stacks)if(itemId.equals(stack.item.getId()))total+=stack.quantity;
        return (int)Math.min(Integer.MAX_VALUE,total);
    }
    public List<Stack> getStacks(){
        return Collections.unmodifiableList(new ArrayList<>(stacks));
    }

    /** Fills existing stacks first, then opens additional slots; returns the accepted quantity. */
    public int add(Item item,int quantity){
        if(item==null||quantity<=0)return 0;
        Item canonical=item;
        for(Stack stack:stacks){
            if(stack.item.getId().equals(item.getId())){
                canonical=stack.item;
                break;
            }
        }
        int weightCapacity=quantity;
        if(canonical.getWeight()>0){
            BigDecimal free=BigDecimal.valueOf(weightLimit).subtract(currentWeightDecimal());
            if(free.signum()<=0)return 0;
            BigDecimal possible=free.divide(BigDecimal.valueOf(canonical.getWeight()),
                    0,RoundingMode.FLOOR);
            weightCapacity=possible.min(BigDecimal.valueOf(quantity)).intValue();
        }
        int remaining=weightCapacity;
        for(Stack stack:stacks){
            if(remaining==0)break;
            if(!stack.item.getId().equals(canonical.getId()))continue;
            int room=canonical.getMaxStack()-stack.quantity;
            int accepted=Math.min(remaining,Math.max(0,room));
            stack.quantity+=accepted;
            remaining-=accepted;
        }
        while(remaining>0&&stacks.size()<slotLimit){
            int accepted=Math.min(remaining,canonical.getMaxStack());
            stacks.add(new Stack(canonical,accepted));
            remaining-=accepted;
        }
        return weightCapacity-remaining;
    }

    public boolean remove(String itemId,int quantity){
        if(itemId==null||quantity<=0||count(itemId)<quantity)return false;
        int remaining=quantity;
        Iterator<Stack> iterator=stacks.iterator();
        while(iterator.hasNext()&&remaining>0){
            Stack stack=iterator.next();
            if(!itemId.equals(stack.item.getId()))continue;
            int removed=Math.min(remaining,stack.quantity);
            stack.quantity-=removed;
            remaining-=removed;
            if(stack.quantity==0)iterator.remove();
        }
        return remaining==0;
    }

    public boolean contains(String itemId,int quantity){return quantity>0&&count(itemId)>=quantity;}

    /** Replaces all contents only when the complete source inventory fits. */
    public boolean replaceContents(Inventory source){
        if(source==null||source.getUsedSlots()>slotLimit||source.currentWeightDecimal().compareTo(BigDecimal.valueOf(weightLimit))>0)return false;
        List<Stack> replacement=new ArrayList<>();
        for(Stack value:source.stacks){
            if(value==null||value.item==null||value.quantity<1||value.quantity>value.item.getMaxStack())return false;
            replacement.add(new Stack(value.item,value.quantity));
        }
        stacks.clear();
        stacks.addAll(replacement);
        return true;
    }

    public void clear(){stacks.clear();}
}
