package fr.runehollow.smp.job;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;

/** Contenu des fichiers metiers/*.yml : actions, niveaux et quêtes. */
public final class JobConfig {

    /** Types d'actions, en minuscules dans les fichiers. */
    public enum Source { BLOCS, MONSTRES, ELEVAGE, PECHE, FABRICATION, CUISSON, POTIONS, ENCHANTEMENT }

    /** XP d'une action, fixe, gagnée seulement à partir du niveau indiqué. */
    public record Action(int xp, int level) {
    }

    public record Tier(long money, Map<Material, Integer> items, List<String> unlocks) {
    }

    public record Quest(String id, String name, Source source, List<String> targets, int goal, int level) {
    }

    /** Ce qu'il faut pour fabriquer (et utiliser, pour un objet maison). */
    public record Lock(Job job, int level) {
    }

    private final Map<Job, Map<Source, Map<String, Action>>> actions = new EnumMap<>(Job.class);
    private final Map<Job, Map<Integer, Tier>> tiers = new EnumMap<>(Job.class);
    private final Map<Job, Map<String, Quest>> quests = new EnumMap<>(Job.class);
    private final Map<String, Lock> locks = new LinkedHashMap<>();

    /** Les noms inconnus sont signalés puis ignorés. */
    public static JobConfig read(Function<Job, YamlConfiguration> files, Consumer<String> warn) {
        JobConfig result = new JobConfig();
        for (Job job : Job.values()) {
            YamlConfiguration file = files.apply(job);
            Consumer<String> say = text -> warn.accept("metiers/" + job.key() + ".yml : " + text);
            result.readActions(job, file, say);
            result.readTiers(job, file, say);
            result.readQuests(job, file, say);
        }
        return result;
    }

    private void readActions(Job job, YamlConfiguration file, Consumer<String> say) {
        Map<Source, Map<String, Action>> bySource = new EnumMap<>(Source.class);
        actions.put(job, bySource);
        for (Source source : Source.values()) {
            ConfigurationSection section = file.getConfigurationSection("actions." + source.name().toLowerCase(Locale.ROOT));
            if (section == null) continue;
            Map<String, Action> entries = new LinkedHashMap<>();
            for (String name : section.getKeys(false)) {
                if (!known(source, name)) {
                    say.accept("nom inconnu " + name);
                    continue;
                }
                entries.put(name, new Action(Math.clamp(section.getInt(name + ".xp"), 0, 100_000),
                        Math.clamp(section.getInt(name + ".niveau", 1), 1, Levels.MAX)));
            }
            bySource.put(source, entries);
        }
    }

    private void readTiers(Job job, YamlConfiguration file, Consumer<String> say) {
        Map<Integer, Tier> byLevel = new TreeMap<>();
        tiers.put(job, byLevel);
        for (int level = 2; level <= Levels.MAX; level++) {
            ConfigurationSection section = file.getConfigurationSection("niveaux." + level);
            if (section == null) continue;
            Map<Material, Integer> items = new LinkedHashMap<>();
            ConfigurationSection list = section.getConfigurationSection("objets");
            for (String name : list == null ? List.<String>of() : list.getKeys(false)) {
                Material material = Material.getMaterial(name);
                if (material == null) say.accept("objet inconnu " + name);
                else items.put(material, Math.clamp(list.getInt(name), 1, 256));
            }
            for (String name : section.getStringList("debloque")) {
                String key = name.toUpperCase(Locale.ROOT);
                if (CustomItem.parse(key).isEmpty() && Material.getMaterial(key) == null) say.accept("déblocage inconnu " + name);
                else locks.put(key, new Lock(job, level));
            }
            byLevel.put(level, new Tier(Math.max(0, section.getLong("argent")), items,
                    section.getStringList("debloque").stream().map(s -> s.toUpperCase(Locale.ROOT)).toList()));
        }
    }

    private void readQuests(Job job, YamlConfiguration file, Consumer<String> say) {
        Map<String, Quest> byId = new LinkedHashMap<>();
        quests.put(job, byId);
        ConfigurationSection section = file.getConfigurationSection("quetes");
        if (section == null) return;
        for (String id : section.getKeys(false)) {
            Source source;
            try {
                source = Source.valueOf(section.getString(id + ".action", "").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                say.accept("quête " + id + " : action inconnue");
                continue;
            }
            List<String> targets = section.getStringList(id + ".cibles");
            int level = Math.clamp(section.getInt(id + ".niveau", 1), 1, Levels.MAX);
            // Une quête doit porter sur des actions déjà débloquées, sinon elle serait infaisable.
            boolean possible = !targets.isEmpty() && targets.stream().allMatch(t -> {
                Action action = action(job, source, t);
                return action != null && action.level() <= level;
            });
            if (!possible) {
                say.accept("quête " + id + " : cible absente des actions, ou débloquée trop tard");
                continue;
            }
            byId.put(id, new Quest(id, section.getString(id + ".nom", id), source, targets,
                    Math.max(1, section.getInt(id + ".nombre")), level));
        }
    }

    private static boolean known(Source source, String name) {
        return switch (source) {
            case ENCHANTEMENT -> name.equals("NIVEAU");
            case MONSTRES, ELEVAGE -> {
                try {
                    EntityType.valueOf(name);
                    yield true;
                } catch (IllegalArgumentException e) {
                    yield false;
                }
            }
            default -> Material.getMaterial(name) != null || CustomItem.parse(name).isPresent();
        };
    }

    /** null si cette action ne concerne pas ce métier. */
    public Action action(Job job, Source source, String name) {
        return actions.get(job).getOrDefault(source, Map.of()).get(name);
    }

    public Map<Source, Map<String, Action>> actions(Job job) {
        return actions.get(job);
    }

    public Map<Integer, Tier> tiers(Job job) {
        return tiers.get(job);
    }

    public Map<String, Quest> quests(Job job) {
        return quests.get(job);
    }

    /** null si l'objet est libre. "name" : identifiant d'objet maison ou nom Minecraft. */
    public Lock lock(String name) {
        return locks.get(name);
    }

    public boolean hasBlock(Material material) {
        return actions.values().stream().anyMatch(m -> m.getOrDefault(Source.BLOCS, Map.of()).containsKey(material.name()));
    }
}
