package fr.runehollow.smp.job;

import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public final class JobMenu {

    private static final int PER_PAGE = 45;
    private final JobModule module;

    public JobMenu(JobModule module) {
        this.module = module;
    }

    public void open(Player player) {
        Menu menu = new Menu(27, "Métiers");
        int slot = 10;
        for (Job job : Job.values()) {
            menu.set(slot, icon(player, job, "Clique pour les niveaux"), p -> levels(p, job));
            // Trois métiers de chaque côté.
            slot += slot == 12 ? 2 : 1;
        }
        DailyQuests day = module.today(player);
        long done = day.entries().stream().filter(DailyQuests.Entry::done).count();
        menu.set(22, Menu.icon(Material.WRITABLE_BOOK, "Quêtes du jour", done + " sur " + day.entries().size() + " faites",
                "Bonus d'XP total : +" + module.bonus(player) + " %"), this::quests);
        menu.open(player);
    }

    private ItemStack icon(Player player, Job job, String last) {
        long xp = module.book().xp(player.getUniqueId(), job);
        int level = Levels.level(xp);
        String progress = level == Levels.MAX ? "Niveau maximum !" : "Vers le niveau " + (level + 1) + " : "
                + Levels.percent(xp) + " % de " + Levels.need(level) + " XP";
        return Menu.icon(material(job.icon()), job.label() + " - niveau " + level, job.goal(),
                Menu.bar(level == Levels.MAX ? 100 : Levels.percent(xp), 100), progress, last);
    }

    private static Material material(String name) {
        Material found = Material.getMaterial(name);
        return found == null || !found.isItem() ? Material.PAPER : found;
    }

    private void levels(Player player, Job job) {
        int level = module.book().level(player.getUniqueId(), job);
        Menu menu = new Menu(54, job.label());
        menu.set(4, icon(player, job, "Paliers ci-dessous"));
        // Deux lignes de 10 ne tiennent pas dans un coffre : trois lignes de 7, centrées.
        for (int each = 1; each <= Levels.MAX; each++) {
            int index = each - 1;
            menu.set(19 + index % 7 + index / 7 * 9 - 9, tier(job, each, level));
        }
        menu.set(47, Menu.icon(Material.EXPERIENCE_BOTTLE, "Gagner de l'XP", "Toutes les actions de ce métier"),
                p -> actions(p, job, 0));
        menu.set(49, Menu.icon(Material.ENCHANTED_BOOK, "Enchantements de métier", "Pour l'objet tenu en main"),
                module.enchantMenu()::open);
        menu.set(51, Menu.icon(Material.BARRIER, "Retour"), this::open);
        menu.open(player);
    }

    private ItemStack tier(Job job, int each, int level) {
        List<String> lore = new ArrayList<>();
        JobConfig.Tier tier = module.config().tiers(job).get(each);
        if (tier != null) {
            if (tier.money() > 0) lore.add("+ " + module.economy().format(tier.money()));
            tier.items().forEach((material, amount) -> lore.add("+ " + amount + " x " + readable(material.name())));
            for (String unlock : tier.unlocks()) {
                CustomItem item = CustomItem.parse(unlock).orElse(null);
                lore.add("Débloque : " + (item == null ? readable(unlock) : item.label()));
                if (item != null) lore.add("   " + item.description());
            }
        }
        for (int enchant = 1; enchant <= JobEnchant.MAX; enchant++) {
            if (module.enchantMenu().jobLevel(enchant) != each) continue;
            for (JobEnchant kind : JobEnchant.values()) {
                if (kind.job() == job) lore.add("Enchantement : " + kind.label() + " " + JobEnchant.roman(enchant));
            }
        }
        module.config().actions(job).values().forEach(m -> {
            long opened = each == 1 ? 0 : m.values().stream().filter(a -> a.level() == each).count();
            if (opened > 0) lore.add("Nouvelles actions qui donnent de l'XP : " + opened);
        });
        Material color = each <= level ? Material.LIME_STAINED_GLASS_PANE
                : each == level + 1 ? Material.YELLOW_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE;
        ItemStack item = Menu.icon(color, "Niveau " + each + (each <= level ? " (atteint)" : ""), lore.toArray(String[]::new));
        item.setAmount(each);
        return item;
    }

    /** IRON_INGOT -> "iron ingot" : la description d'un menu ne peut pas être traduite ligne par ligne. */
    private static String readable(String name) {
        return name.toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }

    private void actions(Player player, Job job, int page) {
        int level = module.book().level(player.getUniqueId(), job);
        List<ItemStack> icons = new ArrayList<>();
        module.config().actions(job).forEach((source, entries) ->
                entries.forEach((name, action) -> icons.add(action(source, name, action, level))));
        Menu menu = new Menu(54, job.label() + " : XP par action");
        int first = page * PER_PAGE;
        for (int i = first; i < Math.min(icons.size(), first + PER_PAGE); i++) menu.set(i - first, icons.get(i));
        if (page > 0) menu.set(45, Menu.icon(Material.ARROW, "Page précédente"), p -> actions(p, job, page - 1));
        menu.set(49, Menu.icon(Material.BARRIER, "Retour"), p -> levels(p, job));
        if (first + PER_PAGE < icons.size()) {
            menu.set(53, Menu.icon(Material.ARROW, "Page suivante"), p -> actions(p, job, page + 1));
        }
        menu.open(player);
    }

    private ItemStack action(JobConfig.Source source, String name, JobConfig.Action action, int level) {
        CustomItem custom = CustomItem.parse(name).orElse(null);
        String icon = custom != null ? custom.base() : switch (source) {
            case ENCHANTEMENT -> "ENCHANTING_TABLE";
            case MONSTRES, ELEVAGE -> name + "_SPAWN_EGG";
            default -> switch (name) {
                // Blocs qui n'existent pas comme objets.
                case "CARROTS" -> "CARROT";
                case "POTATOES" -> "POTATO";
                case "BEETROOTS" -> "BEETROOT";
                case "COCOA" -> "COCOA_BEANS";
                case "SWEET_BERRY_BUSH" -> "SWEET_BERRIES";
                case "CAVE_VINES", "CAVE_VINES_PLANT" -> "GLOW_BERRIES";
                default -> name;
            };
        };
        String how = switch (source) {
            case BLOCS -> "Casser ou récolter";
            case MONSTRES -> "Tuer";
            case ELEVAGE -> "Faire naître";
            case PECHE -> "Pêcher";
            case FABRICATION -> "Fabriquer";
            case CUISSON -> "Cuire ou fondre";
            case ENCHANTEMENT -> "Par niveau dépensé en enchantant";
        };
        ItemStack item = Menu.icon(material(icon), custom == null ? null : custom.label(), how, "+" + action.xp() + " XP",
                level >= action.level() ? "Débloqué" : "Verrouillé : niveau " + action.level());
        if (source == JobConfig.Source.MONSTRES || source == JobConfig.Source.ELEVAGE) {
            ItemMeta meta = item.getItemMeta();
            meta.itemName(Component.translatable(EntityType.valueOf(name).translationKey(), NamedTextColor.WHITE));
            item.setItemMeta(meta);
        }
        return item;
    }

    public void quests(Player player) {
        DailyQuests day = module.today(player);
        Menu menu = new Menu(27, "Quêtes du jour");
        int slot = 11;
        for (DailyQuests.Entry entry : day.entries()) {
            JobConfig.Quest quest = module.config().quests(entry.job()).get(entry.quest());
            String name = quest == null ? entry.quest() : quest.name();
            menu.set(slot++, entry.done() ? Menu.icon(Material.LIME_WOOL, name, entry.job().label(), "Terminée !")
                    : Menu.icon(material(entry.job().icon()), name, entry.job().label(), entry.progress() + " / " + entry.goal(),
                    "Récompense : " + module.questXp(player, entry.job()) + " XP, "
                            + module.economy().format(module.questMoney(player, entry.job()))));
        }
        menu.set(15, Menu.icon(Material.CLOCK, "Assiduité : +" + day.bonus() + " % d'XP",
                "Les 3 quêtes faites dans la journée : +1 %", "Une seule manquée : bonus divisé par 2",
                "Nouvelles quêtes à minuit"));
        menu.set(22, Menu.icon(Material.BARRIER, "Retour"), this::open);
        menu.open(player);
    }
}
