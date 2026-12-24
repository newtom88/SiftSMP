const $ = id => document.getElementById(id)
const toile = $('carte')
const trait = toile.getContext('2d')
const COULEURS = { humain: '#f2d5b0', creeper: '#5fd35f', zombie: '#4fa08a', ender: '#c06bff', blaze: '#ffae34', phantom: '#6f9dff' }
const NOMS = { overworld: 'Overworld', end: 'End', nether: 'Nether', autre: 'Ailleurs' }

let morceau = 256
let mondes = []
let monde = null
let joueurs = []
// Bloc au centre de l'écran, et pixels par bloc.
const vue = { x: 0, z: 0, zoom: 1 }
const images = new Map()

const nombre = n => Math.round(n).toLocaleString('fr-FR')
const duree = s => s >= 3600 ? Math.floor(s / 3600) + ' h ' + Math.floor(s % 3600 / 60) + ' min' : Math.floor(s / 60) + ' min'

async function lire (nom) {
  const r = await fetch('donnees/' + nom)
  if (!r.ok) throw new Error('indisponible')
  return r.json()
}

// ─── Dessin ─────────────────────────────────────────────────────────
let prevu = false
function redessiner () {
  if (prevu) return
  prevu = true
  requestAnimationFrame(() => { prevu = false; dessiner() })
}

function image (x, z) {
  const cle = `${monde.nom}/${x}/${z}`
  let garde = images.get(cle)
  // Pas encore dessinée : on redemande de temps en temps. Déjà là : rafraîchie toutes les cinq minutes.
  if (!garde || Date.now() > garde.apres) {
    garde = garde || { image: null }
    garde.apres = Date.now() + 15000
    images.set(cle, garde)
    fetch(`tuiles/${cle}.png`).then(r => r.ok ? r.blob() : null).then(b => b && createImageBitmap(b)).then(neuve => {
      if (!neuve) return
      if (garde.image) garde.image.close()
      garde.image = neuve
      garde.apres = Date.now() + 300000
      redessiner()
    }).catch(() => {})
  }
  return garde.image
}

function dessiner () {
  const densite = devicePixelRatio || 1
  const large = toile.clientWidth
  const haut = toile.clientHeight
  if (toile.width !== Math.round(large * densite) || toile.height !== Math.round(haut * densite)) {
    toile.width = Math.round(large * densite)
    toile.height = Math.round(haut * densite)
  }
  trait.setTransform(densite, 0, 0, densite, 0, 0)
  trait.fillStyle = '#15101f'
  trait.fillRect(0, 0, large, haut)
  if (!monde) return
  trait.imageSmoothingEnabled = vue.zoom < 1
  const ecranX = x => (x - vue.x) * vue.zoom + large / 2
  const ecranZ = z => (z - vue.z) * vue.zoom + haut / 2
  const bord = monde.taille / 2
  const premier = (centre, taille) => Math.max(Math.floor(-bord / morceau), Math.floor((centre - taille / 2 / vue.zoom) / morceau))
  const dernier = (centre, taille) => Math.min(Math.ceil(bord / morceau) - 1, Math.floor((centre + taille / 2 / vue.zoom) / morceau))
  for (let x = premier(vue.x, large); x <= dernier(vue.x, large); x++) {
    for (let z = premier(vue.z, haut); z <= dernier(vue.z, haut); z++) {
      const pleine = image(x, z)
      if (!pleine) continue
      // Arrondi aux bords : sans cela, une ligne sombre sépare les morceaux.
      const gauche = Math.round(ecranX(x * morceau))
      const dessus = Math.round(ecranZ(z * morceau))
      trait.drawImage(pleine, gauche, dessus, Math.round(ecranX((x + 1) * morceau)) - gauche, Math.round(ecranZ((z + 1) * morceau)) - dessus)
    }
  }
  trait.strokeStyle = '#8b5cd6'
  trait.lineWidth = 2
  trait.strokeRect(ecranX(-bord), ecranZ(-bord), monde.taille * vue.zoom, monde.taille * vue.zoom)
  trait.font = '600 13px system-ui, sans-serif'
  trait.textBaseline = 'middle'
  trait.lineJoin = 'round'
  repere(ecranX(monde.x), ecranZ(monde.z), '#ffffff', 'Spawn', true)
  for (const j of joueurs) if (j.monde === monde.nom) repere(ecranX(j.x), ecranZ(j.z), COULEURS[j.race] || '#fff', j.nom)
}

