package com.moakiee.ae2lt.blockentity;

import java.util.List;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.helpers.patternprovider.PatternProviderLogic;
import appeng.helpers.patternprovider.PatternProviderReturnInventory;
import appeng.menu.SlotSemantics;
import com.moakiee.ae2lt.logic.provider.OverloadedPatternProviderLogic;
import com.moakiee.ae2lt.logic.provider.UnlimitedReturnInventory;
import com.moakiee.ae2lt.menu.OverloadedPatternProviderMenu;
import com.moakiee.ae2lt.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_provider_pages")
@PrefixGameTestTemplate(false)
public final class ExtendedProviderPageSyncGameTests {
    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty")
    public static void serverPagesDetermineMenuSlots(GameTestHelper h) {
        checkMenu(h, 64, 1);
        checkMenu(h, 1, 64);
        checkMenu(h, 4, 4);
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "wireless_io_empty")
    public static void returnSizeBelongsToOneInventory(GameTestHelper h) {
        class OtherListener implements Runnable, java.util.function.IntSupplier {
            int changes;
            @Override public void run() { changes++; }
            @Override public int getAsInt() { throw new AssertionError("unrelated listener used as slot count"); }
        }
        int original = PatternProviderReturnInventory.NUMBER_OF_SLOTS;
        var listener = new OtherListener();
        var extended = UnlimitedReturnInventory.create(listener, null, 64 * 9);
        var ordinary = new PatternProviderReturnInventory(listener);
        var single = UnlimitedReturnInventory.create(listener, null);
        h.assertTrue(ordinary.size() == original && single.size() == original && extended.size() == 64 * 9,
                "foreign and ordinary listeners must retain the AE2 default");
        extended.setStack(extended.size() - 1, new GenericStack(AEItemKey.of(Items.STONE), 2));
        h.assertTrue(listener.changes == 1 && PatternProviderReturnInventory.NUMBER_OF_SLOTS == original,
                "custom capacity detached the listener or changed the global slot count");
        h.succeed();
    }

    private static void checkMenu(GameTestHelper h, int serverPages, int clientPages) {
        var server = provider(h, serverPages, false);
        var client = provider(h, clientPages, true);
        var registries = h.getLevel().registryAccess();
        var original = server.getLogic().getPatternInv();
        var pattern = PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(AEItemKey.of(Items.COBBLESTONE), 1)),
                List.of(new GenericStack(AEItemKey.of(Items.STONE), 1)));
        original.setItemDirect(original.size() - 1, pattern);
        server.loadWithComponents(client.getUpdateTag(registries), registries);
        h.assertTrue(server.getLogic().getPatternInv() == original, "must never replace server storage");

        var update = server.getUpdateTag(registries);
        client.loadWithComponents(update, registries);
        var inventory = h.makeMockPlayer(GameType.CREATIVE).getInventory();
        var serverMenu = new OverloadedPatternProviderMenu(1, inventory, server);
        var clientMenu = new OverloadedPatternProviderMenu(1, inventory, client);
        clientMenu.initializeContents(0, serverMenu.getItems(), ItemStack.EMPTY);
        var slots = clientMenu.getSlots(SlotSemantics.ENCODED_PATTERN);
        h.assertTrue(slots.size() == serverPages * 36, "wrong number of pattern slots");
        clientMenu.showPage(serverPages - 1);
        h.assertTrue(slots.getLast().isActive() && ItemStack.matches(pattern, slots.getLast().getItem()),
                "last page did not receive the last pattern");
        h.assertTrue(clientMenu.getSlots(SlotSemantics.STORAGE).getFirst().index
                == serverMenu.getSlots(SlotSemantics.STORAGE).getFirst().index, "return slots shifted");
        var logic = (OverloadedPatternProviderLogic) client.getLogic();
        h.assertTrue(logic.getTotalPages() == serverPages && logic.getInternalReturnInv().size() == serverPages * 9,
                "wrong return buffer capacity");
        var patterns = logic.getPatternInv();
        var returns = logic.getReturnInv();
        client.loadWithComponents(update, registries);
        h.assertTrue(patterns == logic.getPatternInv() && returns == logic.getReturnInv(),
                "repeat update detached open menu slots");
    }

    // Use real AE2 update tags and menus, simulating only the client side and initial config.
    private static ExtendedOverloadedPatternProviderBlockEntity provider(GameTestHelper h, int pages, boolean client) {
        var state = ModBlocks.EXTENDED_OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState();
        var provider = new ExtendedOverloadedPatternProviderBlockEntity(h.absolutePos(BlockPos.ZERO), state) {
            @Override
            protected PatternProviderLogic createLogic() {
                return new OverloadedPatternProviderLogic(getMainNode(), this, pages * 36) {
                    @Override
                    public boolean isClientSide() {
                        return client || super.isClientSide();
                    }
                };
            }
        };
        provider.setLevel(h.getLevel());
        return provider;
    }
}
