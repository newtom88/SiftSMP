# SiftSMP

SMP **hardcore Java x Bedrock** : Paper 26.3, Geyser, Floodgate et ViaVersion, plus **SmpCore**,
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
| `reset tout [graine]` | Nouveau monde et progression à zéro, après une sauvegarde vérifiée. Grades et sanctions restent |
| `reset joueurs` | Garde le monde, efface joueurs et progression |
| `whitelist on` / `off` | Bêta fermée : seuls les joueurs ajoutés entrent |
| `backup-auto on` / `off` | Sauvegarde chaque nuit (7 gardées, en plus des autres) |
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
| `/rez <pseudo> [vie\|tout]` | staff | Résurrection gratuite ; un menu choisit ce qui est rendu (stuff, argent, race, lieu...) |
| `/vide` | tous | Après le dragon : contrats de la semaine, Héraut du Vide, boutique |
| `/vide boss`, `/vide donner <joueur> <nombre>` | admin | Faire venir le Héraut, donner des Éclats |
| `/carte`, `/carte generer [dimension]`, `/carte pause` | admin | Créer la carte à l'avance |
| `/avantpostes` | tous | Lieux à capturer, et qui les tient |
| `/avantpostes definir <nom>`, `retirer <nom>` | admin | Placer un avant-poste là où l'on est, en retirer un |
| `/evenement` | tous | Événement surprise en cours |
| `/evenement lancer <meteorites\|marchand\|invasion>`, `fin` | admin | En lancer un, l'arrêter |
| `/clan historique` | membres | Qui a pris ou déposé quoi dans le coffre ; le chef peut le réserver aux officiers |
| `/masses` | tous | Qui possède les deux masses du serveur |
| `/masses liberer <densite\|breche>` | admin | Permettre d'en forger une autre |
| `/profil [joueur]` | tous | Fiche d'un joueur, même déconnecté |
| `/trade [joueur]` | tous | Échange sécurisé avec un joueur à côté de soi |
| `/signaler [joueur\|bug] [raison]` | tous | Prévenir le staff |
| `/race effets` | tous | Cacher ou montrer ses particules |
| `/smp totem [joueur] [nombre]` | admin | Donne des Totems d'âme |
| `/smp reload` | admin | Recharge la config (sauf la recette) |
| `/money [joueur]`, `/pay <joueur> <montant>`, `/baltop` | tous | Argent (`10k`, `2m` acceptés) |
| `/menu` | tous | Tout le serveur dans un menu, pratique sur Bedrock |
| `/shop [main\|catégorie\|objet]` | tous | Boutique du serveur : promos du jour, cours du moment, vente de tout l'inventaire |
| `/hdv`, `/hdv vendre <prix>` | tous | Hôtel de vente ; vend la pile tenue en main |
| `/spawn` | tous | Aller au spawn |
| `/spawn definir`, `/spawn rayon <blocs>` | admin | Déplacer le spawn, taille de la zone sûre (`/claim admin` pour y construire) |
| `/guide`, `/regles` | tous | Comprendre le serveur, relire les règles |
| `/recompense` | tous | Récompense quotidienne |
| `/collections` | tous | Livrer des objets contre des bonus permanents |
| `/classements` | tous | Les dix meilleurs de chaque domaine |
| `/esprit` | tous | Barre d'âme : passifs, sorts, seconde chance |
| `/esprit donner <joueur> <âmes>` | admin | Donner des âmes |
| `/clan niveau`, `coffre`, `home`, `sethome` | membres, officiers | Niveau de clan et ses avantages |
| `/homes` | tous | Menu des homes : aller, créer, supprimer |
| `/home [nom]`, `/sethome [nom]`, `/delhome <nom>` | tous | Homes, 5 max |
| `/rtp` | tous | Téléportation aléatoire : Overworld, Nether, End, Sift (à venir) |
| `/tpa <joueur>`, `/tpahere <joueur>` | tous | Rejoindre un joueur, ou le faire venir |
| `/tpaccept [joueur]`, `/tpdeny [joueur]` | tous | Répondre à une demande |
| `/clan`, `/clan aide` | tous | Clans : création, membres, banque, alliances |
| `/cc <message>` | tous | Chat du clan |
| `/claim`, `/unclaim` | officiers | Protéger ou libérer le chunk où l'on est |
| `/claims` | membres | Liste des claims, contour du chunk |
| `/claim admin` | admin | Ignorer les protections, ou libérer avec `/unclaim` |
| `/metier`, `/metier quetes` | tous | Niveaux, récompenses et déblocages ; quêtes du jour |
| `/metier top <metier>` | tous | Classement |
| `/metier set <joueur> <metier> <niveau>` | admin | Change un niveau, sans récompenses |
| `/metier objet <joueur> <objet>`, `/metier reload` | admin | Donne un objet maison, recharge `metiers/*.yml` |
| `/enchants` | tous | Enchantements de métier pour l'objet en main |
| `/quetes` | tous | Histoire, quêtes de métier, objectif de clan |
| `/quetes passer <joueur>`, `/quetes reload` | admin | Termine les quêtes en cours (test), recharge `quetes.yml` |
| `/race [joueur]` | tous | Voir sa race ou celle d'un joueur |
| `/pouvoir` | tous | Pouvoir de sa race, comme le clic droit à l'épée (mobile) |
| `/race set <joueur> <race\|aucune>` | admin | Change une race, pratique pour tester |
| `/tombes` | admin | Compter les tombes. `vides`, `autour <rayon>`, `joueur <pseudo>` ou `tout` les retire ; ajouter `confirmer` si du stuff serait détruit |
| `/fantome` | morts | Rejoindre un vivant de son clan, le spawn ou sa tombe |
| `/memorial` | tous | Les dernières morts et la plus longue vie |
| `/memorial poser`, `/memorial retirer` | admin | Texte flottant à l'endroit où l'on est |
| `/prime`, `/prime <joueur> <montant>` | tous | Primes en cours, en ajouter une |
| `/dimensions` | tous | Nether et End : ouverts ou fermés |
| `/dimensions bloquer <nether\|end> <durée>`, `/dimensions ouvrir <nether\|end>` | admin | Durée : `12h`, `3j`, `1j12h` |
| `/lunedesang`, `/lunedesang fin` | admin | La déclencher (de nuit) ou l'arrêter |
| `/largage`, `/largage lancer` | tous, admin | Lieu du largage, en lancer un |
| `/position` | tous | Cacher ou montrer sa position sur le site |
| `/api`, `/api nouvelle-cle` | admin | État de l'API du site ; remplacer la clé |
| `/spawners` | tous | Acheter un spawner : animaux pour tous, d'autres selon le niveau de métier ; clic sur un spawner posé pour l'améliorer |
| `/vendre <prix> [quantité]`, `/vendre stop` | tous | Boutique dans le coffre visé, pour l'objet en main |
| `/boutiques` | tous | Liste des boutiques de joueurs |
| `/guerre`, `/guerre declarer <clan> <mise> <délai>` | tous, chefs | Guerres de clans |
| `/tableau` | tous | Afficher ou cacher le tableau |
| `/eco <give\|take\|set> <joueur> <montant>` | admin | Gère l'argent |
| `/eco reload` | admin | Recharge `shop.yml` |

