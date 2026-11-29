package com.moakiee.ae2lt.client.gui;

import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.gui.components.EditBox;

/** Keep invalid typed/pasted drafts out of menu actions on the 26.3 EditBox API. */
public final class DraftTextInput {
    private DraftTextInput() {}

    public static void bind(EditBox field, Predicate<String> valid, Consumer<String> onEdit) {
        field.setResponder(new Consumer<>() {
            private String accepted = field.getValue();
            private boolean restoring;

            @Override public void accept(String draft) {
                if (restoring) return;
                if (valid.test(draft)) {
                    accepted = draft;
                    onEdit.accept(draft);
                } else {
                    restoring = true;
                    try { field.setValue(accepted); } finally { restoring = false; }
                }
            }
        });
    }
}
