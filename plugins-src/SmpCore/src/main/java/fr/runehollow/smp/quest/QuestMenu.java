package fr.runehollow.smp.quest;

import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.quest.QuestConfig.Chapter;
import fr.runehollow.smp.quest.QuestConfig.Quest;
import fr.runehollow.smp.quest.QuestConfig.Type;
import fr.runehollow.smp.util.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class QuestMenu {

    private final QuestModule module;

    public QuestMenu(QuestModule module) {
        this.module = module;
    }

    public void open(Player player) {
        UUID id = player.getUniqueId();
        Menu menu = new Menu(45, "Quêtes");
        int slot = 9;
        for (Chapter chapter : module.config().chapters().values()) {
            if (slot >= 27) break;
            long done = chapter.quests().stream().filter(q -> module.book().done(id, q)).count();
            String count = done + " sur " + chapter.quests().size();
            Quest current = module.book().current(id, module.config(), chapter);
            if (current != null) {
                menu.set(slot, Menu.icon(chapter.icon(), chapter.name(), count, "En cours : " + current.name(),
                        Menu.bar(module.book().progress(id, current), current.goal()), "Avancement : " + progress(id, current), "Clique pour voir"), p -> chapter(p, chapter));
            } else if (module.book().finished(id, chapter)) {
                menu.set(slot, Menu.icon(Material.LIME_WOOL, chapter.name(), count, "Chapitre terminé !"), p -> chapter(p, chapter));
            } else {
                Chapter before = module.config().chapters().get(chapter.after());
                menu.set(slot, Menu.icon(Material.BARRIER, chapter.name(), "Verrouillé",
                        "Termine d'abord : " + (before == null ? "?" : before.name())));
            }
            slot++;
        }
        menu.set(30, Menu.icon(Material.WRITABLE_BOOK, "Quêtes de métier", "3 nouvelles chaque jour"),
                module.jobs()::openQuests);
        menu.set(32, clan(player));
        menu.open(player);
    }

    private String progress(UUID player, Quest quest) {
        return module.book().progress(player, quest) + " / " + quest.goal();
    }

    private ItemStack clan(Player player) {
        Clan clan = module.clans().registry().of(player.getUniqueId()).orElse(null);
        if (clan == null) return Menu.icon(Material.GRAY_BANNER, "Objectif de clan", "Rejoins un clan pour y participer");
        QuestStore.Week week = module.week(clan);
        Quest quest = week == null ? null : module.config().clan().get(week.quest());
        if (quest == null) return Menu.icon(Material.GRAY_BANNER, "Objectif de clan", "Aucun cette semaine");
        return Menu.icon(week.done() ? Material.LIME_BANNER : Material.ORANGE_BANNER, "Objectif de clan : " + quest.name(),
                Menu.bar(week.progress(), week.goal()), week.done() ? "Réussi !" : week.progress() + " / " + week.goal() + ", tous membres confondus",
                "Récompense : " + module.economy().format(week.money()) + " dans la banque", "Nouvel objectif chaque lundi");
    }

    private void chapter(Player player, Chapter chapter) {
        UUID id = player.getUniqueId();
        Menu menu = new Menu(45, chapter.name());
        Quest current = module.book().current(id, module.config(), chapter);
        int slot = 9;
        for (Quest quest : chapter.quests()) {
            if (slot >= 36) break;
            List<String> lore = new ArrayList<>();
            Material icon;
            if (module.book().done(id, quest)) {
                icon = Material.LIME_STAINED_GLASS_PANE;
                lore.add("Terminée !");
            } else if (quest.equals(current)) {
                icon = Material.YELLOW_STAINED_GLASS_PANE;
                if (!quest.text().isEmpty()) lore.add(quest.text());
                lore.add(Menu.bar(module.book().progress(id, quest), quest.goal()));
                lore.add("Avancement : " + progress(id, quest));
                rewards(quest, lore);
                if (quest.type() == Type.LIVRAISON) lore.add("Clique pour donner les objets");
            } else {
                // Les quêtes à venir gardent leur part de surprise.
                icon = Material.GRAY_STAINED_GLASS_PANE;
                lore.add("À venir");
            }
            menu.set(slot++, Menu.icon(icon, icon == Material.GRAY_STAINED_GLASS_PANE ? "???" : quest.name(),
                    lore.toArray(String[]::new)), quest.equals(current) && quest.type() == Type.LIVRAISON ? p -> {
                module.deliver(p, quest);
                chapter(p, chapter);
            } : null);
        }
        menu.set(40, Menu.icon(Material.BARRIER, "Retour"), this::open);
        menu.open(player);
    }

    private void rewards(Quest quest, List<String> lore) {
        if (quest.money() > 0) lore.add("+ " + module.economy().format(quest.money()));
        quest.items().forEach((material, amount) ->
                lore.add("+ " + amount + " x " + material.name().toLowerCase(Locale.ROOT).replace('_', ' ')));
    }
}
