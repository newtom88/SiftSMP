package fr.runehollow.smp.villager;

import com.destroystokyo.paper.entity.villager.Reputation;
import com.destroystokyo.paper.entity.villager.ReputationType;
import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Bag;
import fr.runehollow.smp.util.Messages;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Villageois transportables, verrouillés par clan, avec échanges rapides et réassort automatique. */
public final class VillagerModule {

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final ClanModule clans;
    private final Attempts attempts;
    private final NamespacedKey lock;
    private final NamespacedKey restocked;

    public VillagerModule(HardcoreModule hardcore, EconomyModule economy, ClanModule clans) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.clans = clans;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.lock = new NamespacedKey(hardcore.plugin(), "villageois_clan");
        this.restocked = new NamespacedKey(hardcore.plugin(), "villageois_reassort");
    }

    public void start() {
        VillagerItem item = new VillagerItem(this);
        VillagerListener listener = new VillagerListener(this, item, new VillagerMenu(this, item));
        plugin().getServer().getPluginManager().registerEvents(listener, plugin());
        plugin().getServer().getScheduler().runTaskTimer(plugin(), listener::lure, 20, 10);
    }

    // ─── Verrou ─────────────────────────────────────────────────────────

    /** Clan propriétaire, ou null. Un clan disparu ne verrouille plus rien. */
    Clan owner(Villager villager) {
        String id = villager.getPersistentDataContainer().get(lock, PersistentDataType.STRING);
        return id == null ? null : clans.registry().get(UUID.fromString(id)).orElse(null);
    }

    void setOwner(Villager villager, Clan clan) {
        if (clan == null) villager.getPersistentDataContainer().remove(lock);
        else villager.getPersistentDataContainer().set(lock, PersistentDataType.STRING, clan.id().toString());
    }

    Clan clanOf(Player player) {
        return clans.registry().of(player.getUniqueId()).orElse(null);
    }

    boolean allowed(Player player, Villager villager) {
        Clan owner = owner(villager);
        return owner == null || owner.member(player.getUniqueId()).isPresent();
    }

    // ─── Réassort ───────────────────────────────────────────────────────

    long delay() {
        return Math.max(0, plugin().getConfig().getLong("villageois.reassort")) * 60_000;
    }

    long restockIn(Villager villager) {
        Long last = villager.getPersistentDataContainer().get(restocked, PersistentDataType.LONG);
        return last == null ? 0 : Haggle.restockIn(last, System.currentTimeMillis(), delay());
    }

    /** Remplit le stock si le délai est passé. Les prix ne montent jamais avec la demande. */
    void refresh(Villager villager) {
        boolean due = restockIn(villager) == 0;
        List<MerchantRecipe> recipes = new ArrayList<>(villager.getRecipes());
        boolean used = false;
        for (MerchantRecipe recipe : recipes) {
            used |= recipe.getUses() > 0;
            if (due) recipe.setUses(0);
            recipe.setDemand(0);
        }
        villager.setRecipes(recipes);
        // Le délai part du premier échange suivant un réassort, pas d'une simple visite.
        if (due && used) {
            villager.getPersistentDataContainer().set(restocked, PersistentDataType.LONG, System.currentTimeMillis());
        }
    }

    // ─── Échange rapide ─────────────────────────────────────────────────

    /** Ce que paie ce joueur, remises comprises. */
    List<ItemStack> costs(Player player, Villager villager, MerchantRecipe recipe) {
        List<ItemStack> costs = new ArrayList<>();
        for (ItemStack ingredient : recipe.getIngredients()) {
            if (ingredient == null || ingredient.isEmpty()) continue;
            ItemStack cost = ingredient.clone();
            // Comme dans Minecraft, seul le premier objet profite des remises.
            if (costs.isEmpty()) {
                PotionEffect hero = player.getPotionEffect(PotionEffectType.HERO_OF_THE_VILLAGE);
                cost.setAmount(Haggle.price(cost.getAmount(), cost.getMaxStackSize(), recipe.getPriceMultiplier(),
                        reputation(villager, player), hero == null ? -1 : hero.getAmplifier()));
            }
            ItemStack last = costs.isEmpty() ? null : costs.getFirst();
            if (last != null && last.isSimilar(cost)) last.setAmount(last.getAmount() + cost.getAmount());
            else costs.add(cost);
        }
        return costs;
    }

    private static int reputation(Villager villager, Player player) {
        Reputation reputation = villager.getReputation(player.getUniqueId());
        if (reputation == null) return 0;
        return reputation.getReputation(ReputationType.MAJOR_POSITIVE) * 5
                + reputation.getReputation(ReputationType.MINOR_POSITIVE)
                + reputation.getReputation(ReputationType.TRADING)
                - reputation.getReputation(ReputationType.MINOR_NEGATIVE)
                - reputation.getReputation(ReputationType.MAJOR_NEGATIVE) * 5;
    }

    /** Les blocs d'émeraude comptent pour 9 émeraudes. */
    private static int owned(Player player, ItemStack cost) {
        int count = Bag.count(player, cost);
        return cost.isSimilar(new ItemStack(Material.EMERALD))
                ? count + 9 * Bag.count(player, new ItemStack(Material.EMERALD_BLOCK)) : count;
    }

    /** Nombre d'échanges possibles maintenant : stock, moyens et place. */
    int possible(Player player, Villager villager, MerchantRecipe recipe) {
        int most = Math.max(0, recipe.getMaxUses() - recipe.getUses());
        for (ItemStack cost : costs(player, villager, recipe)) most = Math.min(most, owned(player, cost) / cost.getAmount());
        return Math.min(most, Bag.room(player, recipe.getResult()) / recipe.getResult().getAmount());
    }

    /** Fait jusqu'à "wanted" échanges d'un coup. Retourne le nombre réalisé. */
    int trade(Player player, Villager villager, int index, MerchantRecipe expected, int wanted) {
        refresh(villager);
        if (index >= villager.getRecipeCount()) return 0;
        MerchantRecipe recipe = villager.getRecipe(index);
        // Les offres ont pu changer depuis l'ouverture du menu.
        if (!recipe.getResult().equals(expected.getResult())) return 0;
        int times = Math.min(wanted, possible(player, villager, recipe));
        if (times <= 0) return 0;
        for (ItemStack cost : costs(player, villager, recipe)) pay(player, cost, cost.getAmount() * times);

        ItemStack result = recipe.getResult();
        for (int left = result.getAmount() * times; left > 0; left -= result.getMaxStackSize()) {
            ItemStack part = result.clone();
            part.setAmount(Math.min(left, result.getMaxStackSize()));
            economy.give(player, part);
        }
        boolean first = recipe.getUses() == 0 && restockIn(villager) == 0;
        recipe.setUses(recipe.getUses() + times);
        villager.setRecipe(index, recipe);
        if (first) villager.getPersistentDataContainer().set(restocked, PersistentDataType.LONG, System.currentTimeMillis());

        if (recipe.hasExperienceReward()) {
            int xp = 0;
            for (int i = 0; i < times; i++) xp += ThreadLocalRandom.current().nextInt(3, 7);
            player.giveExp(xp);
        }
        Reputation reputation = villager.getReputation(player.getUniqueId());
        if (reputation == null) reputation = new Reputation();
        reputation.setReputation(ReputationType.TRADING,
                Math.min(25, reputation.getReputation(ReputationType.TRADING) + 2 * times));
        villager.setReputation(player.getUniqueId(), reputation);
        grow(villager, recipe.getVillagerExperience() * times);
        villager.getWorld().playSound(villager.getLocation(), Sound.ENTITY_VILLAGER_YES, 1, 1);
        return times;
    }

    private void pay(Player player, ItemStack cost, int amount) {
        int missing = amount - Bag.count(player, cost);
        if (missing > 0) {
            // Casse juste assez de blocs d'émeraude et rend la monnaie.
            int blocks = (missing + 8) / 9;
            Bag.remove(player, new ItemStack(Material.EMERALD_BLOCK), blocks);
            Bag.remove(player, cost, amount);
            int change = blocks * 9 - missing;
            if (change > 0) economy.give(player, new ItemStack(Material.EMERALD, change));
            return;
        }
        Bag.remove(player, cost, amount);
    }

    private void grow(Villager villager, int experience) {
        villager.setVillagerExperience(villager.getVillagerExperience() + experience);
        int level = Haggle.level(villager.getVillagerLevel(), villager.getVillagerExperience());
        // increaseLevel ajoute aussi les offres du nouveau niveau.
        if (level > villager.getVillagerLevel()) villager.increaseLevel(level - villager.getVillagerLevel());
    }

    // ─── Accès ──────────────────────────────────────────────────────────

    EconomyModule economy() {
        return economy;
    }

    Attempts attempts() {
        return attempts;
    }

    JavaPlugin plugin() {
        return hardcore.plugin();
    }

    Messages messages() {
        return hardcore.messages();
    }
}
