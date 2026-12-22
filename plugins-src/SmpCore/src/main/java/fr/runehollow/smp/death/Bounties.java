package fr.runehollow.smp.death;

import fr.runehollow.smp.util.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Argent promis à celui qui tue un joueur. Une prime reste en jeu tant que personne ne l'a gagnée. */
public final class Bounties {

    private final DeathModule module;
    private final Map<UUID, DeathStore.Bounty> bounties;

    Bounties(DeathModule module) throws SQLException {
        this.module = module;
        this.bounties = module.store().bounties();
    }

    /** 0 sans prime. */
    public long on(UUID player) {
        DeathStore.Bounty bounty = bounties.get(player);
        return bounty == null ? 0 : bounty.amount();
    }

    void open(Player player) {
        Menu menu = new Menu(54, "Primes");
        List<DeathStore.Bounty> sorted = bounties.values().stream()
                .sorted(Comparator.comparingLong(DeathStore.Bounty::amount).reversed()).limit(45).toList();
        int slot = 0;
        for (DeathStore.Bounty bounty : sorted) {
            boolean dead = module.hardcore().registry().dead(bounty.target()).isPresent();
            ItemStack head = Menu.icon(Material.PLAYER_HEAD, bounty.name(), "Prime : " + module.economy().format(bounty.amount()),
                    dead ? "Mort : la prime l'attend à son retour" : "Vivant");
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(module.plugin().getServer().getOfflinePlayer(bounty.target()));
            head.setItemMeta(meta);
            menu.set(slot++, head);
        }
        menu.set(49, Menu.icon(Material.GOLD_INGOT, sorted.isEmpty() ? "Aucune prime" : "Ajouter une prime", "/prime [joueur] [montant]"));
        menu.open(player);
    }

    void add(Player payer, Player target, long amount) {
        long min = Math.max(1, module.plugin().getConfig().getLong("primes.minimum"));
        if (payer.equals(target) || module.clans().registry().friends(payer.getUniqueId(), target.getUniqueId())) {
            payer.sendMessage(module.messages().get("prime-ami"));
            return;
        }
        if (amount < min) {
            payer.sendMessage(module.messages().get("prime-minimum", "montant", module.economy().format(min)));
            return;
        }
        module.attempts().run(payer, () -> {
            if (!module.economy().store().change(payer.getUniqueId(), -amount, "prime sur " + target.getName())) {
                payer.sendMessage(module.messages().get("pas-assez", "montant", module.economy().format(amount)));
                return;
            }
            DeathStore.Bounty bounty = new DeathStore.Bounty(target.getUniqueId(), target.getName(), on(target.getUniqueId()) + amount);
            try {
                module.store().setBounty(bounty);
            } catch (SQLException e) {
                module.economy().store().change(payer.getUniqueId(), amount, "remboursement prime");
                throw e;
            }
            bounties.put(bounty.target(), bounty);
            module.plugin().getServer().broadcast(module.messages().get("prime-ajoutee", "auteur", payer.getName(),
                    "joueur", target.getName(), "montant", module.economy().format(amount),
                    "total", module.economy().format(bounty.amount())));
        });
    }

    /** Un allié ne peut pas toucher la prime : le coup est déjà bloqué, sauf si le tir allié est permis. */
    void claim(Player victim, Player killer) {
        DeathStore.Bounty bounty = bounties.get(victim.getUniqueId());
        if (bounty == null || killer == null || killer.equals(victim)
                || module.clans().registry().friends(killer.getUniqueId(), victim.getUniqueId())) return;
        module.attempts().run(killer, () -> {
            // Retirée d'abord : elle ne peut pas être payée deux fois.
            module.store().clearBounty(bounty.target());
            if (!module.economy().store().change(killer.getUniqueId(), bounty.amount(), "prime de " + bounty.name())) {
                module.store().setBounty(bounty);
                return;
            }
            bounties.remove(bounty.target());
            module.plugin().getServer().broadcast(module.messages().get("prime-gagnee", "joueur", killer.getName(),
                    "victime", bounty.name(), "montant", module.economy().format(bounty.amount())));
        });
    }
}