### API et site

SmpCore ouvre une API en **lecture seule** sur `http://127.0.0.1:8127`, réglable dans la section `api` de `config.yml`.
La clé est créée au premier démarrage dans `server/plugins/SmpCore/api-cle.txt`. Elle se met dans l'en-tête
`Authorization: Bearer <clé>`, jamais dans une page web ni dans Git.

| Adresse | Contenu |
|---|---|
| `/api/serveur` | Joueurs en ligne, vivants, morts, TPS, Lune de Sang, largage |
| `/api/joueurs` | Pseudo, race, clan, dimension et coordonnées |
| `/api/classements` | Richesse, métiers, clans, plus longues vies |
| `/api/carte` | Dimensions, taille, spawn et taille d'un morceau |
| `/api/carte/overworld/<x>/<z>.png` | Un morceau de 256 blocs (`x` = bloc / 256). 404 : pas encore dessiné, redemander |

Le dossier `site/` est un site prêt à l'emploi : carte, joueurs et classements, sans dépendance.

    cd site && pm2 start serveur.js --name siftsmp-site

Il écoute sur `127.0.0.1:3080` (variables `PORT` et `HOST`). Un reverse proxy dans Docker ne voit pas cette adresse :
donne alors à `HOST` l'adresse de la passerelle Docker, et garde le port fermé dans le pare-feu.

