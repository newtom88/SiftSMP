package fr.runehollow.smp.staff;

import fr.runehollow.smp.look.Glyph;
import net.kyori.adventure.text.format.TextColor;

import java.util.List;

/** Grade du staff. weight : on ne peut agir que sur quelqu'un de moins haut que soi. icon peut être null. */
public record Rank(String key, String name, Glyph icon, TextColor color, int weight, List<String> permissions) {
}
