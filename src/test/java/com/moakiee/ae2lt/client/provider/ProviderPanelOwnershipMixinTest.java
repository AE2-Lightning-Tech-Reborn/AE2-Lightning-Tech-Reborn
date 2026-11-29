package com.moakiee.ae2lt.client.provider;

import static org.junit.jupiter.api.Assertions.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import appeng.client.gui.ICompositeWidget;
import appeng.client.gui.widgets.UpgradesPanel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.moakiee.ae2lt.mixin.client.ProviderWidgetContainerMixin;
import org.junit.jupiter.api.Test;

/** Direct mixin access requires the untransformed test classloader, unlike the panel's registry tests. */
class ProviderPanelOwnershipMixinTest {
    @Test
    void duplicateHandlingRequiresAnExplicitlyOwnedContainer() throws ReflectiveOperationException {
        var hook = new ProviderWidgetContainerMixin() {};
        var panels = new LinkedHashMap<String, ICompositeWidget>();
        var panel = new UpgradesPanel(List.of());
        panels.put("upgrades", panel);
        var method = ProviderWidgetContainerMixin.class.getDeclaredMethod("ae2lt$mergeSharedProviderPanels",
                Map.class, Object.class, Object.class, Operation.class);
        method.setAccessible(true);
        Operation<Object> put = args -> panels.put((String) args[1], (ICompositeWidget) args[2]);

        // AE2 throws when put returns a previous widget. Other screens keep that result.
        assertSame(panel, method.invoke(hook, panels, "upgrades", panel, put));
        hook.ae2lt$enableSharedProviderPanels();
        assertNull(method.invoke(hook, panels, "upgrades", panel, put));
        assertSame(panel, panels.get("upgrades"));
        assertEquals(1, panels.size());
        panels.put("adapterCard", panel);
        assertSame(panel, method.invoke(hook, panels, "adapterCard", panel, put));
    }
}
