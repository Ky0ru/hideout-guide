package fr.hideoutguide;

import com.google.gson.JsonElement;
import com.mojang.serialization.DynamicOps;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.SimpleDialog;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Lit les menus que le serveur affiche en boîte de dialogue : textes, boutons et infobulles. */
public final class DialogCapture {
    private DialogCapture() {}

    public static Map<String, Object> read(Dialog dialog, DynamicOps<JsonElement> ops) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("menu", GuideData.clean(dialog.common().title().getString()));
        out.put("dialogue", Dialog.DIRECT_CODEC.encodeStart(ops, dialog).getOrThrow());
        return out;
    }

    /** Textes affichés, dans l'ordre, un morceau par style. */
    public static List<String> texts(Dialog dialog) {
        List<Component> parts = new ArrayList<>();
        parts.add(dialog.common().title());
        for (DialogBody body : dialog.common().body()) {
            if (body instanceof PlainMessage p) parts.add(p.contents());
            else if (body instanceof ItemBody i) i.description().ifPresent(d -> parts.add(d.contents()));
        }
        List<ActionButton> buttons = dialog instanceof MultiActionDialog multi ? multi.actions()
                : dialog instanceof SimpleDialog simple ? simple.mainActions() : List.of();
        for (ActionButton b : buttons) parts.add(b.button().label());
        List<String> out = new ArrayList<>();
        for (Component c : parts) {
            c.visit(s -> {
                out.add(s);
                return Optional.empty();
            });
            out.add("\n");
        }
        return out;
    }

    public record Found(String id, String name, List<String> lore, int count) {}

    /** Items portés par les infobulles des icônes, chacun une seule fois. */
    public static List<Found> items(Dialog dialog) {
        Map<String, Found> out = new LinkedHashMap<>();
        for (DialogBody body : dialog.common().body()) {
            Component c = body instanceof PlainMessage p ? p.contents() : body instanceof ItemBody i && i.description().isPresent() ? i.description().get().contents() : null;
            if (c == null) continue;
            Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            c.visit((style, s) -> {
                if (style.getHoverEvent() instanceof HoverEvent.ShowItem show && seen.add(show.item())) {
                    var custom = show.item().components().get(DataComponentMap.EMPTY, DataComponents.CUSTOM_DATA);
                    String id = custom == null ? "" : custom.copyTag().getStringOr("qitems:id", "");
                    var lore = show.item().components().get(DataComponentMap.EMPTY, DataComponents.LORE);
                    var name = show.item().components().get(DataComponentMap.EMPTY, DataComponents.CUSTOM_NAME);
                    if (!id.isEmpty() && lore != null && name != null) {
                        out.putIfAbsent(id, new Found(id, GuideData.clean(name.getString()), lore.lines().stream().map(Component::getString).toList(), show.item().count()));
                    }
                }
                return Optional.empty();
            }, Style.EMPTY);
        }
        return List.copyOf(out.values());
    }

    /** Vrai si le joueur écrit dans un champ de texte, même imbriqué. */
    public static boolean isTyping(ContainerEventHandler screen) {
        GuiEventListener focus = screen.getFocused();
        while (focus instanceof ContainerEventHandler c && c.getFocused() != null) focus = c.getFocused();
        return focus instanceof EditBox || focus instanceof MultiLineEditBox;
    }
}
