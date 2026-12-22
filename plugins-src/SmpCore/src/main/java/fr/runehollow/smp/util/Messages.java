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

    /** Exemple : get("mort-annonce", "joueur", "Tom"). Une valeur peut aussi être un Component. */
    public Component get(String key, Object... pairs) {
        TagResolver[] tags = new TagResolver[pairs.length / 2];
        for (int i = 0; i < tags.length; i++) {
            String name = (String) pairs[i * 2];
            tags[i] = pairs[i * 2 + 1] instanceof Component component
                    ? Placeholder.component(name, component)
                    : Placeholder.unparsed(name, String.valueOf(pairs[i * 2 + 1]));
        }
        // Sans valeur par défaut explicite, Bukkit retombe sur le config.yml du jar : une
        // clé ajoutée par une mise à jour marche même si le config.yml du serveur est ancien.
        String raw = plugin.getConfig().getString("messages." + key);
        return MiniMessage.miniMessage().deserialize(raw == null ? key : raw, tags);
    }
}
