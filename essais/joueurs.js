// De faux joueurs sur un vrai serveur : ils cliquent, se battent, meurent et reviennent.
// Lancé par GitHub Actions seulement, sur un serveur jetable en mode hors ligne.
const mineflayer = require('mineflayer')
const { execFileSync, spawn } = require('child_process')
const fs = require('fs')

const LOG = 'server/logs/latest.log'
const sleep = ms => new Promise(done => setTimeout(done, ms))
const results = []

function check (name, ok, detail = '') {
  results.push(ok)
  console.log(`${ok ? 'OK    ' : 'ERREUR'} ${name}${ok ? '' : ' : ' + detail}`)
}

/** Tape une commande dans la console et rend ce qu'elle a affiché. */
async function console_ (command, wait = 1200) {
  const from = fs.statSync(LOG).size
  execFileSync('./siftsmp.sh', ['cmd', command])
  await sleep(wait)
  return fs.readFileSync(LOG).subarray(from).toString()
}

async function join (name) {
  const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25567, username: name, auth: 'offline', version: '26.1' })
  bot.heard = []
  bot.on('messagestr', text => bot.heard.push(text))
  // mineflayer ignore ce paquet : le texte au-dessus de la barre d'objets.
  bot._client.on('action_bar', packet => bot.heard.push(require('prismarine-chat')(bot.registry).fromNotch(packet.text).toString()))
  bot.on('error', error => console.log(name, 'erreur', error.message))
  bot.on('kicked', reason => console.log(name, 'expulsé', JSON.stringify(reason)))
  bot.on('resourcePack', () => bot.acceptResourcePack())
  await new Promise((done, fail) => {
    bot.once('spawn', done)
    setTimeout(() => fail(new Error(name + " n'est pas entré")), 60000)
  })
  await sleep(4500)
  return bot
}

/** Envoie une commande et rend les messages reçus ensuite. */
async function says (bot, command, wait = 1500) {
  bot.heard = []
  bot.chat(command)
  await sleep(wait)
  return bot.heard.join(' | ')
}

async function click (bot, slot) {
  if (!bot.currentWindow) throw new Error(bot.username + " n'a pas de menu ouvert")
  bot.clickWindow(slot, 0, 0).catch(() => {})
  await sleep(1200)
}

async function hit (bot, target) {
  await bot.lookAt(target.position.offset(0, 1, 0), true)
  bot.attack(target)
  await sleep(700)
}

const near = (bot, name) => bot.nearestEntity(e => e.name === name && e.position.distanceTo(bot.entity.position) < 6)

