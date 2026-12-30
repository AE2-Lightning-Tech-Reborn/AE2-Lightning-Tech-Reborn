package com.moakiee.ae2lt.ui;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.NumberEntryType;
import appeng.client.gui.style.StyleManager;
import appeng.core.localization.GuiText;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity;
import com.moakiee.ae2lt.client.ldlib.LdlibAmountInput;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.math.BigInteger;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Stock amounts and priority within the interface's existing, permission-checked native menu. */
public final class NativeInterfaceSettings {
    private static final int CLOSED = -1;
    private static final int PRIORITY = -2;
    private final MachineUiBuilder ui;
    private final OverloadedInterfaceBlockEntity host;
    private final IntSupplier getPriority;
    private final IntConsumer setPriority;
    private final UIElement page = new UIElement().setVisible(false).setOverflowVisible(true);
    private final Editor editor;
    private int editing = CLOSED;
    private int revision;
    private AEKey key;

    public NativeInterfaceSettings(MachineUiBuilder ui, OverloadedInterfaceBlockEntity host) {
        this(ui, host, host::getPriority, host::setPriority, host.getMainMenuIcon().getHoverName());
    }

    public NativeInterfaceSettings(MachineUiBuilder ui, IntSupplier getPriority, IntConsumer setPriority,
            Component returnLabel) {
        this(ui, null, getPriority, setPriority, returnLabel);
    }

    private NativeInterfaceSettings(MachineUiBuilder ui, OverloadedInterfaceBlockEntity host,
            IntSupplier getPriority, IntConsumer setPriority, Component returnLabel) {
        this.ui = ui;
        this.host = host;
        this.getPriority = getPriority;
        this.setPriority = setPriority;
        page.setId("interfaceSettings");
        page.layout(layout -> layout.positionType(TaffyPosition.ABSOLUTE));
        ui.root().addChild(page);
        editor = ui.isClient() ? new Editor(ui, page, returnLabel) : null;
        page.onMessage("open", data -> {
            if (ui.isClient()) editor.open(data);
        });
        page.onMessage("close", data -> {
            if (ui.isClient()) editor.close(data.getInt("revision"));
        });
        page.onMessage("save", data -> {
            if (accepts(data)) save(data.getLong("value"));
        });
        page.onMessage("priority", data -> {
            if (accepts(data) && editing == PRIORITY) setPriority(data.getLong("value"));
        });
        page.onMessage("cancel", data -> {
            if (accepts(data)) close();
        });
    }

    public boolean isOpen() {
        return editing != CLOSED;
    }

