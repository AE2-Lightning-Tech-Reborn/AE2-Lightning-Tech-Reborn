package com.moakiee.ae2lt.logic.management;

import appeng.blockentity.storage.IOPortBlockEntity;
import appeng.menu.implementations.IOPortMenu;
import appeng.menu.locator.MenuLocator;
import com.moakiee.ae2lt.blockentity.OverloadedIOPortBlockEntity;
import com.moakiee.ae2lt.menu.OverloadedIOPortMenu;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Optional;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

/** Native menus whose hosts do not implement AE2's submenu-return interface. */
final class RemoteDeviceMenus {
    private RemoteDeviceMenus() {}

    // AE add-ons commonly expose this native opener without implementing ISubMenuHost.
    // Resolve only the host's public, typed method. No client-supplied class or method name is used.
    private static final ClassValue<Optional<Method>> OPENERS = new ClassValue<>() {
        @Override protected Optional<Method> computeValue(Class<?> type) {
            try {
                var method = type.getMethod("openMenu", Player.class, MenuLocator.class);
                return method.getReturnType() == void.class && !Modifier.isStatic(method.getModifiers())
                        ? Optional.of(method) : Optional.empty();
            } catch (NoSuchMethodException e) { return Optional.empty(); }
        }
    };
    static boolean supports(Object owner) {
        return type(owner) != null || OPENERS.get(owner.getClass()).isPresent();
    }
    static boolean open(Object owner, Player player, MenuLocator locator) {
        var type = type(owner);
        if (type != null) return appeng.menu.MenuOpener.open(type, player, locator);
        var method = OPENERS.get(owner.getClass());
        if (method.isEmpty()) return false;
        try {
            method.get().invoke(owner, player, locator);
            return true;
        } catch (ReflectiveOperationException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not open native remote device menu for {}", owner.getClass().getName(), e);
            return false;
        }
    }

    @Nullable
    static MenuType<?> type(Object owner) {
        if (owner instanceof IOPortBlockEntity) return IOPortMenu.TYPE;
        if (owner instanceof OverloadedIOPortBlockEntity) return OverloadedIOPortMenu.TYPE;
        return ModList.get().isLoaded("expatternprovider") ? ExtendedAe.type(owner) : null;
    }

    /** Keep optional ExtendedAE types out of the enclosing class's linkage. */
    private static final class ExtendedAe {
        @Nullable
        static MenuType<?> type(Object owner) {
            return owner instanceof com.glodblock.github.extendedae.common.tileentities.TileWirelessConnector
                    ? com.glodblock.github.extendedae.container.ContainerWirelessConnector.TYPE : null;
        }
    }
}