function repere (x, y, couleur, nom, carre) {
  trait.beginPath()
  if (carre) trait.rect(x - 5, y - 5, 10, 10)
  else trait.arc(x, y, 6, 0, 7)
  trait.fillStyle = couleur
  trait.strokeStyle = '#000'
  trait.lineWidth = 2
  trait.fill()
  trait.stroke()
  trait.lineWidth = 4
  trait.strokeText(nom, x + 11, y)
  trait.fillStyle = '#fff'
  trait.fillText(nom, x + 11, y)
}

// ─── Déplacement ────────────────────────────────────────────────────
function zoomer (facteur, x = toile.clientWidth / 2, y = toile.clientHeight / 2) {
  const avant = vue.zoom
  vue.zoom = Math.min(8, Math.max(0.1, avant * facteur))
  // Le bloc sous le curseur reste sous le curseur.
  vue.x += (x - toile.clientWidth / 2) * (1 / avant - 1 / vue.zoom)
  vue.z += (y - toile.clientHeight / 2) * (1 / avant - 1 / vue.zoom)
  redessiner()
}

const doigts = new Map()
const ecart = () => { const [a, b] = [...doigts.values()]; return Math.hypot(a.x - b.x, a.y - b.y) }
toile.addEventListener('pointerdown', e => { toile.setPointerCapture(e.pointerId); doigts.set(e.pointerId, { x: e.clientX, y: e.clientY }) })
toile.addEventListener('pointermove', e => {
  const bloc = [Math.floor(vue.x + (e.clientX - toile.clientWidth / 2) / vue.zoom), Math.floor(vue.z + (e.clientY - toile.clientHeight / 2) / vue.zoom)]
  $('position').textContent = `X ${bloc[0]}  Z ${bloc[1]}`
  const avant = doigts.get(e.pointerId)
  if (!avant) return
  const large = doigts.size === 2 ? ecart() : 0
  doigts.set(e.pointerId, { x: e.clientX, y: e.clientY })
  if (doigts.size === 2) {
    const [a, b] = [...doigts.values()]
    if (large > 0) zoomer(ecart() / large, (a.x + b.x) / 2, (a.y + b.y) / 2)
    return
  }
  vue.x -= (e.clientX - avant.x) / vue.zoom
  vue.z -= (e.clientY - avant.y) / vue.zoom
  redessiner()
})
for (const fin of ['pointerup', 'pointercancel']) toile.addEventListener(fin, e => doigts.delete(e.pointerId))
toile.addEventListener('wheel', e => { e.preventDefault(); zoomer(Math.exp(-e.deltaY / 500), e.clientX, e.clientY) }, { passive: false })
toile.addEventListener('keydown', e => {
  const pas = 80 / vue.zoom
  const touches = { ArrowLeft: [-pas, 0], ArrowRight: [pas, 0], ArrowUp: [0, -pas], ArrowDown: [0, pas] }
  if (touches[e.key]) { vue.x += touches[e.key][0]; vue.z += touches[e.key][1]; redessiner() } else if (e.key === '+') zoomer(1.4)
  else if (e.key === '-') zoomer(1 / 1.4)
  else return
  e.preventDefault()
})
$('plus').onclick = () => zoomer(1.6)
$('moins').onclick = () => zoomer(1 / 1.6)
addEventListener('resize', redessiner)

