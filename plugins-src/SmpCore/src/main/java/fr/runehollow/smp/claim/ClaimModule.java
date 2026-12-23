package fr.runehollow.smp.claim;

import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.ClanLevel;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Messages;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Territoires des clans. */
public final class ClaimModule {

    public enum Access { NONE, ALLY, MEMBER }

    private final HardcoreModule hardcore;
    private final ClanModule clans;
    private final Attempts attempts;
    /** Admins qui ignorent les protections (/claim admin). Remis à zéro au redémarrage. */
    private final Set<UUID> bypass = new HashSet<>();
    private java.util.function.BiPredicate<UUID, UUID> siege = (owner, attacker) -> false;
    private ClaimStore store;
    private ClaimRegistry registry;

    public ClaimModule(HardcoreModule hardcore, ClanModule clans) {
        this.hardcore = hardcore;
        this.clans = clans;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
    }

    public void start() throws Exception {
        store = new ClaimStore(plugin().getDataFolder().toPath().resolve("claims.db"));
        registry = new ClaimRegistry(store);
        registry.prune(id -> clans.registry().get(id).isPresent());
        clans.onGone(id -> attempts.run(null, () -> registry.releaseAll(id)));

        // Ni /rtp ni départ de race chez quelqu'un ; ni home ni téléportation d'Ender chez un autre clan.
        SpotFinder.avoid(chunk -> registry.owner(spot(chunk)) != null);
        SpotFinder.forbid((player, at) -> access(player, at) == Access.NONE);

        plugin().getServer().getPluginManager().registerEvents(new ClaimProtection(this, hardcore.combat()), plugin());
        plugin().getServer().getScheduler().runTaskTimer(plugin(), this::checkExcess, 200, 1200);
        ClaimCommands commands = new ClaimCommands(this);
        for (String name : new String[]{"claim", "unclaim", "claims"}) {
            var command = plugin().getCommand(name);
            if (command == null) throw new IllegalStateException("Commande absente de plugin.yml : " + name);
            command.setExecutor(commands);
            command.setTabCompleter(commands);
        }
    }

    public void stop() {
        if (store != null) attempts.run(null, store::close);
    }

    private void checkExcess() {
        long hours = Math.max(1, plugin().getConfig().getLong("claims.delai-depassement"));
        for (Clan clan : new ArrayList<>(clans.registry().all())) {
            attempts.run(null, () -> {
                switch (registry.checkExcess(clan.id(), limit(clan), System.currentTimeMillis(), hours * 3_600_000L)) {
                    case STARTED -> clans.tell(clan, messages().get("claim-depassement", "max", limit(clan), "heures", hours));
                    case RELEASED -> clans.tell(clan, messages().get("claim-liberes", "max", limit(clan)));
                    default -> { }
                }
            });
        }
    }

    /** Les morts restent membres : une mort ne fait jamais perdre de claim. */
    int limit(Clan clan) {
        var config = plugin().getConfig();
        return ClaimRegistry.limit(clan.members().size(), config.getInt("clans.membres-max"),
                config.getInt("claims.base"), config.getInt("claims.membres-par-claim"))
                + ClanLevel.claims(clans.levels().level(clan.id()));
    }

    static Claim.Spot spot(Chunk chunk) {
        return new Claim.Spot(chunk.getWorld().getName(), chunk.getX(), chunk.getZ());
    }

    static Claim.Spot spot(Location at) {
        return new Claim.Spot(at.getWorld().getName(), at.getBlockX() >> 4, at.getBlockZ() >> 4);
    }

    static Claim.Spot spot(Block block) {
        return new Claim.Spot(block.getWorld().getName(), block.getX() >> 4, block.getZ() >> 4);
    }

    /** Ce lieu est-il dans un claim du clan de ce joueur ? Faux en zone libre. */
    public boolean home(UUID player, Location at) {
        UUID owner = registry.owner(spot(at));
        return owner != null && clans.registry().of(player).filter(c -> c.id().equals(owner)).isPresent();
    }

    public boolean home(Player player, Location at) {
        return home(player.getUniqueId(), at);
    }

    /** MEMBER partout où le chunk est libre. */
    Access access(Player player, Location at) {
        if (registry.isEmpty()) return Access.MEMBER;
        UUID owner = registry.owner(spot(at));
        if (owner == null || bypass.contains(player.getUniqueId())) return Access.MEMBER;
        // Au spawn, tout le monde ouvre les portes et utilise l'établi, comme un allié.
        if (owner.equals(ClaimRegistry.SPAWN) || owner.equals(ClaimRegistry.PUBLIC)) return Access.ALLY;
        Clan clan = clans.registry().of(player.getUniqueId()).orElse(null);
        if (clan == null) return Access.NONE;
        if (clan.id().equals(owner)) return Access.MEMBER;
        return clan.allies().contains(owner) ? Access.ALLY : Access.NONE;
    }

    /** Pendant une guerre, un clan peut avoir le droit de faire sauter les murs de l'autre. */
    public void siege(java.util.function.BiPredicate<UUID, UUID> rule) {
        siege = rule;
    }

    boolean besieged(UUID owner, Player attacker) {
        return attacker != null && clans.registry().of(attacker.getUniqueId()).filter(c -> siege.test(owner, c.id())).isPresent();
    }

    /** Zone protégée du spawn : personne n'en est membre. */
    public void zone(java.util.function.Predicate<Claim.Spot> covers) {
        registry.zone(covers);
    }

    /** Lieux publics du monde sauvage, comme les avant-postes. Le PvP y reste permis. */
    public void reserve(java.util.function.Predicate<Claim.Spot> covers) {
        registry.reserve(covers);
    }

    String ownerName(UUID owner) {
        if (owner.equals(ClaimRegistry.PUBLIC)) return "Avant-poste";
        return owner.equals(ClaimRegistry.SPAWN) ? "Spawn" : clans.registry().get(owner).map(Clan::name).orElse("?");
    }

    /** Trop près du spawn de l'Overworld, qui doit rester à tout le monde. */
    boolean nearSpawn(Chunk chunk) {
        World world = chunk.getWorld();
        if (!world.equals(SpotFinder.world(World.Environment.NORMAL))) return false;
        Location spawn = world.getSpawnLocation();
        int distance = Math.max(0, plugin().getConfig().getInt("claims.distance-spawn"));
        double dx = chunk.getX() * 16 + 8 - spawn.getX();
        double dz = chunk.getZ() * 16 + 8 - spawn.getZ();
        return dx * dx + dz * dz < (double) distance * distance;
    }

    /** Retourne true si le mode admin est maintenant actif. */
    boolean toggleBypass(Player player) {
        if (bypass.remove(player.getUniqueId())) return false;
        return bypass.add(player.getUniqueId());
    }

    boolean bypasses(Player player) {
        return bypass.contains(player.getUniqueId());
    }

    boolean inCombat(Player player) {
        return hardcore.combat().inCombat(player.getUniqueId());
    }

    public int count(UUID clan) {
        return registry.of(clan).size();
    }

    ClaimRegistry registry() {
        return registry;
    }

    ClanModule clans() {
        return clans;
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
