package ru.epoch.magicworld.rpg;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Slot- and weight-limited inventory with deterministic partial pickup semantics. */
public final class Inventory {
    public static final class Stack {
        private final Item item; private int quantity;
        private Stack(Item item,int quantity){this.item=item;this.quantity=quantity;}
        public Item getItem(){return item;} public int getQuantity(){return quantity;}
    }
    private final int slotLimit;
    private final double weightLimit;
    private final Map<String,Stack> stacks = new LinkedHashMap<>();

    public Inventory(int slotLimit,double weightLimit){
        if(slotLimit<1 || !Double.isFinite(weightLimit) || weightLimit<0) throw new IllegalArgumentException("Invalid inventory capacity");
        this.slotLimit=slotLimit; this.weightLimit=weightLimit;
    }
    public int getSlotLimit(){return slotLimit;} public double getWeightLimit(){return weightLimit;}
    public int getUsedSlots(){return stacks.size();}
    public double getCurrentWeight(){double total=0;for(Stack s:stacks.values())total+=s.item.getWeight()*s.quantity;return total;}
    public double getFreeWeight(){return Math.max(0,weightLimit-getCurrentWeight());}
    public int count(String itemId){Stack s=stacks.get(itemId);return s==null?0:s.quantity;}
    public List<Stack> getStacks(){return Collections.unmodifiableList(new ArrayList<>(stacks.values()));}

    /** Returns the number actually added; the caller retains any remainder. */
    public int add(Item item,int quantity){
        if(item==null || quantity<=0)return 0;
        int existing=count(item.getId());
        int capacity=item.isStackable()?Math.max(0,item.getMaxStack()-existing):0;
        if(!stacks.containsKey(item.getId())) {
            if(stacks.size()>=slotLimit)return 0;
            capacity=item.getMaxStack();
        }
        if(item.getWeight()>0) capacity=Math.min(capacity,(int)Math.floor((getFreeWeight()+1e-9)/item.getWeight()));
        int added=Math.min(quantity,capacity);
        if(added<=0)return 0;
        Stack stack=stacks.get(item.getId());
        if(stack==null)stacks.put(item.getId(),new Stack(item,added));else stack.quantity+=added;
        return added;
    }
    public boolean remove(String itemId,int quantity){
        if(itemId==null || quantity<=0)return false;
        Stack stack=stacks.get(itemId);
        if(stack==null || stack.quantity<quantity)return false;
        stack.quantity-=quantity;
        if(stack.quantity==0)stacks.remove(itemId);
        return true;
    }
    public boolean contains(String itemId,int quantity){return quantity>0 && count(itemId)>=quantity;}
    /** Replaces all contents only when the complete source inventory fits. */
    public boolean replaceContents(Inventory source){
        if(source==null||source.stacks.size()>slotLimit||source.getCurrentWeight()>weightLimit+1e-9)return false;
        Map<String,Stack> replacement=new LinkedHashMap<>();
        for(Map.Entry<String,Stack> entry:source.stacks.entrySet()){
            Stack value=entry.getValue();
            if(value==null||value.item==null||value.quantity<1||value.quantity>value.item.getMaxStack()
                    ||!entry.getKey().equals(value.item.getId()))return false;
            replacement.put(entry.getKey(),new Stack(value.item,value.quantity));
        }
        stacks.clear();
        stacks.putAll(replacement);
        return true;
    }

    public void clear(){stacks.clear();}
}
