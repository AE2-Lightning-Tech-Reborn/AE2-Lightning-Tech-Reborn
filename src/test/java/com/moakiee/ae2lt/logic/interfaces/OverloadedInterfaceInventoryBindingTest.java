package com.moakiee.ae2lt.logic.interfaces;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.lang.reflect.Proxy;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import appeng.api.networking.IGrid;
import appeng.api.networking.IManagedGridNode;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.GenericStack;
import appeng.helpers.InterfaceLogic;
import appeng.util.ConfigInventory;
import com.moakiee.ae2lt.testing.MinecraftTestBootstrap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.RegistryBuilder;
import net.minecraftforge.registries.RegistryManager;

class OverloadedInterfaceInventoryBindingTest {
    @Test
    @SuppressWarnings("unchecked")
    void storageBindingCanReadTheLiveConfigWithoutReenteringTheGetter() throws Exception {
        MinecraftTestBootstrap.bootstrap();
        var keyTypeRegistry = Class.forName("appeng.api.stacks.AEKeyTypesInternal").getDeclaredField("registry");
        keyTypeRegistry.setAccessible(true);
        var previousRegistry = keyTypeRegistry.get(null);
        var name = new ResourceLocation("ae2lt", "interface_binding_test_keys");
        var create = RegistryManager.class.getDeclaredMethod(
                "createRegistry", ResourceLocation.class, RegistryBuilder.class);
        create.setAccessible(true);
        var registry = (IForgeRegistry<AEKeyType>) create.invoke(
                new RegistryManager("interface-binding-test"), name,
                new RegistryBuilder<AEKeyType>().setName(name).disableSaving().disableSync());
        registry.register(AEKeyType.items().getId(), AEKeyType.items());
        registry.register(AEKeyType.fluids().getId(), AEKeyType.fluids());
        keyTypeRegistry.set(null, (Supplier<IForgeRegistry<AEKeyType>>) () -> registry);
        try {
            var grid = (IGrid) Proxy.newProxyInstance(IGrid.class.getClassLoader(),
                    new Class<?>[] {IGrid.class}, (proxy, method, args) -> {
                        throw new AssertionError("Empty proxy must not query the grid: " + method.getName());
                    });
            var node = (IManagedGridNode) Proxy.newProxyInstance(IManagedGridNode.class.getClassLoader(),
                    new Class<?>[] {IManagedGridNode.class}, (proxy, method, args) -> {
                        if (method.getName().equals("getGrid")) return grid;
                        if (method.getReturnType() == IManagedGridNode.class) return proxy;
                        throw new AssertionError("Unexpected node operation: " + method.getName());
                    });
            var logic = new BindingLogic(node);
            logic.bindOnRead = true;
            var config = logic.getConfig();
            assertSame(config, logic.getProxiedStorage().cfg());

            var replacement = ConfigInventory.configStacks(null, 1, null, false);
            var key = AEItemKey.of(Items.DIAMOND);
            replacement.setStack(0, new GenericStack(key, 8));
            var field = InterfaceLogic.class.getDeclaredField("config");
            field.setAccessible(true);
            field.set(logic, replacement);
            assertSame(replacement, logic.getProxiedStorage().cfg());
            assertSame(key, logic.getProxiedStorage().getKey(0));
        } finally {
            keyTypeRegistry.set(null, previousRegistry);
        }
    }

    private static final class BindingLogic extends OverloadedInterfaceLogic {
        private boolean bindOnRead;
        private boolean binding;

        BindingLogic(IManagedGridNode node) {
            super(node, null, Items.STONE, 1);
        }

        @Override
        public ConfigInventory getConfig() {
            if (bindOnRead) {
                if (binding) throw new AssertionError("Inventory binding reentered getConfig()");
                binding = true;
                try {
                    assertNull(getProxiedStorage().getKey(0));
                    bindOnRead = false;
                } finally {
                    binding = false;
                }
            }
            return super.getConfig();
        }
    }
}
