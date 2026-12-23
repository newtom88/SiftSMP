#!/usr/bin/env bash
# SiftSMP : gestion du serveur Minecraft Java x Bedrock
# Usage : ./siftsmp.sh {setup|deploy|update|start|stop|restart|console|status|logs|backup|backup-auto {on|off}|reset {tout|joueurs}|whitelist {on|off}|cmd "<commande>"}
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SERVER_DIR="$ROOT/server"
PLUGINS_DIR="$SERVER_DIR/plugins"
BACKUP_DIR="$ROOT/backups"
UA="siftsmp-updater/1.0 (github.com/siftsmp)"

# shellcheck source=versions.env
source "$ROOT/versions.env"

c_ok()   { printf '\033[32m✔ %s\033[0m\n' "$*"; }
c_info() { printf '\033[36m➜ %s\033[0m\n' "$*"; }
c_warn() { printf '\033[33m⚠ %s\033[0m\n' "$*"; }
die()    { printf '\033[31m✘ %s\033[0m\n' "$*" >&2; exit 1; }

need() { command -v "$1" >/dev/null 2>&1 || die "« $1 » manquant : lance d'abord ./siftsmp.sh setup"; }
running() { tmux has-session -t "$SESSION" 2>/dev/null; }
send() { tmux send-keys -t "$SESSION" "$1" Enter; }

# Télécharge $1 vers $2 via un fichier temporaire (pas de .jar à moitié écrit)
fetch() {
  local url="$1" out="$2" tmp
  tmp="$(mktemp "${out}.XXXX")"
  if curl -fsSL -A "$UA" -o "$tmp" "$url"; then
    mv -f "$tmp" "$out"
  else
    rm -f "$tmp"; return 1
  fi
}

java_major() {
  java -version 2>&1 | awk -F'"' '/version/ {split($2,v,"."); print v[1]; exit}'
}

# ─── Paper ──────────────────────────────────────────────────────────────
update_paper() {
  c_info "Paper $MC_VERSION : recherche de la dernière build…"
  local json url sha name
  json="$(curl -fsSL -A "$UA" "https://fill.papermc.io/v3/projects/paper/versions/$MC_VERSION/builds/latest")" \
    || die "Impossible de joindre l'API Paper pour $MC_VERSION (version inexistante ou pas encore de build stable ?)"
  url="$(jq -r '.downloads["server:default"].url // empty' <<<"$json")"
  sha="$(jq -r '.downloads["server:default"].checksums.sha256 // empty' <<<"$json")"
  name="$(jq -r '.downloads["server:default"].name // empty' <<<"$json")"
  [[ -n "$url" ]] || die "Réponse de l'API Paper inattendue : $json"
  # Version de l'API Paper (ex. 26.3.build.273-stable), utilisée pour compiler nos plugins
  local build channel
  build="$(jq -r '.id // empty' <<<"$json")"
  channel="$(jq -r '.channel // "stable"' <<<"$json" | tr '[:upper:]' '[:lower:]')"
  [[ -n "$build" ]] && echo "$MC_VERSION.build.$build-$channel" > "$SERVER_DIR/.paper-api-version"

  if [[ -f "$SERVER_DIR/paper.jar" && -n "$sha" ]] && \
     [[ "$(sha256sum "$SERVER_DIR/paper.jar" | cut -d' ' -f1)" == "$sha" ]]; then
    c_ok "Paper déjà à jour ($name)"; return
  fi
  fetch "$url" "$SERVER_DIR/paper.jar" || die "Échec du téléchargement de Paper"
  if [[ -n "$sha" ]]; then
    [[ "$(sha256sum "$SERVER_DIR/paper.jar" | cut -d' ' -f1)" == "$sha" ]] || die "Checksum Paper invalide"
  fi
  c_ok "Paper installé : $name"
}

