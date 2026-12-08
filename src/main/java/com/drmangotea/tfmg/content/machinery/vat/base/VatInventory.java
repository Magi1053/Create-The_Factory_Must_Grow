/*
 * Copyright (c) 2026 Metallurgists of Create
 *
 * Code is licensed under the MIT NON-AI License. Assets under src/main/resources/assets/ are All Rights Reserved.
 * Full license: https://metallurgists.dev/about-us/licence
 */

package com.drmangotea.tfmg.content.machinery.vat.base;

import com.drmangotea.tfmg.registry.TFMGBlockEntities;
import com.simibubi.create.api.packager.unpacking.UnpackingHandler;
import com.simibubi.create.foundation.item.SmartInventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;

import java.util.Arrays;
import java.util.List;


public class VatInventory extends SmartInventory {

    private final VatBlockEntity owner;

    public VatInventory(int slots, VatBlockEntity be) {
        super(slots, be, 64, true);
        this.owner = be;
    }

    /** Automation sees write-only input ports and extract-only output slots. */
    public static IItemHandlerModifiable createAutomationInventory(VatInventory input, VatInventory output) {
        int inputSlots = input.getSlots();
        return new CombinedInvWrapper(input, output) {
            @Override
            public ItemStack getStackInSlot(int slot) {
                return slot < inputSlots ? ItemStack.EMPTY : super.getStackInSlot(slot);
            }

            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return slot < inputSlots ? super.insertItem(slot, stack, simulate) : stack;
            }

            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return slot < inputSlots ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return slot < inputSlots && super.isItemValid(slot, stack);
            }
        };
    }

    public static void registerUnpacking() {
        UnpackingHandler handler = (level, pos, state, side, items, orderContext, simulate) -> {
            if (!(level.getBlockEntity(pos) instanceof VatBlockEntity vat))
                return false;
            VatBlockEntity controller = vat.getControllerBE();
            return controller != null && controller.inputInventory.unpack(items, simulate);
        };
        TFMGBlockEntities.CHEMICAL_VAT.get().getValidBlocks()
                .forEach(block -> UnpackingHandler.REGISTRY.register(block, handler));
    }


    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        int firstFreeSlot = -1;

        for (int i = 0; i < getSlots(); i++) {
            // Only insert if no other slot already has a stack of this item
            if (i != slot && ItemStack.isSameItemSameComponents(stack, inv.getStackInSlot(i)))
                return stack;
            if (inv.getStackInSlot(i)
                    .isEmpty() && firstFreeSlot == -1)
                firstFreeSlot = i;
        }

        // Only insert if this is the first empty slot, prevents overfilling in the
        // simulation pass
        if (inv.getStackInSlot(slot)
                .isEmpty() && firstFreeSlot != slot)
            return stack;

        ItemStack remainder = super.insertItem(slot, stack, simulate);
        if (!simulate && !ItemStack.matches(stack, remainder))
            owner.notifyItemContentsChanged();
        return remainder;
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        ItemStack extracted = super.extractItem(slot, amount, simulate);
        if (!simulate && !extracted.isEmpty())
            owner.notifyItemContentsChanged();
        return extracted;
    }

    @Override
    public void setStackInSlot(int slot, ItemStack stack) {
        ItemStack previous = getStackInSlot(slot).copy();
        super.setStackInSlot(slot, stack);
        if (!ItemStack.matches(previous, stack))
            owner.notifyItemContentsChanged();
    }

    /** Plan the whole package against input slots before changing the vat. */
    private boolean unpack(List<ItemStack> items, boolean simulate) {
        ItemStack[] contents = new ItemStack[getSlots()];
        Arrays.setAll(contents, slot -> getStackInSlot(slot).copy());
        for (ItemStack item : items) {
            int target = -1;
            for (int slot = 0; slot < contents.length; slot++) {
                if (ItemStack.isSameItemSameComponents(contents[slot], item)) {
                    target = slot;
                    break;
                }
                if (target == -1 && contents[slot].isEmpty())
                    target = slot;
            }
            if (target == -1 || !isItemValid(target, item))
                return false;
            int count = contents[target].getCount();
            if (item.getCount() > Math.min(getSlotLimit(target), item.getMaxStackSize()) - count)
                return false;
            contents[target] = item.copyWithCount(count + item.getCount());
        }
        if (!simulate) {
            for (int slot = 0; slot < contents.length; slot++) {
                if (!ItemStack.matches(getStackInSlot(slot), contents[slot]))
                    setStackInSlot(slot, contents[slot]);
            }
        }
        return true;
    }
}
