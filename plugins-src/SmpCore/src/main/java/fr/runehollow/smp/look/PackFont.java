package fr.runehollow.smp.look;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Images placées dans le texte. Un joueur Java qui a refusé le pack garde les symboles de Minecraft. */
public final class PackFont {

    /** Mêmes codes que dans textures/fabrique.py. */
    static final char SPACE_BACK = '\uE3D0';
    static final char MENU_BACK = '\uE3D1';
    static final char MENU = '\uE3E0';
    static final char LOGO_TITLE = '\uE3F0';
    static final char LOGO_TAB = '\uE3F1';
    static final char SOUL_BAR = '\uE300';
    static final int SOUL_STEPS = 60;
    static final char SOUL_SEGMENT = '\uE240';

    private static final TextColor MENU_TITLE = TextColor.color(0xE9D8FF);
    private static final Set<UUID> LOADED = ConcurrentHashMap.newKeySet();

    private PackFont() {
    }

    /** Floodgate : les identifiants Bedrock commencent par des zéros. */
    public static boolean bedrock(UUID id) {
        return id.getMostSignificantBits() == 0;
    }

    static void loaded(UUID id, boolean ready) {
        if (ready) LOADED.add(id);
        else LOADED.remove(id);
    }

    /** Geyser impose son pack ; sur Java, il faut que le joueur l'ait accepté. */
    public static boolean has(UUID id) {
        return bedrock(id) || LOADED.contains(id);
    }

    private static Component image(String text) {
        // Dans une enveloppe : sans elle, le texte ajouté derrière perdrait lui aussi son ombre.
        return Component.empty().append(Component.text(text, NamedTextColor.WHITE).shadowColor(ShadowColor.none())
                .decoration(TextDecoration.BOLD, false).decoration(TextDecoration.ITALIC, false));
    }

    /** viewer null : la console. */
    public static Component icon(UUID viewer, Glyph glyph, TextColor fallback) {
        return viewer != null && has(viewer) ? image(String.valueOf(glyph.code())) : Component.text(glyph.fallback(), fallback);
    }

    /** Fond dessiné derrière le titre d'un coffre. Java seulement : Bedrock ne sait pas superposer du texte. */
    public static Component menuTitle(Player player, int rows, String title, TextColor plain) {
        if (bedrock(player.getUniqueId()) || !has(player.getUniqueId()) || rows < 3) {
            return Component.text(title, plain, TextDecoration.BOLD);
        }
        return Component.text().append(image("" + SPACE_BACK + (char) (MENU + rows) + MENU_BACK))
                .append(Component.text(title, MENU_TITLE)).build();
    }

    /** null si ce joueur ne peut pas voir le logo. */
    public static Component logo(UUID viewer, boolean tab) {
        return bedrock(viewer) || !has(viewer) ? null : image(String.valueOf(tab ? LOGO_TAB : LOGO_TITLE));
    }

    /** Une image par niveau. Une réserve non vide montre toujours un peu de couleur. */
    static int step(int souls, int max, int steps) {
        if (souls <= 0) return 0;
        if (souls >= max) return steps;
        return Math.clamp((long) souls * steps / max, 1, steps - 1);
    }

    /** Dix segments pour Bedrock : chacun de vide (0) à plein (4), ou doré quand tout est plein. */
    static String segments(int souls, int max) {
        if (souls >= max) return String.valueOf((char) (SOUL_SEGMENT + 5)).repeat(10);
        int quarters = step(souls, max, 40);
        StringBuilder bar = new StringBuilder();
        for (int i = 0; i < 10; i++) bar.append((char) (SOUL_SEGMENT + Math.clamp(quarters - 4 * i, 0, 4)));
        return bar.toString();
    }

    public static Component soulBar(UUID viewer, int souls, int max) {
        if (!has(viewer)) {
            int full = souls * 30 / max;
            boolean top = souls >= max;
            return Component.text("❖ ", top ? NamedTextColor.GOLD : NamedTextColor.LIGHT_PURPLE)
                    .append(Component.text("|".repeat(full), top ? NamedTextColor.GOLD : NamedTextColor.DARK_PURPLE))
                    .append(Component.text("|".repeat(30 - full), NamedTextColor.DARK_GRAY));
        }
        return image(bedrock(viewer) ? segments(souls, max) : String.valueOf((char) (SOUL_BAR + step(souls, max, SOUL_STEPS))));
    }
}
