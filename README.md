# SiftSMP

SMP **hardcore Java x Bedrock** : Paper 26.3, Geyser et Floodgate, plus **SmpCore**,
notre plugin maison qui porte tout le gameplay. Même fonctionnement que HistoryCraft.

Le repo ne contient que les scripts, la config et le code. Le monde, les `.jar`
et les logs restent sur le VPS (`server/`, ignoré par git).

## Première installation

```bash
git clone https://github.com/newtom88/SiftSMP.git
cd SiftSMP
./siftsmp.sh setup
./siftsmp.sh start
```

Pour devenir admin, depuis `./siftsmp.sh console` : `op <ton-pseudo>`
(Ctrl+B puis D pour sortir sans arrêter le serveur).

## Mettre à jour

```bash
./siftsmp.sh deploy
```

Sauvegarde, `git pull`, arrêt, compilation, redémarrage. Si le `git pull` échoue,
le serveur continue de tourner.

## Commandes du script

| Commande | Effet |
|---|---|
| `start` / `stop` / `restart` | Démarre / arrête / redémarre |
| `console` | Ouvre la console |
| `cmd "say Salut"` | Envoie une commande |
| `status` / `logs` | État / journal en direct |
| `backup` | Sauvegarde dans `backups/` (garde les 7 dernières) |
| `update` | Met à jour Paper et les plugins, serveur arrêté |
| `deploy` | Tout-en-un depuis GitHub |

## Ports

| Port | Protocole | Pour |
|---|---|---|
| 25567 | TCP | Java (`JAVA_PORT` dans `versions.env`) |
| 19141 | UDP et TCP | Bedrock (`BEDROCK_PORT` dans `versions.env`) |

À ouvrir aussi dans le pare-feu de l'hébergeur s'il en a un.

## Commandes en jeu

| Commande | Qui | Effet |
|---|---|---|
| `/ames` | tous | Liste des morts, résurrection |
| `/rez <pseudo>` | admin | Résurrection gratuite, sans coeur perdu |
| `/smp totem [joueur] [nombre]` | admin | Donne des Totems d'âme |
| `/smp reload` | admin | Recharge la config (sauf la recette) |

Réglages : `server/plugins/SmpCore/config.yml`. Pour les versionner, copie le fichier
dans `config/plugins/SmpCore/config.yml` : il sera appliqué à chaque démarrage.

## À tester avant d'ouvrir

Une fois avec un compte Java, une fois avec un compte Bedrock.

- [ ] Mourir : le stuff tombe, le joueur est éjecté, il ne peut plus revenir
- [ ] Redémarrer le serveur : il est toujours refusé
- [ ] Fabriquer le totem, clic droit, choisir le mort, confirmer
- [ ] Revenir : spawn, 8 coeurs, protection de 30 s
- [ ] Mourir encore : la résurrection coûte 2 totems
- [ ] Quitter en plein combat : le stuff tombe, le joueur est mort
- [ ] `/rez` sur ce joueur : il revient sans rester bloqué sur l'écran de mort

## Modules

- [x] Hardcore et résurrection
- [ ] Économie, shop admin, hôtel de vente
- [ ] Clans et claims
- [ ] Métiers et quêtes de métier
- [ ] Quêtes générales
- [ ] Villageois améliorés