Réglages : `server/plugins/SmpCore/config.yml`, prix dans `shop.yml` à côté. Pour les versionner, copie le fichier
dans `config/plugins/SmpCore/config.yml` : il sera appliqué à chaque démarrage.

## Staff

Trois grades de départ (`admin`, `moderateur`, `guide`), à régler dans `config.yml`, section `grades`. On ne peut agir que
sur quelqu'un de moins haut que soi. Un opérateur passe au-dessus des grades.

| Commande | Effet |
|---|---|
| `/grade <joueur> <grade\|aucun>` | Donner ou retirer un grade |
| `/staff` | Mode staff : invisible, en vol, avec des outils. Ses affaires sont rendues en sortant |
| `/vanish` | Invisible sans changer de mode |
| `/warn <joueur> <motif>` | Avertir |
| `/mute <joueur> <durée\|perm> <motif>`, `/unmute` | Rendre muet : chat, messages privés et panneaux |
| `/expulser <joueur> <motif>` | Expulser |
| `/bannir <joueur> <durée\|perm> <motif>`, `/debannir` | Bannir |
| `/casier <joueur>` | Historique, et levée des sanctions en cours |
| `/freeze <joueur>` | Geler ou libérer |
| `/invsee <joueur>` | Inventaire en direct ; un admin peut confisquer en cliquant |
| `/signalements` | Traiter les signalements |
| `/anticheat` | Joueurs au comportement suspect |
| `/suivi [joueur]` | Argent gagné et son origine, sur 1 h et 24 h |
| `/topluck` | Qui trouve trop de minerais |
| `/clearlag info`, `lancer`, `maintenant` | État du serveur, nettoyage dans 1 min ou tout de suite |
| `/sc <message>` | Chat du staff |

## À tester avant d'ouvrir

Anti-triche, masses, guerres et événements :

- [ ] Jouer une heure normalement (sprint, glace, ailes, trident, bateau, sorts) : aucune alerte `[Anti-triche]`
- [ ] Forger deux masses : Densité puis Brèche. Une troisième est impossible, l'autre enchantement aussi
- [ ] Jeter une masse dans le vide : elle peut être forgée de nouveau
- [ ] Guerre : la zone est annoncée, la tenir seul donne des points
- [ ] Capturer un avant-poste, toucher le revenu, le perdre
- [ ] Largage : coffre fermé tant qu'un garde vit
- [ ] `/evenement lancer` pour les trois

Combat, carte, races, âmes et après-dragon :

- [ ] Quitter en plein combat : le corps reste 15 s avec le skin, l'armure et la vie. Le tuer fait une vraie mort
- [ ] Revenir avant la fin : on reprend sa place, avec la vie du corps. Couper le réseau : pas de corps
- [ ] Mort du corps : une tombe avec le stuff, et un inventaire vide au retour
- [ ] Cristal, ancre ou lit : l'auteur passe en combat ; aucun effet sur un membre du clan ou un débutant
- [ ] Redstone achetée à un clerc : refusée au `/shop`, même vendue par un membre du clan
- [ ] Bordure à 5 000 blocs du centre ; `/carte` avance quand personne ne joue
- [ ] Pouvoirs Humain, Zombie et Phantom, avec l'épée et avec `/pouvoir`
- [ ] `/esprit` : améliorer un sort, sort de sa race, changement de race après une mort
- [ ] `/vide boss` à plusieurs : phases, barre, butin selon les dégâts

