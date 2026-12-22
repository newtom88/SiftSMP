package fr.runehollow.smp.job;

import fr.runehollow.smp.teleport.Travel;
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
import java.util.Locale;
import java.util.UUID;

public final class JobMenu {

    private static final int PER_PAGE = 36;
    private final JobModule module;

    public JobMenu(JobModule module) {
        this.module = module;
    }

    private int max() {
        return Math.max(1, module.plugin().getConfig().getInt("metiers.maximum"));
    }

    public void open(Player player) {
        List<Job> active = module.book().active(player.getUniqueId());
        Menu menu = new Menu(27, "Métiers (" + active.size() + "/" + max() + ")");
        int slot = 10;
        for (Job job : Job.values()) {
            menu.set(slot, icon(player.getUniqueId(), job, "Clique pour les détails"), p -> detail(p, job, 0));
            slot += slot == 12 ? 2 : 1;
        }
        menu.open(player);
    }

    private ItemStack icon(UUID player, Job job, String last) {
        JobStore.Row row = module.book().get(player, job);
        int level = Levels.level(row.xp());
        var config = module.plugin().getConfig();
        String perk = job == Job.FORGERON
                ? String.format(Locale.ROOT, "-%.1f %%", Levels.perk(level, config.getDouble("metiers.reduction-enclume-max")))
                : String.format(Locale.ROOT, "%.1f %%", Levels.perk(level, config.getDouble("metiers.bonus-max")));
        String progress = level == Levels.MAX ? "Niveau maximum !"
                : "Vers le niveau " + (level + 1) + " : " + Levels.percent(row.xp()) + " %";
        Material material = Material.matchMaterial(job.icon());
        return Menu.icon(material == null ? Material.PAPER : material, job.label() + (row.active() ? " (actif)" : ""),
                job.goal(), "Niveau " + level, progress, job.perk() + " : " + perk, "Salaire : +" + level + " %", last);
    }

    private void detail(Player player, Job job, int page) {
        UUID id = player.getUniqueId();
        boolean active = module.book().get(id, job).active();
        Menu menu = new Menu(54, job.label());
        menu.set(4, icon(id, job, active ? "Tu exerces ce métier" : "Tu n'exerces pas ce métier"));
        List<ItemStack> rewards = new ArrayList<>();
        module.rewards().of(job).forEach((source, entries) ->
                entries.forEach((name, reward) -> rewards.add(reward(source, name, reward))));
        int first = page * PER_PAGE;
        for (int i = first; i < Math.min(rewards.size(), first + PER_PAGE); i++) menu.set(9 + i - first, rewards.get(i));
        if (page > 0) menu.set(45, Menu.icon(Material.ARROW, "Page précédente"), p -> detail(p, job, page - 1));
        if (first + PER_PAGE < rewards.size()) {
            menu.set(53, Menu.icon(Material.ARROW, "Page suivante"), p -> detail(p, job, page + 1));
        }
        menu.set(47, active ? Menu.icon(Material.RED_WOOL, "Quitter", "Ton niveau est gardé")
                : Menu.icon(Material.LIME_WOOL, "Exercer ce métier"), p -> {
            if (active) leave(p, job);
            else join(p, job);
            detail(p, job, page);
        });
        menu.set(51, Menu.icon(Material.BARRIER, "Retour"), this::open);
        menu.open(player);
    }

    private ItemStack reward(Rewards.Source source, String name, Rewards.Reward reward) {
        Material material = switch (source) {
            case ENCHANTEMENT -> Material.ENCHANTING_TABLE;
            case MONSTRES, ELEVAGE -> Material.getMaterial(name + "_SPAWN_EGG");
            default -> Material.getMaterial(name);
        };
        // Certains blocs n'existent pas comme objets (carottes plantées, cacao...).
        if (material != null && !material.isItem()) {
            material = switch (name) {
                case "CARROTS" -> Material.CARROT;
                case "POTATOES" -> Material.POTATO;
                case "BEETROOTS" -> Material.BEETROOT;
                case "COCOA" -> Material.COCOA_BEANS;
                case "SWEET_BERRY_BUSH" -> Material.SWEET_BERRIES;
                case "CAVE_VINES", "CAVE_VINES_PLANT" -> Material.GLOW_BERRIES;
                default -> null;
            };
        }
        ItemStack item = Menu.icon(material == null ? Material.PAPER : material, null,
                "XP : " + reward.xp(), "Argent : " + module.economy().formatUnit(reward.money()));
        ItemMeta meta = item.getItemMeta();
        // Nom de la créature, traduit dans la langue du joueur.
        if (source == Rewards.Source.MONSTRES || source == Rewards.Source.ELEVAGE) {
            meta.itemName(Component.translatable(EntityType.valueOf(name).translationKey(), NamedTextColor.WHITE));
        } else if (source == Rewards.Source.ENCHANTEMENT) {
            meta.itemName(Component.text("Par niveau d'XP dépensé", NamedTextColor.WHITE));
        }
        item.setItemMeta(meta);
        return item;
    }

    void join(Player player, Job job) {
        List<Job> active = module.book().active(player.getUniqueId());
        if (active.contains(job)) {
            player.sendMessage(module.messages().get("metier-deja", "metier", job.label()));
        } else if (active.size() >= max()) {
            player.sendMessage(module.messages().get("metier-limite", "max", max()));
        } else {
            module.attempts().run(player, () -> {
                module.book().setActive(player.getUniqueId(), job, true, System.currentTimeMillis());
                player.sendMessage(module.messages().get("metier-rejoint", "metier", job.label()));
            });
        }
    }

    /** On garde un métier un certain temps, sinon les 6 seraient faisables en alternant. */
    void leave(Player player, Job job) {
        JobStore.Row row = module.book().get(player.getUniqueId(), job);
        if (!row.active()) {
            player.sendMessage(module.messages().get("metier-pas-actif", "metier", job.label()));
            return;
        }
        long hours = Math.max(0, module.plugin().getConfig().getLong("metiers.duree-minimum"));
        long left = row.joinedAt() + hours * 3_600_000L - System.currentTimeMillis();
        if (left > 0) {
            player.sendMessage(module.messages().get("metier-trop-tot", "temps", Travel.duration(left)));
            return;
        }
        module.attempts().run(player, () -> {
            module.book().setActive(player.getUniqueId(), job, false, System.currentTimeMillis());
            player.sendMessage(module.messages().get("metier-quitte", "metier", job.label()));
        });
    }
}