# ─── Plugins ────────────────────────────────────────────────────────────
plugin_geysermc() {
  local project="$1" file="$2"
  fetch "https://download.geysermc.org/v2/projects/$project/versions/latest/builds/latest/downloads/spigot" \
        "$PLUGINS_DIR/$file"
}

plugin_modrinth() {
  local project="$1" file="$2" filter="${3:-}" api json url
  api="https://api.modrinth.com/v2/project/$project/version"
  local loaders='["paper","spigot","bukkit"]'
  json="$(curl -fsSL -A "$UA" -G "$api" \
          --data-urlencode "loaders=$loaders" \
          --data-urlencode "game_versions=[\"$MC_VERSION\"]")" || return 1
  if [[ "$(jq 'length' <<<"$json")" == "0" ]]; then
    c_warn "$project : aucune version marquée $MC_VERSION sur Modrinth, je prends la plus récente pour Paper"
    json="$(curl -fsSL -A "$UA" -G "$api" --data-urlencode "loaders=$loaders")" || return 1
  fi
  # Première version (la plus récente) qui contient un fichier correspondant au filtre
  url="$(jq -r --arg f "$filter" '
      [ .[] | [ .files[]? | select(($f == "") or (.filename | test($f))) ] | select(length > 0) ][0] as $c
      | if $c == null then empty else ( [ $c[] | select(.primary) ][0] // $c[0] ).url end' <<<"$json")"
  [[ -n "$url" ]] || return 1
  fetch "$url" "$PLUGINS_DIR/$file"
}

update_plugins() {
  mkdir -p "$PLUGINS_DIR"
  local source project file filter failed=0
  while IFS='|' read -r source project file filter; do
    [[ -z "${source// }" || "$source" == \#* ]] && continue
    c_info "Plugin $project…"
    if "plugin_$source" "$project" "$file" "$filter"; then
      c_ok "$project → plugins/$file"
    else
      c_warn "$project : échec du téléchargement (l'ancienne version reste en place s'il y en avait une)"
      failed=1
    fi
  done < "$ROOT/plugins.conf"
  return "$failed"
}

# ─── Plugins maison (plugins-src/*, compilés avec Maven) ─────────────────
build_custom_plugins() {
  local dir name api
  shopt -s nullglob
  local dirs=("$ROOT"/plugins-src/*/)
  shopt -u nullglob
  (( ${#dirs[@]} )) || return 0
  if ! command -v mvn >/dev/null || ! command -v javac >/dev/null; then
    c_warn "Maven ou le JDK manque : relance ./siftsmp.sh setup pour compiler les plugins maison"
    return 1
  fi
  api="$(cat "$SERVER_DIR/.paper-api-version" 2>/dev/null || true)"
  for dir in "${dirs[@]}"; do
    name="$(basename "$dir")"
    c_info "Compilation de $name…"
    if mvn -q -B -f "$dir/pom.xml" ${api:+-Dpaper.api.version="$api"} clean package; then
      cp -f "$dir/target/$name.jar" "$PLUGINS_DIR/$name.jar"
      c_ok "$name → plugins/$name.jar"
    else
      c_warn "$name : la compilation a échoué (l'ancienne version reste en place s'il y en avait une)"
    fi
  done
}

# ─── Configs versionnées (config/ → server/) ────────────────────────────
apply_config() {
  mkdir -p "$SERVER_DIR"
  cp -a "$ROOT/config/." "$SERVER_DIR/"
  sed -i "s/^server-port=.*/server-port=$JAVA_PORT/" "$SERVER_DIR/server.properties"
  # Choix faits avec « reset » et « whitelist », gardés hors de git
  local seed white=false
  seed="$(cat "$SERVER_DIR/.graine" 2>/dev/null || true)"
  [[ -f "$SERVER_DIR/.liste-blanche" ]] && white=true
  sed -i "/^level-seed=/d; s/^white-list=.*/white-list=$white/" "$SERVER_DIR/server.properties"
  echo "level-seed=$seed" >> "$SERVER_DIR/server.properties"
  set_geyser_port || true
  set_geyser_nether_roof
  set_attribute_swap
  set_anti_xray
}

# Paper met à jour l'équipement à chaque action, ce qui bloque l'attribute swap de Minecraft.
PAPER_CONFIG="$SERVER_DIR/config/paper-global.yml"
set_attribute_swap() {
  # Créé par Paper au premier démarrage : réglé au démarrage suivant.
  [[ -f "$PAPER_CONFIG" ]] || return 0
  local val=true
  [[ "${ATTRIBUTE_SWAP:-true}" == true ]] && val=false
  if grep -qE '^[[:space:]]*update-equipment-on-player-actions:' "$PAPER_CONFIG"; then
    sed -i -E "s/^([[:space:]]*update-equipment-on-player-actions:[[:space:]]*).*/\1$val/" "$PAPER_CONFIG"
  else
    c_warn "Option de l'attribute swap introuvable dans config/paper-global.yml"
  fi
}

# Anti-xray de Paper : les minerais enfermés dans la roche sont envoyés comme de la pierre.
# Mode 1, le plus léger pour les téléphones et les petites connexions.
set_anti_xray() {
  local file="$SERVER_DIR/config/paper-world-defaults.yml"
  # Créé par Paper au premier démarrage : réglé au démarrage suivant.
  [[ -f "$file" ]] || return 0
  if ! grep -qE '^[[:space:]]*anti-xray:' "$file"; then
    c_warn "Option anti-xray introuvable dans config/paper-world-defaults.yml"; return 0
  fi
  local range='/^[[:space:]]*anti-xray:/,/^[[:space:]]*use-permission:/'
  sed -i -E "$range s/^([[:space:]]*enabled:[[:space:]]*).*/\1${ANTI_XRAY:-true}/" "$file"
  sed -i -E "$range s/^([[:space:]]*engine-mode:[[:space:]]*).*/\11/" "$file"
  # Paper ne cache pas les débris antiques de lui-même
  if ! sed -n -E "${range}p" "$file" | grep -q 'ancient_debris'; then
    sed -i -E "$range s/^([[:space:]]*)hidden-blocks:[[:space:]]*\$/&\n\1- ancient_debris/" "$file"
  fi
}

anti_xray_on() {
  sed -n -E '/^[[:space:]]*anti-xray:/,/^[[:space:]]*use-permission:/p' "$SERVER_DIR/config/paper-world-defaults.yml" 2>/dev/null \
    | grep -E '^[[:space:]]*enabled:[[:space:]]*true' >/dev/null
}

# Toit du Nether pour Bedrock : Geyser fait passer le Nether pour l'End côté Bedrock (limite Y127 levée)
set_geyser_nether_roof() {
  [[ -f "$GEYSER_CONFIG" ]] || return 0
  local val="${BEDROCK_NETHER_ROOF:-false}" key found=0
  for key in above-bedrock-nether-building nether-roof-workaround; do
    if grep -qE "^[[:space:]]*$key:" "$GEYSER_CONFIG"; then
      sed -i -E "s/^([[:space:]]*$key:[[:space:]]*).*/\1$val/" "$GEYSER_CONFIG"
      found=1
    fi
  done
  (( found )) || c_warn "Option du toit du Nether introuvable dans la config Geyser : règle-la à la main"
}

GEYSER_CONFIG="$PLUGINS_DIR/Geyser-Spigot/config.yml"

# Met le port Bedrock de Geyser à BEDROCK_PORT (clé « port » de la section « bedrock: »).
# Retourne 1 si la config Geyser n'existe pas encore (premier démarrage).
set_geyser_port() {
  [[ -f "$GEYSER_CONFIG" ]] || return 1
  local tmp; tmp="$(mktemp)"
  awk -v p="$BEDROCK_PORT" '
    /^[^[:space:]#]/ { in_bedrock = ($0 ~ /^bedrock:/) }
    in_bedrock && !done && /^[[:space:]]+port:/ {
      match($0, /^[[:space:]]+port:[[:space:]]*/)
      $0 = substr($0, 1, RLENGTH) p; done = 1
    }
    { print }
    END { if (!done) exit 3 }
  ' "$GEYSER_CONFIG" > "$tmp" || {
    rm -f "$tmp"; c_warn "Clé bedrock.port introuvable dans la config Geyser : règle-la à la main ($BEDROCK_PORT)"; return 0; }
  cat "$tmp" > "$GEYSER_CONFIG"; rm -f "$tmp"
}

# ─── Commandes ──────────────────────────────────────────────────────────
cmd_update() {
  need curl; need jq
  if running; then die "Arrête le serveur avant la mise à jour : ./siftsmp.sh stop"; fi
  mkdir -p "$SERVER_DIR"
  update_paper
  update_plugins || c_warn "Certains plugins n'ont pas pu être mis à jour (voir ci-dessus)"
  build_custom_plugins || true
  apply_config
  c_ok "Mise à jour terminée"
}

# Récupère la dernière version sur GitHub et l'installe. La suite est exécutée par
# le script fraîchement téléchargé, pas par celui déjà chargé en mémoire.
cmd_deploy() {
  need git
  cmd_backup
  git -C "$ROOT" pull --ff-only || die "git pull a échoué : le serveur n'a pas été touché"
  exec "$ROOT/siftsmp.sh" _deploy
}

cmd_start() {
  need java; need tmux
  running && { c_warn "Le serveur tourne déjà (./siftsmp.sh console)"; return; }
  [[ -f "$SERVER_DIR/paper.jar" ]] || die "Paper absent : lance ./siftsmp.sh update"
  grep -qs '^eula=true' "$SERVER_DIR/eula.txt" || die "EULA non acceptée : lance ./siftsmp.sh setup"
  # Sans SmpCore, une mort ne bannirait personne : on refuse de démarrer.
  [[ -f "$PLUGINS_DIR/SmpCore.jar" ]] || die "SmpCore.jar absent (compilation échouée ?) : lance ./siftsmp.sh update"
  local jv; jv="$(java_major)"
  [[ "${jv:-0}" -ge 25 ]] || die "Java 25+ requis (trouvé : ${jv:-aucun})"

  apply_config
  # Flags d'Aikar, recommandés par PaperMC
  local flags="-Xms$MEMORY -Xmx$MEMORY -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 \
-XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 \
-XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 \
-XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 \
-XX:G1RSetUpdatingPauseTimePercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1 \
-Dusing.aikars.flags=https://mcflags.emc.gs -Daikars.new.flags=true"
  local first_run=0
  [[ -f "$GEYSER_CONFIG" ]] || first_run=1
  tmux new-session -d -s "$SESSION" -c "$SERVER_DIR" "java $flags -jar paper.jar --nogui"
  c_ok "Serveur démarré dans tmux (« $SESSION »). Console : ./siftsmp.sh console"

  # Premier démarrage : Geyser crée sa config avec le port 19132 → on la corrige puis on recharge Geyser
  if (( first_run )); then
    c_info "Premier démarrage : attente de la config Geyser pour passer le port Bedrock à $BEDROCK_PORT…"
    for _ in $(seq 1 180); do
      if [[ -f "$GEYSER_CONFIG" ]] && grep -qs 'Done (' "$SERVER_DIR/logs/latest.log"; then
        set_geyser_nether_roof
        set_geyser_port && send "geyser reload" && c_ok "Port Bedrock réglé sur $BEDROCK_PORT"
        return
      fi
      running || die "Le serveur s'est arrêté pendant le démarrage : ./siftsmp.sh logs"
      sleep 1
    done
    c_warn "Config Geyser pas encore créée : fais ./siftsmp.sh restart une fois le serveur lancé"
  fi
}

cmd_stop() {
  running || { c_info "Le serveur n'est pas lancé"; return; }
  c_info "Arrêt du serveur (sauvegarde du monde)…"
  send "stop"
  for _ in $(seq 1 90); do
    running || { c_ok "Serveur arrêté"; return; }
    sleep 1
  done
  c_warn "Toujours actif après 90 s : arrêt forcé"
  tmux kill-session -t "$SESSION" || true
}

cmd_console() {
  running || die "Le serveur n'est pas lancé"
  echo "Console du serveur — pour en sortir SANS l'arrêter : Ctrl+B puis D"
  sleep 1
  tmux attach -t "$SESSION"
}

cmd_status() {
  if running; then c_ok "En ligne (session tmux « $SESSION »)"; else c_warn "Hors ligne"; fi
  [[ -f "$SERVER_DIR/paper.jar" ]] && echo "Paper : $MC_VERSION · RAM : $MEMORY"
  # Valeurs lues dans les vrais fichiers du serveur, pas dans versions.env
  if grep -qsE '^[[:space:]]*(nether-roof-workaround|above-bedrock-nether-building):[[:space:]]*true' "$GEYSER_CONFIG"; then
    c_ok "Toit du Nether ouvert aux joueurs Bedrock"
  else c_warn "Toit du Nether fermé aux joueurs Bedrock"; fi
  if grep -qsE '^[[:space:]]*update-equipment-on-player-actions:[[:space:]]*false' "$PAPER_CONFIG"; then
    c_ok "Attribute swap actif"
  else c_warn "Attribute swap bloqué par Paper"; fi
  if anti_xray_on; then c_ok "Anti-xray actif"
  else c_warn "Anti-xray coupé (il s'active au deuxième démarrage)"; fi
  if night_installed; then c_ok "Sauvegarde automatique à ${NIGHT_HOUR} h"
  else c_warn "Pas de sauvegarde automatique : ./siftsmp.sh backup-auto on"; fi
}

cmd_logs() { tail -n 100 -f "$SERVER_DIR/logs/latest.log"; }

# "$1" : préfixe du fichier, "$2" : nombre à garder. Les sauvegardes de nuit sont comptées
# à part, sinon quelques deploy dans la journée effaceraient toutes les anciennes.
cmd_backup() {
  local prefix="${1:-siftsmp}" keep="${2:-$BACKUP_KEEP}"
  [[ -d "$SERVER_DIR" ]] || { c_warn "Rien à sauvegarder pour l'instant"; return; }
  mkdir -p "$BACKUP_DIR"
  local out; out="$BACKUP_DIR/$prefix-$(date +%Y%m%d-%H%M%S).tar.gz"
  local copies="$PLUGINS_DIR/SmpCore/sauvegarde" bases=()
  if running; then
    send "save-off"; send "save-all flush"
    # SmpCore copie lui-même ses bases : prises en pleine écriture, elles seraient abîmées
    rm -rf "$copies"; send "smp bases"; sleep 10
    for _ in {1..20}; do [[ -d "$copies" ]] && break; sleep 1; done
    if [[ -d "$copies" ]]; then
      bases=(--exclude='server/plugins/SmpCore/*.db' --exclude='server/plugins/SmpCore/*.db-wal' --exclude='server/plugins/SmpCore/*.db-shm'
             --transform='s|^server/plugins/SmpCore/sauvegarde/\(.*\)\.copie$|server/plugins/SmpCore/\1|')
    else c_warn "SmpCore n'a pas copié ses bases : elles sont prises telles quelles"; fi
  fi
  c_info "Sauvegarde vers $out…"
  tar -czf "$out" -C "$ROOT" \
      --exclude='server/*.jar' --exclude='server/plugins/*.jar' \
      --exclude='server/logs' --exclude='server/cache' \
      --exclude='server/libraries' --exclude='server/versions' \
      ${bases[@]+"${bases[@]}"} server || c_warn "tar a signalé un avertissement (fichier modifié pendant la copie ?)"
  if running; then send "save-on"; fi
  rm -rf "$copies"
  # Rotation : on garde les plus récentes
  ls -1t "$BACKUP_DIR/$prefix"-*.tar.gz 2>/dev/null | tail -n +$((keep + 1)) | xargs -r rm -f
  c_ok "Sauvegarde terminée ($(du -h "$out" | cut -f1))"
  if [[ -n "${BACKUP_DEST:-}" ]]; then
    if scp -q -B "$out" "$BACKUP_DEST"; then c_ok "Copie envoyée vers $BACKUP_DEST"
    else c_warn "Copie vers $BACKUP_DEST ratée : elle demande une clé SSH sans mot de passe"; fi
  fi
}

NIGHT_MARK="# siftsmp-nuit"
night_installed() { crontab -l 2>/dev/null | grep -qF "$NIGHT_MARK"; }

cmd_backup_auto() {
  need crontab
  # Les autres tâches cron de l'utilisateur sont gardées telles quelles
  local others; others="$(crontab -l 2>/dev/null | grep -vF "$NIGHT_MARK" || true)"
  case "${1:-}" in
    on)
      mkdir -p "$BACKUP_DIR"
      { [[ -z "$others" ]] || printf '%s\n' "$others"
        echo "0 $NIGHT_HOUR * * * '$ROOT/siftsmp.sh' _nuit >> '$BACKUP_DIR/nuit.log' 2>&1 $NIGHT_MARK"; } | crontab -
      c_ok "Sauvegarde chaque nuit à $NIGHT_HOUR h (heure du VPS), $NIGHT_KEEP gardées" ;;
    off)
      { [[ -z "$others" ]] || printf '%s\n' "$others"; } | crontab -
      c_ok "Sauvegarde automatique désactivée" ;;
    *) die "Usage : ./siftsmp.sh backup-auto {on|off}" ;;
  esac
}

cmd_whitelist() {
  case "${1:-}" in
    on)  touch "$SERVER_DIR/.liste-blanche"; running && send "whitelist on"
         c_ok "Liste blanche active : ajoute les joueurs avec whitelist add (Java) ou fwhitelist add (Bedrock)" ;;
    off) rm -f "$SERVER_DIR/.liste-blanche"; running && send "whitelist off"
         c_ok "Liste blanche désactivée : tout le monde peut entrer" ;;
    *) die "Usage : ./siftsmp.sh whitelist {on|off}" ;;
  esac
}