Staff, échanges, lag et interface :

- [ ] Java avec le pack : fond des menus, barre d'âme, icônes du tableau, logo à la connexion et dans le Tab
- [ ] Java en refusant le pack : des symboles ordinaires, aucun carré vide
- [ ] Bedrock : icônes et barre d'âme lisibles, cadre des menus dessiné
- [ ] `/staff` puis de nouveau `/staff` : même endroit, même inventaire, même vie. Pareil après une déconnexion
- [ ] Un joueur sans grade ne voit pas un membre invisible (Tab, monde, liste des serveurs)
- [ ] `/mute`, `/bannir` 1 minute, puis `/casier` ; un modérateur ne peut pas sanctionner un admin
- [ ] Mourir, puis `/rez` : stuff à sa place, argent, race, compétences et lieu
- [ ] `/rez` d'un mort déconnecté : il retrouve tout en revenant
- [ ] `/trade` : changer une offre annule les validations ; s'éloigner annule l'échange
- [ ] Couper sa connexion devant des monstres : la mort est annulée, deux fois par jour au plus
- [ ] Une pile d'animaux : tuer tue toute la pile avec son butin, un seul si on est accroupi ; nourrir, tondre et attacher n'en concernent qu'un

Une fois avec un compte Java, une fois avec un compte Bedrock.

- [ ] Mourir : le stuff tombe, le joueur est éjecté, il ne peut plus revenir
- [ ] Redémarrer le serveur : il est toujours refusé
- [ ] Fabriquer le totem, clic droit, choisir le mort, confirmer
- [ ] Revenir : spawn, tous ses coeurs, protection de 30 s
- [ ] Mourir encore : la résurrection coûte 2 totems
- [ ] Quitter en plein combat : annonce à tous, sans mort
- [ ] `/rez` ramène un mort

Économie :

- [ ] `/menu` : chaque bouton, sur Java et Bedrock
- [ ] `/shop` : acheter, vendre, tout vendre, inventaire plein, pas assez d'argent
- [ ] « Remplir mon inventaire », « Vendre mon inventaire », plafond atteint en route
- [ ] `/hdv vendre 100` : l'objet quitte la main, un autre joueur l'achète, le vendeur reçoit 95
- [ ] Retirer une annonce, puis récupérer l'objet
- [ ] Mourir : argent, annonces et objets à récupérer effacés
- [ ] Au démarrage, aucune ligne `shop.yml : vente de ... désactivée`
- [ ] Vendre beaucoup d'un objet : son prix de vente baisse à l'heure pile suivante

Téléportations :

- [ ] `/sethome`, `/home`, `/delhome`, et refus du 6e home
- [ ] `/rtp` verrouillé : Nether et End jamais visités, End tant que le dragon vit
- [ ] `/rtp` dans chaque dimension, puis l'attente (5 min, 1 h ailleurs)
- [ ] Bouger ou prendre un coup annule ; impossible en combat
- [ ] `/tpa` et `/tpahere` acceptés puis refusés, sur Java et Bedrock

Races (`/race set` pour passer de l'une à l'autre) :

- [ ] À la connexion : menu obligatoire, joueur figé et invulnérable
- [ ] Départs : Zombie en grotte, Blaze dans le Nether, Ender au hasard
- [ ] Clic droit à l'épée : Creeper, Ender, Blaze ; sur Bedrock aussi, sinon `/pouvoir`
- [ ] Phantom : ailes collées, plastron rendu, rien ne tombe à la mort
- [ ] Golems, chats, villageois, eau, jour et nuit
- [ ] Mourir puis revenir : nouveau choix de race

Clans, à deux joueurs au moins :

