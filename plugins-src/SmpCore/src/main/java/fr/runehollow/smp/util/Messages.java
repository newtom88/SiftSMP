package fr.runehollow.smp.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.plugin.java.JavaPlugin;

/** Lit les messages de config.yml. Les valeurs insérées ne sont jamais interprétées. */
public final class Messages {

    private final JavaPlugin plugin;

    public Messages(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Exemple : get("mort-annonce", "joueur", "Tom") */
    public Component get(String key, String... pairs) {
        TagResolver[] tags = new TagResolver[pairs.length / 2];
        for (int i = 0; i < tags.length; i++) {
            tags[i] = Placeholder.unparsed(pairs[i * 2], pairs[i * 2 + 1]);
        }
        String raw = plugin.getConfig().getString("messages." + key, key);
        return MiniMessage.miniMessage().deserialize(raw, tags);
    }
}
