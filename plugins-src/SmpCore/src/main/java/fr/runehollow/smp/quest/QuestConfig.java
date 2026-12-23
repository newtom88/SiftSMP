package fr.runehollow.smp.quest;

import fr.runehollow.smp.job.JobConfig;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Contenu de quetes.yml. */
public final class QuestConfig {

    public enum Type {
        // Mêmes actions que les métiers.
        BLOCS, MONSTRES, ELEVAGE, PECHE, FABRICATION, CUISSON, ENCHANTEMENT,
        /** Vendre : BOUTIQUE (nombre d'objets) ou HDV (nombre d'annonces). */
        VENTE,
        /** Ressusciter un joueur avec le Totem d'âme. */
        RESURRECTION,
        /** Progrès de Minecraft, par exemple nether/find_fortress. */
        PROGRES,
        /** Situation du joueur : CLAN, CLAIM, HOME, ARGENT, NIVEAU (meilleur métier). */
        ETAT,
        /** Objets à donner depuis le menu. */
        LIVRAISON;

        /** Vérifié régulièrement au lieu d'être compté. */
        boolean watched() {
            return this == PROGRES || this == ETAT;
        }
    }

    public record Quest(String id, String name, String text, Type type, List<String> targets, int goal,
                        long money, Map<Material, Integer> items) {
    }

    /** "after" : chapitre à finir avant, ou vide. */
    public record Chapter(String id, String name, Material icon, String after, List<Quest> quests) {
    }

    private final Map<String, Chapter> chapters = new LinkedHashMap<>();
    /** Objectifs de clan : nombre et argent sont comptés par membre vivant. */
    private final Map<String, Quest> clan = new LinkedHashMap<>();

    /** "countable" dit si casser ce bloc est suivi par le plugin. Les erreurs sont signalées puis ignorées. */
    public static QuestConfig read(YamlConfiguration file, Predicate<String> countable, Consumer<String> warn) {
        QuestConfig result = new QuestConfig();
        Consumer<String> say = text -> warn.accept("quetes.yml : " + text);
        Set<String> ids = new HashSet<>();
        ConfigurationSection chapters = file.getConfigurationSection("chapitres");
        for (String id : chapters == null ? List.<String>of() : List.copyOf(chapters.getKeys(false))) {
            ConfigurationSection section = chapters.getConfigurationSection(id);
            ConfigurationSection list = section == null ? null : section.getConfigurationSection("quetes");
            if (list == null) continue;
            String after = section.getString("apres", "");
            // Seul un chapitre déjà lu est accepté : impossible de créer une boucle.
            if (!after.isEmpty() && !result.chapters.containsKey(after)) {
                say.accept("chapitre " + id + " : \"apres: " + after + "\" doit être un chapitre placé plus haut");
                continue;
            }
            List<Quest> quests = new ArrayList<>();
            for (String key : list.getKeys(false)) {
                Quest quest = quest(key, list.getConfigurationSection(key), countable, say);
                if (quest == null) continue;
                if (ids.add(key)) quests.add(quest);
                else say.accept("quête " + key + " en double");
            }
            if (quests.isEmpty()) continue;
            Material icon = Material.matchMaterial(section.getString("icone", "BOOK"));
            result.chapters.put(id, new Chapter(id, section.getString("nom", id),
                    icon == null ? Material.BOOK : icon, after, List.copyOf(quests)));
        }
        ConfigurationSection clan = file.getConfigurationSection("clan");
        for (String key : clan == null ? List.<String>of() : List.copyOf(clan.getKeys(false))) {
            Quest quest = quest(key, clan.getConfigurationSection(key), countable, say);
            if (quest == null) continue;
            if (quest.type().watched() || quest.type() == Type.LIVRAISON) say.accept("clan " + key + " : type impossible pour un clan");
            else result.clan.put(key, quest);
        }
        return result;
    }

    /** Quêtes sans chapitre, répétées chaque semaine. Seules les actions comptées sont possibles. */
    public static Map<String, Quest> contracts(ConfigurationSection list, Predicate<String> countable, Consumer<String> say) {
        Map<String, Quest> found = new LinkedHashMap<>();
        for (String key : list == null ? List.<String>of() : List.copyOf(list.getKeys(false))) {
            Quest quest = quest(key, list.getConfigurationSection(key), countable, say);
            if (quest == null) continue;
            if (quest.type().watched() || quest.type() == Type.LIVRAISON) say.accept("contrat " + key + " : type impossible");
            else found.put(key, quest);
        }
        return found;
    }

    private static Quest quest(String id, ConfigurationSection section, Predicate<String> countable, Consumer<String> say) {
        if (section == null) return null;
        Type type;
        try {
            type = Type.valueOf(section.getString("type", "").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            say.accept("quête " + id + " : type inconnu");
            return null;
        }
        List<String> targets = section.getStringList("cibles");
        if (type == Type.RESURRECTION) targets = List.of("JOUEUR");
        if (type == Type.ENCHANTEMENT) targets = List.of("NIVEAU");
        for (String target : targets) {
            if (!known(type, target, countable)) {
                say.accept("quête " + id + " : cible inconnue ou non suivie " + target);
                return null;
            }
        }
        if (targets.isEmpty()) {
            say.accept("quête " + id + " : aucune cible");
            return null;
        }
        Map<Material, Integer> items = new LinkedHashMap<>();
        ConfigurationSection list = section.getConfigurationSection("objets");
        for (String name : list == null ? List.<String>of() : List.copyOf(list.getKeys(false))) {
            Material material = Material.getMaterial(name);
            if (material == null) say.accept("quête " + id + " : objet inconnu " + name);
            else items.put(material, Math.clamp(list.getInt(name), 1, 256));
        }
        return new Quest(id, section.getString("nom", id), section.getString("texte", ""), type, List.copyOf(targets),
                type == Type.PROGRES ? 1 : Math.max(1, section.getInt("nombre", 1)),
                Math.max(0, section.getLong("argent")), items);
    }

    private static boolean known(Type type, String target, Predicate<String> countable) {
        return switch (type) {
            case BLOCS -> countable.test(target);
            case VENTE -> target.equals("BOUTIQUE") || target.equals("HDV");
            case RESURRECTION, ENCHANTEMENT -> true;
            case PROGRES -> target.matches("[a-z0-9_/.:-]+");
            case ETAT -> List.of("CLAN", "CLAIM", "HOME", "ARGENT", "NIVEAU").contains(target);
            case LIVRAISON -> Material.getMaterial(target) != null;
            default -> JobConfig.known(JobConfig.Source.valueOf(type.name()), target);
        };
    }

    public Map<String, Chapter> chapters() {
        return chapters;
    }

    public Map<String, Quest> clan() {
        return clan;
    }
}