# Remet le serveur à neuf. Rien n'est effacé tant que la sauvegarde n'est pas vérifiée.
#   tout [graine] : nouveau monde, joueurs et progression à zéro
#   joueurs       : garde le monde construit, efface joueurs et progression
cmd_reset() {
  local mode="${1:-}" seed="${2:-}" data="$PLUGINS_DIR/SmpCore" ans defaults
  [[ "$mode" == tout || "$mode" == joueurs ]] || die "Usage : ./siftsmp.sh reset tout [graine]   ou   ./siftsmp.sh reset joueurs"
  [[ "$seed" =~ ^[A-Za-z0-9_-]*$ ]] || die "Graine invalide : lettres, chiffres, - et _ seulement"
  [[ "$mode" == tout || -z "$seed" ]] || die "Une graine n'a de sens qu'avec « reset tout »"
  [[ -f "$SERVER_DIR/world/level.dat" ]] || die "Aucun monde à remettre à zéro"

  echo
  if [[ "$mode" == tout ]]; then
    c_warn "Vont être EFFACÉS : l'Overworld, le Nether et l'End, constructions comprises (spawn aussi),"
  else
    c_warn "Le monde est gardé, avec ses coffres et ses tombes. Vont être EFFACÉS :"
  fi
  echo "  inventaires, stats et progrès, morts, argent, ventes, clans, claims, métiers, quêtes,"
  echo "  races, homes, primes, boutiques, guerres, blocage des dimensions."
  echo "Sont gardés : réglages, admins (ops), liste blanche, bannis, connexion Bedrock et sauvegardes."
  echo
  read -rp "Tape RESET en majuscules pour confirmer : " ans
  [[ "$ans" == RESET ]] || die "Annulé : rien n'a été touché"
  read -rp "Reprendre aussi les réglages d'origine (config.yml, shop.yml, quetes.yml, metiers/) ? (oui/non) " defaults

  local was_running=0
  running && was_running=1
  cmd_stop
  mkdir -p "$BACKUP_DIR"
  # Préfixe à part : la rotation ne supprime jamais cette sauvegarde
  local out; out="$BACKUP_DIR/avant-reset-$(date +%Y%m%d-%H%M%S).tar.gz"
  c_info "Sauvegarde complète vers $out…"
  tar -czf "$out" -C "$ROOT" --exclude='server/*.jar' --exclude='server/plugins/*.jar' --exclude='server/logs' \
      --exclude='server/cache' --exclude='server/libraries' --exclude='server/versions' server \
    || die "Sauvegarde ratée (disque plein ?) : rien n'a été effacé"
  # grep lit la liste jusqu'au bout : avec -q, tar serait coupé et « pipefail » y verrait une erreur
  tar -tzf "$out" | grep -xF 'server/world/level.dat' >/dev/null \
    || die "Sauvegarde illisible : rien n'a été effacé"
  c_ok "Sauvegarde vérifiée ($(du -h "$out" | cut -f1))"

  # staff.db reste : grades, bannissements et signalements ne sont pas de la progression
  find "$data" -maxdepth 1 -name '*.db*' ! -name 'staff.db*' -delete
  if [[ "$mode" == tout ]]; then
    # Le nouveau monde est à recréer depuis le début
    rm -f "$data/carte.yml" "$data/avant-postes.yml"
    # Les datapacks sont dans le monde : on les remet dans le nouveau
    local packs=""
    if [[ -n "$(ls -A "$SERVER_DIR/world/datapacks" 2>/dev/null)" ]]; then
      packs="$(mktemp -d)"; cp -a "$SERVER_DIR/world/datapacks" "$packs/"
    fi
    rm -rf "$SERVER_DIR/world" "$SERVER_DIR/world_nether" "$SERVER_DIR/world_the_end"
    if [[ -n "$packs" ]]; then mkdir -p "$SERVER_DIR/world"; mv "$packs/datapacks" "$SERVER_DIR/world/"; rmdir "$packs"; fi
    printf '%s' "$seed" > "$SERVER_DIR/.graine"
  else
    rm -rf "$SERVER_DIR/world/players" "$SERVER_DIR/world/playerdata" "$SERVER_DIR/world/stats" "$SERVER_DIR/world/advancements"
    rm -f "$SERVER_DIR/world/data/minecraft/scoreboard.dat"
  fi
  if [[ "$defaults" =~ ^[oOyY] ]]; then
    rm -rf "$data/config.yml" "$data/shop.yml" "$data/quetes.yml" "$data/metiers"
    c_ok "Réglages d'origine : ils seront recréés au démarrage"
  fi
  c_ok "Remise à zéro terminée"
  echo "Pour revenir en arrière : arrête le serveur, renomme le dossier server/, puis"
  echo "  tar -xzf '$out' -C '$ROOT' && ./siftsmp.sh update"
  if (( was_running )); then cmd_start; else c_info "Lance le serveur : ./siftsmp.sh start"; fi
}

