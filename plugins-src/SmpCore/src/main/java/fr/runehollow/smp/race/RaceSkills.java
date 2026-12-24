package fr.runehollow.smp.race;

import fr.runehollow.smp.race.RaceTree.Branch;
import fr.runehollow.smp.race.RaceTree.Skills;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Perks;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Arbre de compétences : les points viennent des monstres et des métiers. Tout est perdu avec la race. */
public final class RaceSkills {

    private final RaceModule module;
    private final Set<UUID> dirty = new HashSet<>();
    private Map<UUID, Skills> skills = new HashMap<>();
    private RaceStore store;

    RaceSkills(RaceModule module) {
        this.module = module;
    }

    void start(RaceStore store) throws java.sql.SQLException {
        this.store = store;
        skills = store.skills();
        module.plugin().getServer().getScheduler().runTaskTimer(module.plugin(), this::flush, 200, 200);
    }

    void flush() {
        if (dirty.isEmpty()) return;
        module.attempts().run(null, () -> {
            Map<UUID, Skills> changed = new HashMap<>();
            for (UUID id : dirty) changed.put(id, skills.get(id));
            store.saveSkills(changed);
            dirty.clear();
        });
    }

    void forget(UUID id) {
        if (skills.remove(id) != null) dirty.add(id);
    }

    private Skills of(Player player) {
        return skills.getOrDefault(player.getUniqueId(), Skills.NONE);
    }

    private void set(Player player, Skills next) {
        skills.put(player.getUniqueId(), next);
        dirty.add(player.getUniqueId());
    }

    String write(Player player) {
        Skills s = of(player);
        return s.xp() + ";" + s.power() + ";" + s.body() + ";" + s.will() + ";" + s.mastery();
    }

    void read(Player player, String saved) {
        String[] s = saved.split(";");
        set(player, new Skills(Long.parseLong(s[0]), Integer.parseInt(s[1]), Integer.parseInt(s[2]), Integer.parseInt(s[3]),
                // Une mort d'avant les maîtrises n'en a pas.
                s.length > 4 ? Integer.parseInt(s[4]) : 0));
        flush();
    }

    int level(Player player, Branch branch) {
        return of(player).level(branch);
    }

    boolean has(Player player, Mastery mastery) {
        Race race = module.race(player);
        return race == mastery.race() && Mastery.of(race, of(player).mastery()) == mastery;
    }