    public void amountButton(UIElement button, int index, int cellPage) {
        button.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
            if ((event.button != 0 && event.button != 1) || isOpen()
                    || host.getLastViewedPage() != cellPage) return;
            if (event.isShiftDown()) {
                host.toggleSlotUnlimited(index);
            } else {
                if (!validSlot(index)) return;
                var stack = host.getConfig().getStack(index);
                if (stack == null) return;
                editing = index;
                key = stack.what();
                var data = new CompoundTag();
                data.put("key", key.toTagGeneric(ui.player().registryAccess()));
                data.putLong("value", Math.min(stack.amount(), Integer.MAX_VALUE));
                data.putLong("maximum", maximum(key));
                open(data);
            }
        });
        if (ui.isClient()) editor.rememberFocus(button, true);
    }

    public void priorityButton(UIElement button) {
        button.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0 && !isOpen()) {
                editing = PRIORITY;
                key = null;
                var data = new CompoundTag();
                data.putBoolean("priority", true);
                data.putLong("value", getPriority.getAsInt());
                data.putLong("maximum", Integer.MAX_VALUE);
                open(data);
            }
        });
        if (ui.isClient()) editor.rememberFocus(button, false);
    }

    public ModularUI build() {
        return ui.build().shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false);
    }

    private boolean validSlot(int index) {
        return index >= 0 && index < OverloadedInterfaceBlockEntity.SLOT_COUNT && index < host.getConfig().size();
    }

    private long maximum(AEKey target) {
        return Math.min(Integer.MAX_VALUE,
                Math.min(target.getType().getAmountPerByte() * 1024L, host.getConfig().getMaxAmount(target)));
    }

    private boolean accepts(CompoundTag data) {
        return !ui.isClient() && isOpen() && data.getInt("revision") == revision;
    }

    private void open(CompoundTag data) {
        data.putInt("revision", ++revision);
        ui.mainPage().setVisible(false);
        page.setVisible(true);
        page.sendMessage("open", data);
    }

    private void save(long value) {
        if (editing == PRIORITY) {
            if (!setPriority(value)) return;
        } else {
            if (!validSlot(editing) || !Objects.equals(host.getConfig().getKey(editing), key)) {
                close();
                return;
            }
            if (value < 0 || value > maximum(key)) return;
            host.getConfig().setStack(editing, value == 0 ? null : new GenericStack(key, value));
        }
        close();
    }

    private boolean setPriority(long value) {
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) return false;
        setPriority.accept((int) value);
        return true;
    }

    private void close() {
        editing = CLOSED;
        key = null;
        page.setVisible(false);
        ui.mainPage().setVisible(true);
        var data = new CompoundTag();
        data.putInt("revision", revision);
        page.sendMessage("close", data);
    }

    /** Only instantiated on the client; all edits travel through the page's native LDLib message RPC. */
    private static final class Editor {
        private final MachineUiBuilder ui;
        private final UIElement page;
        private final Component returnLabel;
        private UIElement returnFocus;
        private LdlibAmountInput amount;
        private Button save;
        private int revision;
        private boolean priority;
        private int height;
        private long lastPriority;

        private Editor(MachineUiBuilder ui, UIElement page, Component returnLabel) {
            this.ui = ui;
            this.page = page;
            this.returnLabel = returnLabel;
            ui.onFrame(this::update);
            page.addEventListener(UIEvents.MOUSE_WHEEL, event -> event.stopPropagation());
            page.addEventListener(UIEvents.KEY_DOWN, event -> {
                if (event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    submit();
                    event.stopPropagation();
                }
            }, true);
            ui.root().addEventListener(UIEvents.KEY_DOWN, event -> {
                var minecraft = Minecraft.getInstance();
                boolean escape = event.keyCode == GLFW.GLFW_KEY_ESCAPE;
                boolean inventory = minecraft.options.keyInventory.matches(event.keyCode, event.scanCode);
                if (!escape && (!inventory || page.isVisible() && amount.field().isFocused())) return;
                event.stopPropagation();
                if (page.isVisible()) back();
                else ui.player().closeContainer();
            }, true);
        }

        private void rememberFocus(UIElement button, boolean amountButton) {
            button.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if ((event.button == 0 || amountButton && event.button == 1)
                        && (!amountButton || !event.isShiftDown())) {
                    returnFocus = ui.root().getModularUI().getFocusedElement();
                }
            }, true);
        }

        private void open(CompoundTag data) {
            revision = data.getInt("revision");
            priority = data.getBoolean("priority");
            height = priority ? 125 : 107;
            ui.root().getModularUI().clearFocus();
            page.clearAllChildren();
            ui.mainPage().setVisible(false);
            page.setVisible(true);
            page.layout(layout -> layout.width(176).height(height));
            var style = StyleManager.loadStyleDoc(priority ? "/screens/priority.json" : "/screens/set_stock_amount.json");
            page.style(s -> s.background(LdlibStyleSprite.from(style.getBackground()).full()));
            NativeUiClient.styleTexts(page, style, 176, height, Map.of());
            var target = priority ? null : AEKey.fromTagGeneric(ui.player().registryAccess(), data.getCompound("key"));
            var maximum = BigInteger.valueOf(data.getLong("maximum"));
            amount = new LdlibAmountInput(page, style, new Rect2i(0, 0, 176, height),
                    priority ? "priority" : "amountToStock", priority ? "priorityInput" : "amountToStockInput",
                    NumberEntryType.of(target), priority ? Integer.MIN_VALUE : 0, () -> maximum, false,
                    BigInteger.valueOf(data.getLong("value")));
            lastPriority = data.getLong("value");
            save = null;
            if (!priority) {
                save = new Button();
                save.setId("interfaceAmountSave");
                LdlibForm.styleButton(save, GuiText.Set::text, this::submit);
                ui.widget(page, style, 176, height, "save", save, 38, 20);
                var display = new UIElement();
                NativeInterfaceClient.decorateCell(display, () -> new NativeInterfaceClient.Cell(target, 0), java.util.List::of);
                page.addChild(LdlibScreens.at(display, 23, 53, 16, 16));
            }
            var back = new UIElement().setId("interfaceSettingsBack");
            NativeUiClient.decorateTab(back, returnLabel);
            back.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0 || event.button == 1) back();
            });
            ui.widget(page, style, 176, height, "back", back, 20, 20);
            NativeUiClient.alignToVanilla(ui.root(), 176, height, page);
            amount.field().focus();
        }

        private void update() {
            if (!page.isVisible()) return;
            NativeUiClient.alignToVanilla(ui.root(), 176, height, page);
            if (save != null) save.setActive(amount.amount() != null);
            syncPriority();
        }

        private void syncPriority() {
            if (priority && amount.amount() != null && amount.amount().longValueExact() != lastPriority) {
                lastPriority = amount.amount().longValueExact();
                send("priority", lastPriority);
            }
        }

        private void submit() {
            if (amount.amount() != null) send("save", amount.amount().longValueExact());
        }

        private void back() {
            syncPriority();
            send("cancel", 0);
        }

        private void send(String action, long value) {
            var data = new CompoundTag();
            data.putInt("revision", revision);
            data.putLong("value", value);
            page.sendMessage(action, data);
        }

        private void close(int completedRevision) {
            if (completedRevision != revision) return;
            ui.root().getModularUI().clearFocus();
            page.setVisible(false);
            ui.mainPage().setVisible(true);
            if (returnFocus != null) returnFocus.focus();
            returnFocus = null;
        }
    }
}