cmd_setup() {
  c_info "Installation des dépendances (sudo)…"
  sudo apt-get update -qq
  sudo apt-get install -y -qq curl jq tmux ca-certificates gnupg maven

  local jv; jv="$( (command -v java >/dev/null && java_major) || echo 0)"
  # JDK (et pas seulement JRE) : il faut javac pour compiler les plugins maison
  if [[ "${jv:-0}" -lt 25 ]] || ! command -v javac >/dev/null; then
    c_info "Installation de Java 25 (JDK)…"
    if ! sudo apt-get install -y -qq openjdk-25-jdk-headless 2>/dev/null; then
      c_info "Pas de Java 25 dans les dépôts : ajout du dépôt Adoptium (Temurin)"
      curl -fsSL https://packages.adoptium.net/artifactory/api/gpg/key/public \
        | sudo gpg --dearmor --yes -o /etc/apt/trusted.gpg.d/adoptium.gpg
      echo "deb https://packages.adoptium.net/artifactory/deb $(. /etc/os-release && echo "$VERSION_CODENAME") main" \
        | sudo tee /etc/apt/sources.list.d/adoptium.list >/dev/null
      sudo apt-get update -qq
      sudo apt-get install -y -qq temurin-25-jdk
    fi
  fi
  c_ok "Java $(java_major)"

  mkdir -p "$SERVER_DIR" "$BACKUP_DIR"
  if ! grep -qs '^eula=true' "$SERVER_DIR/eula.txt"; then
    echo "Le serveur nécessite d'accepter l'EULA Minecraft : https://aka.ms/MinecraftEULA"
    read -rp "L'acceptes-tu ? (oui/non) " ans
    [[ "$ans" =~ ^[oOyY] ]] || die "EULA refusée, installation interrompue"
    echo "eula=true" > "$SERVER_DIR/eula.txt"
  fi

  if command -v ufw >/dev/null; then
    read -rp "Ouvrir les ports du serveur dans ufw ($JAVA_PORT/tcp, $BEDROCK_PORT/udp+tcp) ? (oui/non) " ans
    if [[ "$ans" =~ ^[oOyY] ]]; then
      sudo ufw allow "$JAVA_PORT/tcp" comment 'SiftSMP Java'
      sudo ufw allow "$BEDROCK_PORT/udp" comment 'SiftSMP Bedrock'
      sudo ufw allow "$BEDROCK_PORT/tcp" comment 'SiftSMP Bedrock NetherNet signaling'
    fi
  fi

  read -rp "Installer le service systemd (démarrage auto au boot) ? (oui/non) " ans
  if [[ "$ans" =~ ^[oOyY] ]]; then
    sed -e "s|%USER%|$(id -un)|g" -e "s|%DIR%|$ROOT|g" "$ROOT/systemd/siftsmp.service" \
      | sudo tee /etc/systemd/system/siftsmp.service >/dev/null
    sudo systemctl daemon-reload
    sudo systemctl enable siftsmp.service
    c_ok "Service installé : sudo systemctl start|stop|restart siftsmp"
  fi

  cmd_update
  c_ok "Setup terminé ! Lance le serveur : ./siftsmp.sh start (ou sudo systemctl start siftsmp)"
}