    public void gain(Player player, long xp) {
        if (module.race(player) == null) return;
        Skills before = of(player);
        Skills after = before.gain(xp);
        if (after.xp() == before.xp()) return;
        set(player, after);
        if (RaceTree.points(after.xp()) > RaceTree.points(before.xp())) {
            player.sendMessage(module.messages().get("competence-point", "nombre", after.free()));
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 0.8f);
        }
    }

    // ─── Effets ─────────────────────────────────────────────────────────

    /** Recharge du pouvoir en % : 100, 85, puis 70. */
    int cooldown(Player player) {
        return 100 - 15 * Math.min(2, level(player, Branch.POUVOIR));
    }

    boolean mastered(Player player) {
        return level(player, Branch.POUVOIR) == RaceTree.DEPTH;
    }

    /** Ce qui reste des faiblesses : 1, 0.75, 0.5, puis 0.25. */
    double weakness(Player player) {
        return 1 - 0.25 * level(player, Branch.VOLONTE);
    }

    /** XP de métier en plus pour un Humain, en %. */
    public int jobBonus(Player player) {
        return module.race(player) == Race.HUMAIN ? 5 * level(player, Branch.POUVOIR) + (has(player, Mastery.ERUDIT) ? 10 : 0) : 0;
    }

    /** Dégâts de nuit en plus pour un Zombie, en points de %. */
    int nightBonus(Player player) {
        return 10 * level(player, Branch.POUVOIR);
    }

    List<Perks.Perk> perks(Player player) {
        Race race = module.race(player);
        if (race == null) return List.of();
        List<Perks.Perk> perks = new ArrayList<>();
        int body = level(player, Branch.CORPS);
        if (body > 0) {
            perks.add(switch (race) {
                case HUMAIN -> new Perks.Perk("race_corps", Attribute.MAX_HEALTH, new int[]{2, 2, 4}[body - 1], false);
                case CREEPER -> new Perks.Perk("race_corps", Attribute.ARMOR, body, false);
                case ZOMBIE -> new Perks.Perk("race_corps", Attribute.KNOCKBACK_RESISTANCE, 0.1 * body, false);
                case ENDER -> new Perks.Perk("race_corps", Attribute.BLOCK_INTERACTION_RANGE, 0.5 * body, false);
                case BLAZE -> new Perks.Perk("race_corps", Attribute.ATTACK_DAMAGE, 0.04 * body, true);
                case PHANTOM -> new Perks.Perk("race_corps", Attribute.MAX_HEALTH, new int[]{2, 2, 4}[body - 1], false);
            });
            if (race == Race.HUMAIN && body >= 2) perks.add(new Perks.Perk("race_corps2", Attribute.ARMOR, 1, false));
            if (race == Race.PHANTOM && body >= 2) perks.add(new Perks.Perk("race_corps2", Attribute.ARMOR, 1, false));
        }
        if (has(player, Mastery.BLINDAGE)) perks.add(new Perks.Perk("race_maitrise", Attribute.ARMOR, 2, false));
        if (race == Race.PHANTOM) {
            perks.add(new Perks.Perk("race_pouvoir", Attribute.MOVEMENT_SPEED, 0.03 * level(player, Branch.POUVOIR), true));
        }
        if (race == Race.HUMAIN) {
            perks.add(new Perks.Perk("race_volonte", Attribute.SAFE_FALL_DISTANCE, level(player, Branch.VOLONTE), false));
        }
        return perks;
    }

    /** Textes des trois niveaux d'une branche. */
    private static List<String> texts(Race race, Branch branch) {
        return switch (branch) {
            case POUVOIR -> switch (race) {
                case HUMAIN -> List.of("XP de métier +5 %, recharge -15 %", "XP de métier +10 %, recharge -30 %", "XP de métier +15 %, absorption en plus");
                case ZOMBIE -> List.of("Dégâts de nuit +10 %, recharge -15 %", "Dégâts de nuit +20 %, recharge -30 %", "Dégâts de nuit +30 %, frénésie de 10 s");
                case PHANTOM -> List.of("Vitesse +3 %, recharge -15 %", "Vitesse +6 %, recharge -30 %", "Vitesse +9 %, rafale plus forte");
                case CREEPER -> List.of("Recharge -15 %", "Recharge -30 %", "Explosion plus puissante");
                case ENDER -> List.of("Recharge -15 %", "Recharge -30 %", "Téléportation jusqu'à 14 blocs");
                case BLAZE -> List.of("Recharge -15 %", "Recharge -30 %", "Trois boules de feu à la fois");
            };
            case CORPS -> switch (race) {
                case HUMAIN, PHANTOM -> List.of("1 coeur de plus", "1 coeur et 1 armure de plus", "2 coeurs et 1 armure de plus");
                case CREEPER -> List.of("Armure +1", "Armure +2", "Armure +3");
                case ZOMBIE -> List.of("Recul subi -10 %", "Recul subi -20 %", "Recul subi -30 %");
                case ENDER -> List.of("Portée de construction +0,5", "Portée de construction +1", "Portée de construction +1,5");
                case BLAZE -> List.of("Dégâts +4 %", "Dégâts +8 %", "Dégâts +12 %");
            };
            case VOLONTE -> switch (race) {
                case HUMAIN -> List.of("Chute sans dégâts +1 bloc", "Chute sans dégâts +2 blocs", "Chute sans dégâts +3 blocs");
                case CREEPER -> List.of("Chats et golems 25 % moins gênants", "50 % moins gênants", "75 % moins gênants");
                case ZOMBIE -> List.of("Golems et villageois 25 % moins hostiles", "50 % moins hostiles", "Les villageois acceptent d'échanger");
                case ENDER, BLAZE -> List.of("Dégâts de l'eau -25 %", "Dégâts de l'eau -50 %", "Dégâts de l'eau -75 %");
                case PHANTOM -> List.of("Peur des creepers -25 %", "Peur des creepers -50 %", "Plus affaibli le jour");
            };
        };
    }

    // ─── Menu ───────────────────────────────────────────────────────────

    void open(Player player, ItemStack summary) {
        Race race = module.race(player);
        if (race == null) return;
        Skills current = of(player);
        Menu menu = new Menu(54, race.label() + " : compétences");
        menu.set(4, summary);
        int points = RaceTree.points(current.xp());
        boolean full = points == RaceTree.MAX_POINTS;
        long from = points == 0 ? 0 : RaceTree.need(points);
        menu.set(8, Menu.icon(Material.EXPERIENCE_BOTTLE, "Points à dépenser : " + current.free(),
                full ? "Tous les points sont gagnés !" : Menu.bar(current.xp() - from, RaceTree.need(points + 1) - from),
                full ? "" : "Prochain point : " + current.xp() + " / " + RaceTree.need(points + 1),
                "Tue des monstres et travaille", "Tout est perdu si tu meurs"));
        String[] names = {"Pouvoir", "Corps", "Volonté"};
        Material[] icons = {Material.BLAZE_POWDER, Material.IRON_CHESTPLATE, Material.TOTEM_OF_UNDYING};
        for (Branch branch : Branch.values()) {
            int row = 9 * (branch.ordinal() + 1);
            int level = current.level(branch);
            menu.set(row + 2, Menu.icon(icons[branch.ordinal()], names[branch.ordinal()], level + " sur " + RaceTree.DEPTH));
            List<String> texts = texts(race, branch);
            for (int each = 1; each <= RaceTree.DEPTH; each++) {
                boolean next = each == level + 1;
                boolean ready = next && current.canLearn(branch);
                menu.set(row + 3 + each, Menu.icon(each <= level ? Material.LIME_STAINED_GLASS_PANE
                                : ready ? Material.YELLOW_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE,
                        names[branch.ordinal()] + " " + "I".repeat(each), texts.get(each - 1),
                        each <= level ? "Acquis !" : ready ? "Clique pour apprendre (1 point)"
                                : next ? "Il faut un point" : "Verrouillé"), ready ? p -> learn(p, race, branch, level, summary) : null);
            }
        }
        Mastery chosen = Mastery.of(race, current.mastery());
        menu.set(38, Menu.icon(Material.NETHER_STAR, "Maîtrise", chosen == null ? "Une seule des deux" : "Choisie : " + chosen.label(),
                "Prix : " + RaceTree.MASTERY_COST + " points", "Après " + RaceTree.MASTERY_NEEDS + " points dans les branches"));
        for (int i = 1; i <= 2; i++) {
            int choice = i;
            Mastery mastery = Mastery.of(race, i);
            Material icon = Material.matchMaterial(mastery.icon());
            boolean ready = current.canMaster();
            menu.set(38 + 2 * i, Menu.icon(icon == null ? Material.PAPER : icon, mastery.label(), mastery.text(),
                    mastery == chosen ? "Acquise !" : ready ? "Clique pour la choisir (" + RaceTree.MASTERY_COST + " points)"
                            : chosen != null ? "Verrouillé : tu as choisi " + chosen.label()
                            : current.branches() < RaceTree.MASTERY_NEEDS ? "Verrouillé : " + current.branches() + " points sur " + RaceTree.MASTERY_NEEDS + " dans les branches"
                            : "Il faut " + RaceTree.MASTERY_COST + " points à dépenser"),
                    ready ? p -> master(p, mastery, choice, summary) : null);
        }
        if (current.branches() > 0) {
            menu.set(49, Menu.icon(Material.GRINDSTONE, "Tout réapprendre", "Prix : " + price() + " niveaux d'XP Minecraft",
                    "Tu récupères tous tes points"), p -> reset(p, summary));
        }
        menu.open(player);
    }

    private void learn(Player player, Race race, Branch branch, int shown, ItemStack summary) {
        Skills current = of(player);
        // Mort, race changée ou double clic entre-temps.
        if (module.race(player) != race || current.level(branch) != shown || !current.canLearn(branch)) return;
        set(player, current.learn(branch));
        flush();
        player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 1.2f);
        open(player, summary);
    }

    private void master(Player player, Mastery mastery, int choice, ItemStack summary) {
        Skills current = of(player);
        if (module.race(player) != mastery.race() || !current.canMaster()) return;
        set(player, current.master(choice));
        flush();
        module.plugin().getServer().broadcast(module.messages().get("maitrise-choisie", "joueur", player.getName(), "maitrise", mastery.label()));
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.1f);
        open(player, summary);
    }

    private int price() {
        return Math.max(0, module.plugin().getConfig().getInt("races.reapprendre"));
    }

    private void reset(Player player, ItemStack summary) {
        if (module.race(player) == null) return;
        if (player.getLevel() < price()) {
            player.sendMessage(module.messages().get("enchant-xp", "niveaux", price()));
            return;
        }
        player.setLevel(player.getLevel() - price());
        set(player, of(player).reset());
        flush();
        open(player, summary);
    }
}