// ─── Panneau ────────────────────────────────────────────────────────
function balise (nom, texte, parent) {
  const neuf = document.createElement(nom)
  if (texte !== undefined) neuf.textContent = texte
  if (parent) parent.append(neuf)
  return neuf
}

function choisir (nom) {
  monde = mondes.find(m => m.nom === nom) || mondes[0] || null
  if (monde) { vue.x = monde.x; vue.z = monde.z }
  for (const b of $('mondes').children) b.setAttribute('aria-pressed', String(b.dataset.nom === (monde && monde.nom)))
  redessiner()
}

let liste = ''
function listerJoueurs () {
  $('nombre').textContent = `(${joueurs.length})`
  // Reconstruite seulement si elle change : le bouton visé au clavier ne disparaît pas.
  const etat = JSON.stringify(joueurs.map(j => [j.nom, j.race, j.clan, j.monde, j.fantome]))
  if (etat === liste) return
  liste = etat
  $('joueurs').replaceChildren()
  if (!joueurs.length) balise('li', 'Personne en ligne pour le moment', $('joueurs')).className = 'vide'
  for (const j of joueurs) {
    const bouton = balise('button', undefined, balise('li', undefined, $('joueurs')))
    balise('i', undefined, bouton).style.background = COULEURS[j.race] || '#888'
    balise('span', (j.clan ? `[${j.clan}] ` : '') + j.nom, bouton)
    balise('small', j.fantome ? 'Fantôme' : j.monde ? NOMS[j.monde] : 'Caché', bouton)
    bouton.disabled = !mondes.some(m => m.nom === j.monde)
    bouton.onclick = () => {
      const ici = joueurs.find(k => k.nom === j.nom)
      if (!ici || ici.x === undefined) return
      choisir(ici.monde)
      Object.assign(vue, { x: ici.x, z: ici.z, zoom: Math.max(vue.zoom, 2) })
      redessiner()
    }
  }
}

let classements = {}
function listerClassement () {
  const type = $('choix').value
  const lignes = classements[type] || []
  $('classement').replaceChildren()
  if (!lignes.length) balise('li', 'Personne pour le moment', $('classement')).className = 'vide'
  lignes.forEach((l, i) => {
    const li = balise('li', undefined, $('classement'))
    balise('b', `${i + 1}. ${l.nom}`, li)
    balise('span', type === 'richesse' ? nombre(l.valeur) + ' $' : type === 'vies' ? duree(l.valeur) : type === 'clans' ? 'niv. ' + l.valeur : nombre(l.valeur) + ' niv.', li)
  })
}
$('choix').onchange = listerClassement

// ─── Données ────────────────────────────────────────────────────────
async function chaque (secondes, action) {
  // Un onglet caché n'interroge personne.
  if (!document.hidden) {
    try { await action() } catch { $('etat').textContent = 'Serveur injoignable, nouvel essai…' }
  }
  setTimeout(() => chaque(secondes, action), secondes * 1000)
}

if (innerWidth <= 640) $('panneau').open = false
chaque(3, async () => {
  const [etat, presents] = await Promise.all([lire('serveur'), lire('joueurs')])
  const plus = [etat.lune_de_sang && 'Lune de Sang en cours', etat.largage && 'Largage : ' + etat.largage].filter(Boolean)
  $('etat').textContent = [`${etat.connectes} en ligne, ${etat.morts} mort${etat.morts > 1 ? 's' : ''}`, ...plus].join(' · ')
  joueurs = presents.joueurs
  if (!mondes.length) {
    const carte = await lire('carte')
    morceau = carte.morceau
    mondes = carte.mondes
    $('mondes').replaceChildren()
    for (const m of mondes) {
      const bouton = balise('button', NOMS[m.nom] || m.nom, $('mondes'))
      bouton.dataset.nom = m.nom
      bouton.onclick = () => choisir(m.nom)
    }
    choisir('overworld')
  }
  listerJoueurs()
  redessiner()
})
chaque(60, async () => { classements = await lire('classements'); listerClassement() })
setInterval(redessiner, 15000)