case "${1:-}" in
  setup)   cmd_setup ;;
  deploy)  cmd_deploy ;;
  _deploy)
    cmd_stop
    # En sous-shell : si la mise à jour échoue, on relance quand même l'ancienne version
    ( cmd_update ) || c_warn "Mise à jour échouée : redémarrage avec la version précédente"
    cmd_start ;;
  update)  cmd_update ;;
  start)   cmd_start ;;
  stop)    cmd_stop ;;
  restart) cmd_stop; cmd_start ;;
  console) cmd_console ;;
  status)  cmd_status ;;
  logs)    cmd_logs ;;
  backup)  cmd_backup ;;
  backup-auto) cmd_backup_auto "${2:-}" ;;
  reset)   cmd_reset "${2:-}" "${3:-}" ;;
  whitelist) cmd_whitelist "${2:-}" ;;
  _nuit)   cmd_backup nuit "$NIGHT_KEEP" ;;
  cmd)     running || die "Le serveur n'est pas lancé"; send "${2:?commande manquante}" ;;
  *) echo "Usage : $0 {setup|deploy|update|start|stop|restart|console|status|logs|backup|backup-auto {on|off}|reset {tout|joueurs}|whitelist {on|off}|cmd \"<commande>\"}"; exit 1 ;;
esac
