import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import fr.hideoutguide.DialogCapture;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.dialog.*;
import net.minecraft.server.dialog.body.PlainMessage;
import java.util.*;

/** Sans fenêtre : vérifie qu'une boîte de dialogue est lue en entier, infobulles comprises. */
public class DialogCaptureTest {
    public static void main(String[] a) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Component quest = Component.literal("Antifongiques").withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(Component.literal("Récupère deux flacons"))));
        var common = new CommonDialogData(Component.literal("§6Quêtes"), Optional.empty(), true, false, DialogAction.CLOSE,
                List.of(new PlainMessage(quest, 200)), List.of());
        var button = new ActionButton(new CommonButtonData(Component.literal("Retour"), Optional.of(Component.literal("Menu précédent")), 80), Optional.empty());
        String json = new Gson().toJson(DialogCapture.read(new NoticeDialog(common, button), JsonOps.INSTANCE));
        for (String s : List.of("\"menu\":\"Quêtes\"", "Antifongiques", "Récupère deux flacons", "Retour", "Menu précédent"))
            if (!json.contains(s)) throw new AssertionError("absent : " + s + " dans " + json);
        System.out.println("ok  boîte de dialogue lue avec ses infobulles");
        System.exit(0);
    }
}