async function main () {
  await console_('forceload add 280 280 340 340', 6000)
  await console_('fill 295 149 295 315 149 315 stone')
  await console_('fill 295 150 295 315 155 315 air')
  await console_('time set midnight')
  // Seulement les monstres des essais : ceux de la nuit se glisseraient entre deux coups.
  await console_('gamerule spawn_mobs false')
  await console_('kill @e[type=!player]')

  let alpha = await join('Alpha')
  const beta = await join('Beta')
  for (const name of ['Alpha', 'Beta']) {
    await console_(`race set ${name} humain`)
    await console_(`eco give ${name} 20000`)
  }
  await sleep(3000)
  for (const bot of [alpha, beta]) if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
  await console_('tp Alpha 300 150 300')
  await console_('tp Beta 302 150 300', 3000)
  // Les monstres de la nuit ne doivent pas fausser les coeurs mesurés.
  await console_('effect give @a resistance infinite 4 true')

  // ─── Menus et coeurs bonus ───
  await console_('esprit donner Alpha 1000')
  await says(alpha, '/esprit')
  await click(alpha, 10)
  if (alpha.currentWindow) alpha.closeWindow(alpha.currentWindow)
  await sleep(2500)
  await console_('effect give Alpha instant_health 1 5')
  let health = await console_('data get entity Alpha Health')
  check('un passif acheté au menu donne un coeur', health.includes('22.0f'), health)
  alpha.quit()
  await sleep(5000)
  alpha = await join('Alpha')
  health = await console_('data get entity Alpha Health')
  check('les coeurs bonus restent pleins après une reconnexion', health.includes('22.0f'), health)

  // ─── Marteau : l'XP de tous les blocs ───
  const jobXp = () => Number(execFileSync('sqlite3', ['-readonly', 'server/plugins/SmpCore/progression.db',
    "SELECT xp FROM levels WHERE job = 'MINEUR' ORDER BY xp DESC LIMIT 1"]).toString())
  // Trop près, l'autre joueur ramasserait une partie des orbes.
  await console_('tp Beta 313 150 313')
  await console_('metier set Alpha mineur 10')
  await console_('metier objet Alpha marteau_diamant')
  await console_('fill 299 150 303 301 152 303 lapis_ore')
  await console_('experience set Alpha 0 levels')
  await console_('experience set Alpha 0 points', 12000)
  const before = jobXp()
  await alpha.equip(alpha.inventory.items().find(i => i.name === 'diamond_pickaxe'), 'hand')
  await sleep(500)
  alpha.heard = []
  await alpha.dig(alpha.blockAt(alpha.entity.position.offset(0, 1, 3)), true)
  await sleep(1500)
  const bar = alpha.heard.filter(text => text.includes('Mineur')).join(' | ')
  // Une orbe ne se ramasse pas toujours du premier coup : on les ramène plusieurs fois.
  for (let i = 0; i < 4; i++) await console_('execute as @e[type=experience_orb] run tp @s Alpha', 2000)
  const left = await console_('fill 299 150 303 301 152 303 air')
  check('le marteau casse les 9 blocs', /No blocks were filled/.test(left), left)
  const levels = Number(((await console_('experience query Alpha levels')).match(/has (\d+) experience/) || [0, 0])[1])
  await sleep(11000)
  const gained = jobXp() - before
  // 9 x 16 XP, plus 10 % pour un Humain.
  check("marteau : l'XP de métier compte les 9 blocs", gained === 15840, gained / 100 + ' XP au lieu de 158,4')
  check("marteau : le message montre le total", bar.includes('+158 XP'), bar)
  // Un minerai de lapis donne 2 à 5 points : à lui seul, il ne fait jamais passer le niveau 2 (16 points).
  check("marteau : les orbes des 9 blocs tombent", levels >= 2, levels + ' niveau')

  // ─── Filon : seul, puis sur un marteau ───
  await console_('clear Alpha diamond_pickaxe')
  const filon = 'custom_data={PublicBukkitValues:{"smpcore:ench_filon":3}}'
  for (const [name, tool] of [['Filon', 'pioche'], ['Filon sur un marteau', 'marteau']]) {
    if (tool === 'pioche') await console_(`give Alpha diamond_pickaxe[${filon}]`)
    else {
      await console_('metier objet Alpha marteau_diamant')
      await alpha.equip(alpha.inventory.items().find(i => i.name === 'diamond_pickaxe'), 'hand')
      // Acheté au menu, comme un vrai joueur.
      await console_('metier set Alpha mineur 20')
      await console_('eco give Alpha 1000000')
      await console_('experience set Alpha 500 levels')
      await says(alpha, '/enchants')
      for (let i = 0; i < 3; i++) await click(alpha, 10)
      if (alpha.currentWindow) alpha.closeWindow(alpha.currentWindow)
      const held = await console_('data get entity Alpha SelectedItem')
      check('Filon III se pose sur un marteau', /ench_filon": 3/.test(held), held)
      await console_('metier set Alpha mineur 10')
    }
    // 18 minerais en deux épaisseurs.
    await console_('fill 299 150 303 301 152 304 lapis_ore')
    await console_('experience set Alpha 0 levels')
    await console_('experience set Alpha 0 points', 12000)
    const start = jobXp()
    await alpha.equip(alpha.inventory.items().find(i => i.name === 'diamond_pickaxe'), 'hand')
    await sleep(500)
    alpha.heard = []
    await alpha.dig(alpha.blockAt(alpha.entity.position.offset(0, 1, 3)), true)
    await sleep(1500)
    const shown = alpha.heard.filter(text => text.includes('Mineur')).join(' | ')
    for (let i = 0; i < 4; i++) await console_('execute as @e[type=experience_orb] run tp @s Alpha', 2000)
    const remaining = await console_('fill 299 150 303 301 152 304 air')
    check(`${name} : les 18 minerais cassent`, /No blocks were filled/.test(remaining), remaining)
    const reached = Number(((await console_('experience query Alpha levels')).match(/has (\d+) experience/) || [0, 0])[1])
    await sleep(11000)
    const won = jobXp() - start
    check(`${name} : l'XP de métier compte tout`, won >= 31680, won / 100 + ' XP au lieu de 316,8')
    check(`${name} : le message montre le total`, shown.includes('+316 XP'), shown)
    // 18 minerais donnent au moins 36 points : le niveau 4 en demande 40, le 3 en demande 27.
    check(`${name} : les orbes de tous les minerais tombent`, reached >= 3, reached + ' niveau')
    await console_('clear Alpha diamond_pickaxe')
  }

  // ─── Boutique et arbre de race ───
  await console_('eco give Alpha 10000')
  await says(alpha, '/shop')
  const promos = [38, 39, 40, 41, 42].filter(slot => alpha.currentWindow && alpha.currentWindow.slots[slot] && !alpha.currentWindow.slots[slot].name.includes('glass_pane'))
  check('boutique : cinq promotions', promos.length === 5, promos.join())
  await click(alpha, 38)
  alpha.heard = []
  await click(alpha, 19)
  check('boutique : achat en promotion', alpha.heard.join(' | ').includes('Acheté'), alpha.heard.join(' | '))
  await click(alpha, 40)
  await click(alpha, 47)
  check('boutique : le dernier achat est retenu', !!alpha.currentWindow && !!alpha.currentWindow.slots[10] && !/barrier|glass_pane/.test(alpha.currentWindow.slots[10].name))
  await says(alpha, '/shop Minerais')
  await click(alpha, 51)
  check("boutique : l'affichage change", !!alpha.currentWindow && alpha.currentWindow.slots[0] !== null)
  alpha.closeWindow(alpha.currentWindow)
  await says(alpha, '/shop diamond')
  check('boutique : /shop avec un nom ouvre la fiche', !!alpha.currentWindow && !!alpha.currentWindow.slots[13] && alpha.currentWindow.slots[13].name === 'diamond')
  if (alpha.currentWindow) alpha.closeWindow(alpha.currentWindow)
  await says(alpha, '/race')
  check('arbre de race : deux maîtrises', !!alpha.currentWindow && [40, 42].every(slot => /writable_book|iron_sword/.test((alpha.currentWindow.slots[slot] || {}).name)))
  if (alpha.currentWindow) alpha.closeWindow(alpha.currentWindow)
  await console_('esprit donner Alpha 1000')
  await says(alpha, '/esprit')
  await click(alpha, 34)
  if (alpha.currentWindow) alpha.closeWindow(alpha.currentWindow)
  await says(alpha, '/esprit')
  check("âme : l'Éveil s'apprend", JSON.stringify(alpha.currentWindow && alpha.currentWindow.slots[34]).includes('Éveil I'))
  if (alpha.currentWindow) alpha.closeWindow(alpha.currentWindow)

  // ─── API et site ───
  const clef = fs.readFileSync('server/plugins/SmpCore/api-cle.txt', 'utf8').trim()
  const api = (path, headers = { Authorization: 'Bearer ' + clef }) => fetch('http://127.0.0.1:8127/api/' + path, { headers })
  check('API : refusée sans clé', (await api('joueurs', {})).status === 401)
  const seen = async () => (await (await api('joueurs')).json()).joueurs.find(j => j.nom === 'Alpha') || {}
  let me = await seen()
  check('API : un joueur et sa position', me.monde === 'overworld' && Math.abs(me.x - 300) < 4 && me.race === 'humain', JSON.stringify(me))
  await says(alpha, '/position', 4000)
  me = await seen()
  check('API : /position cache les coordonnées', me.nom === 'Alpha' && me.x === undefined, JSON.stringify(me))
  await says(alpha, '/position')
  const ranks = await (await api('classements')).json()
  check('API : classements', Array.isArray(ranks.richesse) && Array.isArray(ranks.clans), JSON.stringify(ranks).slice(0, 200))
  const site = spawn('node', ['site/serveur.js'], { stdio: 'inherit' })
  let tile = null
  for (let i = 0; i < 45 && !tile; i++) {
    await sleep(2000)
    const r = await fetch('http://127.0.0.1:3080/tuiles/overworld/1/0.png').catch(() => null)
    if (r && r.ok) tile = Buffer.from(await r.arrayBuffer())
  }
  if (tile) {
    // Un pixel sur quatre dans le journal, pour regarder la carte après coup.
    const { data } = require('pngjs').PNG.sync.read(tile)
    for (let z = 0; z < 256; z += 4) {
      let line = 'CARTE '
      for (let x = 0; x < 256; x += 4) line += data.subarray((z * 256 + x) * 4, (z * 256 + x) * 4 + 3).toString('hex')
      console.log(line)
    }
  }
  check('site : un morceau de carte dessiné', !!tile && tile.subarray(1, 4).toString() === 'PNG' && tile.length > 1000, tile ? tile.length + ' octets' : 'rien')
  const through = await (await fetch('http://127.0.0.1:3080/donnees/serveur')).text()
  check('site : données sans la clé', through.includes('SiftSMP') && !through.includes(clef), through)
  site.kill()

  // ─── Spawners de métier ───
  await console_('metier set Alpha chasseur 7')
  await says(alpha, '/spawners')
  alpha.heard = []
  await click(alpha, 28)
  check('spawner de zombie refusé avant le niveau 8', alpha.heard.join().includes('niveau 8'), alpha.heard.join(' | '))
  await console_('metier set Alpha chasseur 8')
  await console_('eco give Alpha 100000')
  await click(alpha, 28)
  check('spawner de zombie acheté au niveau 8', alpha.inventory.items().some(i => i.name === 'spawner') || alpha.heard.join().includes('Spawner acheté'), alpha.heard.join(' | '))
  if (alpha.currentWindow) alpha.closeWindow(alpha.currentWindow)

  // ─── Clan et combat ───
  await console_('effect clear @a resistance')
  await console_('tp Beta 302 150 300', 3000)
  let said = await says(alpha, '/clan creer Loups LP')
  check('création du clan', said.includes('Loups'), said)
  said = await says(alpha, '/clan depot 5000')
  check('dépôt hors combat', said.includes('5 000'), said)
  await hit(beta, beta.players.Alpha.entity)
  for (const command of ['/pay Beta 100', '/clan depot 100', '/clan quitter', '/hdv vendre 10']) {
    said = await says(alpha, command)
    if (command === '/clan quitter') continue
    check(`${command} refusé en combat`, said.includes('Impossible en combat'), said)
  }
  await sleep(16000)
  said = await says(alpha, '/pay Beta 100')
  check('/pay accepté après le combat', said.includes('Beta') && !said.includes('Impossible'), said)

  // ─── Objets ramassés par les monstres ───
  // Les monstres de la nuit ne doivent pas les tuer avant leur tour.
  await console_('effect give @a resistance infinite 4 true')
  await console_('clear Beta')
  await console_('give Beta netherite_sword')
  const mob = (tag, extra) => console_(`summon zombie 303.5 150 300.5 {NoAI:1b,IsBaby:0b,Health:1f,PersistenceRequired:1b,BukkitValues:{${tag}},equipment:{mainhand:{id:"minecraft:diamond_block",count:32}},drop_chances:{mainhand:2.0f}${extra}}`)
  const loot = async () => {
    await sleep(1500)
    await console_('execute as @e[type=item,x=300,y=150,z=300,distance=..15] run tp @s Beta', 2500)
    const text = await console_('clear Beta diamond_block 0')
    return Number((text.match(/Found (\d+) matching/) || [0, 0])[1])
  }
  await console_('time set midnight')
  await mob('"smpcore:lune_de_sang":1b', '')
  await sleep(500)
  await hit(beta, near(beta, 'zombie'))
  let blocks = await loot()
  check('Lune de Sang : un objet porté n\'est pas doublé', blocks === 32, blocks + ' blocs au lieu de 32')
  await console_('clear Beta diamond_block')
  await mob('"smpcore:pile":4', '')
  beta.setControlState('sneak', true)
  await sleep(500)
  await hit(beta, near(beta, 'zombie'))
  beta.setControlState('sneak', false)
  blocks = await loot()
  check('pile, accroupi : la première mort rend l\'objet', blocks === 32, blocks + ' blocs au lieu de 32')
  const others = await console_('execute if entity @e[type=zombie,x=300,y=150,z=300,distance=..15]')
  check('pile, accroupi : les autres monstres sont toujours là', /passed/i.test(others), others)
  // Sans équipement, la console ne répond rien.
  const rest = await console_('execute as @e[type=zombie,x=300,y=150,z=300,distance=..15] run data get entity @s equipment')
  check('pile, accroupi : le reste n\'en garde pas de copie', !rest.includes('diamond_block'), rest)
  await console_('kill @e[type=zombie,x=300,y=150,z=300,distance=..15]')
  await console_('clear Beta diamond_block')
  await mob('"smpcore:pile":4', '')
  await sleep(500)
  await hit(beta, near(beta, 'zombie'))
  blocks = await loot()
  check("pile : tuée d'un coup, l'objet porté n'est pas copié", blocks === 32, blocks + ' blocs au lieu de 32')
  const gone = await console_('execute unless entity @e[type=zombie,x=300,y=150,z=300,distance=..15]')
  check('pile : plus aucun monstre', /passed/i.test(gone), gone)
  // Des zombies pour le métier de Chasseur, puis des vaches pour le butin.
  const hunter = () => Number(execFileSync('sqlite3', ['-readonly', 'server/plugins/SmpCore/progression.db',
    "SELECT COALESCE(SUM(xp), 0) FROM levels WHERE job = 'CHASSEUR'"]).toString())
  await sleep(11000)
  const cow = n => console_(`summon cow 303.5 150 300.5 {NoAI:1b,Health:1f,PersistenceRequired:1b,BukkitValues:{"smpcore:pile":${n}}}`)
  const zombie = n => console_(`summon zombie 303.5 150 300.5 {NoAI:1b,IsBaby:0b,Health:1f,PersistenceRequired:1b,BukkitValues:{"smpcore:pile":${n}}}`)
  const earned = async n => {
    // De jour, il brûlerait avant d'être frappé.
    await console_('time set midnight')
    const start = hunter()
    await zombie(n)
    await sleep(500)
    await hit(beta, near(beta, 'zombie'))
    await sleep(11000)
    return hunter() - start
  }
  const single = await earned(1)
  const group = await earned(5)
  check('pile : le métier compte toutes les victimes', single > 0 && group === 5 * single, `${group} pour cinq, ${single} pour une`)
  await console_('kill @e[type=item]')
  await console_('clear Beta beef')
  await cow(10)
  await sleep(500)
  await hit(beta, near(beta, 'cow'))
  await sleep(1500)
  await console_('execute as @e[type=item,x=300,y=150,z=300,distance=..15] run tp @s Beta', 2500)
  const beef = Number(((await console_('clear Beta beef 0')).match(/Found (\d+) matching/) || [0, 0])[1])
  check('pile : dix vaches donnent au moins dix steaks', beef >= 10 && beef <= 60, beef + ' steaks')

  // ─── XP des spawners ───
  // Seize zombies valent 80 XP, donc le niveau 6. Ceux d'un spawner : 20 XP, le niveau 2.
  await console_('tp Alpha 313 150 313')
  const orbs = async spawner => {
    await console_('time set midnight')
    await console_('kill @e[type=experience_orb]')
    await console_('experience set Beta 0 levels')
    await console_('experience set Beta 0 points')
    const nbt = 'NoAI:1b,IsBaby:0b,Health:1f,PersistenceRequired:1b,BukkitValues:{"smpcore:pile":16}'
    if (spawner) {
      const light = '{min_inclusive:0,max_inclusive:15}'
      await console_(`setblock 303 150 300 spawner{SpawnData:{entity:{id:"minecraft:zombie",${nbt}},custom_spawn_rules:{sky_light_limit:${light},block_light_limit:${light}}},` +
        'Delay:10s,MinSpawnDelay:10s,MaxSpawnDelay:20s,SpawnCount:1s,MaxNearbyEntities:1s,SpawnRange:1s,RequiredPlayerRange:30s}')
      for (let i = 0; i < 60 && !near(beta, 'zombie'); i++) await sleep(250)
      await console_('setblock 303 150 300 air')
    } else await console_(`summon zombie 303.5 150 300.5 {${nbt}}`)
    await sleep(500)
    await hit(beta, near(beta, 'zombie'))
    for (let i = 0; i < 4; i++) await console_('execute as @e[type=experience_orb] run tp @s Beta', 1500)
    return Number(((await console_('experience query Beta levels')).match(/has (\d+) experience/) || [0, -1])[1])
  }
  const usual = await orbs(false)
  const farm = await orbs(true)
  check("spawner : 75 % d'XP en moins", usual === 6 && farm === 2, `niveau ${farm} au lieu de ${usual}`)
  await console_('tp Alpha 300 150 300', 2000)

  // ─── Départ de race interrompu ───
  let delta = await join('Delta')
  for (let i = 0; i < 10 && !delta.currentWindow; i++) await sleep(1000)
  await click(delta, 21)
  await sleep(3000)
  await click(delta, 15)
  await click(delta, 11).catch(() => {})
  delta.quit()
  await sleep(4000)
  delta = await join('Delta')
  await sleep(25000)
  const where = await console_('data get entity Delta Dimension')
  check('se déconnecter n\'évite pas le départ dans le Nether', where.includes('the_nether'), where)
  delta.quit()

  // ─── Mort au fond de l'eau ───
  await console_('fill 320 100 320 332 100 332 stone')
  await console_('fill 320 101 320 332 149 332 glass hollow')
  await console_('fill 321 101 321 331 148 331 water', 3000)
  await console_('tp Alpha 326 102 326', 1500)
  await console_('kill Alpha', 3000)
  const head = await console_('fill 321 101 321 331 148 331 water replace player_head')
  check('une tombe est créée en eau profonde', /filled 1 block/.test(head), head)
  const heads = () => console_('execute positioned 326 125 326 run data get entity @e[type=text_display,sort=nearest,limit=1,distance=..40] text')
  check('tombe : son texte est affiché', (await heads()).includes('Alpha'))
  let out = await console_('tombes vides')
  check('/tombes vides épargne le stuff', out.includes('Aucune tombe'), out)
  out = await console_('tombes tout')
  check('/tombes tout demande une confirmation', out.includes('confirmer') && (await heads()).includes('Alpha'), out)
  out = await console_('tombes joueur alpha confirmer', 4000)
  check('/tombes retire la tombe', out.includes('1 tombe(s) retirée'), out)
  const clean = await console_('fill 321 101 321 331 148 331 water replace player_head')
  check('tombe retirée : ni tête ni texte', /No blocks/.test(clean) && !(await heads()).includes('Alpha'), clean)
  said = await says(beta, '/pay Alpha 10')
  check('/pay à un mort est refusé', said.includes('est mort'), said)

  const failed = results.filter(ok => !ok).length
  console.log(`${results.length - failed} contrôles réussis sur ${results.length}`)
  process.exit(failed ? 1 : 0)
}

main().catch(error => { console.log('ERREUR', error); process.exit(1) })