- [ ] Créer (1 000 $), inviter, accepter ; tag dans le chat, le Tab et au-dessus de la tête
- [ ] Banque : dépôt par un membre, retrait refusé avant officier
- [ ] Impossible de se blesser entre membres et alliés
- [ ] Mort du chef : un autre prend sa place ; ressuscité, il retrouve son clan
- [ ] Mort du dernier vivant : clan éteint, banque perdue

Claims, avec un joueur hors du clan (un admin n'est pas exempté sans `/claim admin`) :

- [ ] 1 claim seul, 2 à deux membres, 3 à quatre
- [ ] L'étranger ne peut ni casser, ni poser, ni ouvrir ; un allié ouvre les portes, pas les coffres
- [ ] TNT, creeper, eau, lave et pistons s'arrêtent à la frontière
- [ ] Clan éteint ou dissous : claims libérés

Métiers :

- [ ] Miner, couper, récolter, tuer, pêcher, forger : l'XP monte dans le bon métier
- [ ] Bloc posé puis recassé, monstre de spawner, culture pas mûre : rien
- [ ] Marteaux en fer 2 x 2, en diamant 3 x 3, en netherite 5 x 5 ; murs, sol et plafond
- [ ] Marteau verrouillé, puis fabriqué et utilisable au niveau 4 (`/metier set`)
- [ ] Marteau, grande houe et hache s'arrêtent à la frontière d'un claim
- [ ] Cannes plus rapides, kit de réparation sur une armure usée
- [ ] Passer un niveau : argent et objets reçus, le surplus dans `/hdv`
- [ ] Finir les 3 quêtes : +1 % d'assiduité
- [ ] Aucun avertissement `metiers/...yml` au démarrage

Enchantements (`/metier set` niveau 17, `/eco give`, `/xp add <pseudo> 200 levels`) :

- [ ] `/enchants` sans objet, puis avec une pioche : prix et niveaux d'XP retirés
- [ ] Filon et Aimant ensemble ; accroupi, un seul minerai ; arrêt à la frontière d'un claim
- [ ] Passage en netherite et réparation à l'enclume : l'enchantement reste
- [ ] Un effet par métier au moins, sur Java et Bedrock

Arrivée (compte neuf) :

- [ ] Règles à accepter, puis race, puis kit et message d'arrivée
- [ ] Débutant : mourir garde le stuff et ramène au spawn ; PvP refusé dans les deux sens ; annonce de fin
- [ ] Spawn : ni casse, ni PvP, ni monstres ; un joueur en combat reste vulnérable
- [ ] `/recompense` : une seule fois par jour

Progression :

- [ ] Barre d'âme au-dessus de la barre d'objets, Java et Bedrock ; Focus et 4 sorts
- [ ] Seconde chance, y compris dans le vide et la lave
- [ ] `/shop` : promos du jour, objet en main, derniers achats, cours du moment, affichage
- [ ] `/race` : maîtrise choisie après 6 points, effet réel ; Éveil, Siphon, Mémoire et série dans `/esprit`
- [ ] `/race` : point gagné, compétence apprise, effet réel, perte à la mort
- [ ] Clan : niveau, coffre ouvert à deux, home ; `/collections`, `/classements`

Mort et fantômes, à deux joueurs :

- [ ] Mourir : tombe avec la tête, le stuff dedans, message au clan avec les coordonnées
- [ ] Un étranger ne peut pas l'ouvrir pendant 10 min ; le clan et le tueur, si
- [ ] Mourir dans la lave, dans l'eau et sous terre : la tombe reste accessible
- [ ] Fantôme : porte, vitre, trappe ; rien à casser, ouvrir, ramasser ni frapper ; les monstres l'ignorent
- [ ] Son clan le voit, les autres non ; `/fantome` rejoint un membre
- [ ] Ressusciter un fantôme connecté, puis un joueur déconnecté : survie normale, choix de race
- [ ] Prime versée au tueur ; mémorial posé puis mis à jour

Monde :

- [ ] Nether bloqué : portail, `/rtp`, départ du Blaze ; puis ouverture annoncée
- [ ] Lune de sang : barre rouge, monstres plus forts, butin doublé, lit refusé
- [ ] Largage : annonce, coffre, disparition une fois vidé
- [ ] Spawner : toucher de soie, repose, amélioration, 75 % d'XP en moins ; spawner à vache sur de l'herbe
- [ ] Boutique de joueur : achat par un étranger, stock vide, vendeur hors ligne
- [ ] Guerre : mises prélevées, points, gain dans la banque
- [ ] Tableau sur Java et Bedrock, `/tableau`

Textures (`textures/apercu.png`) :

- [ ] Java : demande à la connexion, puis `/metier objet` et `/smp totem` avec les nouvelles textures
- [ ] Bedrock : pack téléchargé, mêmes objets, et leur usage (miner, pêcher, boire, clic droit)
- [ ] Une pioche ordinaire garde son apparence
- [ ] Un objet fabriqué avant la mise à jour change après reconnexion

Toit du Nether et combat :

- [ ] `./siftsmp.sh status` : toit du Nether ouvert et attribute swap actif
- [ ] Bedrock : `/tp` au-dessus de Y 128 dans le Nether, poser et casser des blocs
- [ ] Attribute swap entre deux armes de la barre d'objets

Villageois (accroupi + clic droit pour le menu) :

- [ ] Ramasser puis poser : métier, niveau et offres identiques ; vente dans `/hdv`
- [ ] Verrou : un étranger ne peut ni échanger, ni frapper, ni ramasser
- [ ] Échanges illimités, puis pause de 2 minutes (pour tester : `echanges-avant-pause: 5`)
- [ ] Nouvelles offres sur un villageois jamais utilisé
- [ ] Suivre un joueur qui tient un bloc d'émeraude

Quêtes :

- [ ] Le chapitre I avance dans l'ordre et donne ses récompenses
- [ ] `/quetes passer` jusqu'au chapitre II : une quête de livraison prend les objets
- [ ] Objectif de clan : les actions des membres s'additionnent, argent dans la banque
- [ ] Aucun avertissement `quetes.yml` au démarrage

Chaque mouvement d'argent est noté dans la table `journal` de `economie.db`.

## Textures

Objets dans `textures/dessin.py`, icônes, menus, barre d'âme et logo dans `textures/interface.py`. Après une modification : `python3 textures/fabrique.py` (il faut `pillow`), puis
enregistrer dans git tous les fichiers produits. Le dépôt doit rester public : les joueurs Java y téléchargent le pack.

## Modules

- [x] Hardcore et résurrection
- [x] Économie, shop admin, hôtel de vente
- [x] Homes, RTP, TPA
- [x] Races
- [ ] Dimension Sift
- [x] Clans
- [x] Claims
- [x] Métiers, quêtes et enchantements de métier
- [x] Quêtes générales et objectif de clan
- [x] Villageois améliorés
- [x] Tombes, fantômes, mémorial, primes
- [x] Dimensions fermées, Lune de sang, largage, spawners
- [x] Boutiques de joueurs, guerres de clans, tableau
- [x] Spawn protégé, débutants, accueil, récompense quotidienne
- [x] Collections, classements, barre d'âme, niveaux de clan, compétences de race
- [x] Staff : grades, sanctions, mode staff, signalements, topluck
- [x] Résurrection complète, mort par lag, nettoyage, empilement
- [x] Profils, échanges, interface dessinée, effets de race
- [x] Fuite en combat, carte limitée, détection des reventes de villageois
- [x] Après le dragon : contrats, Héraut du Vide, Éclats
- [x] Anti-triche, anti-xray, suivi de l'argent, masses uniques
- [x] Contrôle avec de faux joueurs à chaque modification (`essais/joueurs.js`)
- [x] Zones de guerre, avant-postes, largage gardé, événements surprises
