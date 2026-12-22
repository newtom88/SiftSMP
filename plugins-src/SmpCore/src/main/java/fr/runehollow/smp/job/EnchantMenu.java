package fr.runehollow.smp.job;

import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Achat des enchantements sur l'objet tenu en main. Tout se fait au clic, donc aussi sur Bedrock. */
public final class EnchantMenu {

    private final JobModule module;

    public EnchantMenu(JobModule module) {
        this.module = module;
    }

    /** Réglage "metiers.enchantements.<nom>" pour un niveau d'enchantement (1 à 3). */
    private int setting(String name, int level) {
        List<Integer> values = module.plugin().getConfig().getIntegerList("metiers.enchantements." + name);
        return values.size() < level ? Integer.MAX_VALUE : Math.max(0, values.get(level - 1));
    }

    public int jobLevel(int level) {
        return setting("niveau-metier", level);
    }

    public void open(Player player) {
        ItemStack held = player.getInventory().getItemInMainHand();
        Menu menu = new Menu(45, "Enchantements de métier");
        boolean any = false;
        int column = 0;
        for (Job job : Job.values()) {
            int row = 0;
            for (JobEnchant enchant : JobEnchant.values()) {
                if (enchant.job() != job) continue;
                boolean fits = !held.isEmpty() && enchant.fits(held.getType().name());
                any |= fits;
                // Une colonne par métier, trois de chaque côté.
                int slot = 10 + column + (column >= 3 ? 1 : 0) + row++ * 9;
                menu.set(slot, icon(player, held, enchant, fits), fits ? p -> buy(p, enchant, held) : null);
            }
            column++;
        }
        menu.set(40, any ? shown(held) : Menu.icon(Material.ENCHANTED_BOOK, "Prends l'objet en main",
                "Pioche, hache, houe, épée, canne ou armure,", "puis rouvre ce menu"));
        menu.open(player);
    }

    /** Copie de l'objet tenu, pour vérifier ce qu'on enchante. */
    private static ItemStack shown(ItemStack held) {
        return held.clone();
    }

    private ItemStack icon(Player player, ItemStack held, JobEnchant enchant, boolean fits) {
        int current = fits ? module.enchanter().level(held, enchant) : 0;
        List<String> lore = new ArrayList<>(List.of(enchant.job().label() + " - " + enchant.support()));
        if (current > 0) lore.add("Actuel : " + enchant.describe(current));
        if (current == JobEnchant.MAX) {
            lore.add("Niveau maximum !");
            return Menu.icon(Material.LIME_DYE, enchant.label() + " " + JobEnchant.roman(current), lore.toArray(String[]::new));
        }
        int next = current + 1;
        lore.add((current > 0 ? "Suivant : " : "") + enchant.describe(next));
        lore.add("Prix : " + module.economy().format(setting("argent", next)) + " et " + setting("niveaux-xp", next) + " niveaux d'XP");
        boolean ready = module.book().level(player.getUniqueId(), enchant.job()) >= jobLevel(next);
        lore.add(ready ? fits ? "Clique pour enchanter" : "Pas pour l'objet tenu en main"
                : "Il faut être " + enchant.job().label() + " niveau " + jobLevel(next));
        Material icon = !ready ? Material.BARRIER : fits ? Material.ENCHANTED_BOOK : Material.BOOK;
        return Menu.icon(icon, enchant.label() + " " + JobEnchant.roman(next), lore.toArray(String[]::new));
    }

    private void buy(Player player, JobEnchant enchant, ItemStack expected) {
        ItemStack held = player.getInventory().getItemInMainHand();
        // L'objet a pu changer depuis l'ouverture du menu.
        if (held.getAmount() != 1 || !held.isSimilar(expected)) {
            open(player);
            return;
        }
        int next = module.enchanter().level(held, enchant) + 1;
        if (next > JobEnchant.MAX || !enchant.fits(held.getType().name())) return;
        if (module.book().level(player.getUniqueId(), enchant.job()) < jobLevel(next)) {
            player.sendMessage(module.messages().get("metier-verrou", "metier", enchant.job().label(), "niveau", jobLevel(next)));
            return;
        }
        int levels = setting("niveaux-xp", next);
        boolean creative = player.getGameMode() == GameMode.CREATIVE;
        if (!creative && player.getLevel() < levels) {
            player.sendMessage(module.messages().get("enchant-xp", "niveaux", levels));
            return;
        }
        long price = setting("argent", next);
        module.attempts().run(player, () -> {
            if (!module.economy().store().change(player.getUniqueId(), -price, "enchantement " + enchant.key() + " " + next)) {
                player.sendMessage(module.messages().get("pas-assez", "montant", module.economy().format(price)));
                return;
            }
            if (!creative) player.setLevel(player.getLevel() - levels);
            module.enchanter().apply(held, enchant, next);
            player.getInventory().setItemInMainHand(held);
            player.saveData();
            player.playSound(Sound.sound(Key.key("block.enchantment_table.use"), Sound.Source.MASTER, 1, 1));
            player.sendMessage(module.messages().get("enchant-fait", "enchant", enchant.label() + " " + JobEnchant.roman(next)));
        });
        open(player);
    }
}
