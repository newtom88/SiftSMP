package fr.runehollow.smp.job;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Contenu de metiers.yml. */
public final class Rewards {

    /** Sections de metiers.yml, en minuscules dans le fichier. */
    public enum Source { BLOCS, MONSTRES, ELEVAGE, PECHE, FABRICATION, FONTE, ENCHANTEMENT }

    /** Argent en millièmes. */
    public record Reward(int xp, long money) {
    }

    private final Map<Job, Map<Source, Map<String, Reward>>> rewards = new EnumMap<>(Job.class);
    private final Set<String> blocks = new HashSet<>();

    /** Les noms inconnus sont signalés puis ignorés. */
    public static Rewards read(YamlConfiguration file, Consumer<String> warn) {
        Rewards result = new Rewards();
        for (Job job : Job.values()) {
            Map<Source, Map<String, Reward>> sources = new EnumMap<>(Source.class);
            result.rewards.put(job, sources);
            for (Source source : Source.values()) {
                ConfigurationSection section = file.getConfigurationSection(job.key() + "." + source.name().toLowerCase(Locale.ROOT));
                if (section == null) continue;
                Map<String, Reward> entries = new LinkedHashMap<>();
                for (String name : section.getKeys(false)) {
                    if (!known(source, name)) {
                        warn.accept("metiers.yml : nom inconnu " + name + " (" + job.key() + ")");
                        continue;
                    }
                    entries.put(name, new Reward(Math.clamp(section.getInt(name + ".xp"), 0, 100_000),
                            Math.clamp(Math.round(section.getDouble(name + ".argent") * 1000), 0, 1_000_000_000)));
                    if (source == Source.BLOCS) result.blocks.add(name);
                }
                sources.put(source, entries);
            }
        }
        return result;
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
            default -> Material.getMaterial(name) != null;
        };
    }

    /** null si cette action ne rapporte rien à ce métier. */
    public Reward get(Job job, Source source, String name) {
        return rewards.get(job).getOrDefault(source, Map.of()).get(name);
    }

    public Map<Source, Map<String, Reward>> of(Job job) {
        return rewards.get(job);
    }

    /** Ce bloc rapporte-t-il quelque chose à un métier ? */
    public boolean hasBlock(Material material) {
        return blocks.contains(material.name());
    }
}
