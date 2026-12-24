// Petit site de SiftSMP : la carte et les joueurs. Aucune dépendance : node serveur.js
// Le navigateur ne parle qu'à ce programme, qui garde la clé de l'API pour lui.
const http = require('http')
const fs = require('fs')
const path = require('path')

const PORT = Number(process.env.PORT || 3080)
// 127.0.0.1 : visible seulement depuis le VPS, à publier derrière un reverse proxy.
const HOST = process.env.HOST || '127.0.0.1'
const API = process.env.API_URL || 'http://127.0.0.1:8127'
const FICHIER_CLE = process.env.API_CLE_FICHIER || path.join(__dirname, '../server/plugins/SmpCore/api-cle.txt')

// Relue à chaque appel : « /api nouvelle-cle » ne demande pas de redémarrer le site.
const cle = () => process.env.API_CLE || fs.readFileSync(FICHIER_CLE, 'utf8').trim()

const PAGES = new Set(['serveur', 'joueurs', 'classements', 'carte'])
const TUILE = /^\/tuiles\/([a-z]{1,20})\/(-?\d{1,4})\/(-?\d{1,4})\.png$/
const FICHIERS = { '/': ['index.html', 'text/html'], '/carte.js': ['carte.js', 'text/javascript'], '/style.css': ['style.css', 'text/css'] }

const appel = chemin => fetch(API + chemin, { headers: { Authorization: 'Bearer ' + cle() }, signal: AbortSignal.timeout(5000) })

// Cent visiteurs ne font qu'un appel toutes les deux secondes au serveur de jeu.
const memoire = new Map()
function donnees (nom) {
  const garde = memoire.get(nom)
  if (garde && Date.now() - garde.heure < 2000) return garde.reponse
  const reponse = appel('/api/' + nom).then(async r => {
    if (!r.ok) throw new Error('API : code ' + r.status)
    return r.text()
  })
  memoire.set(nom, { heure: Date.now(), reponse })
  reponse.catch(() => {})
  return reponse
}

function envoie (res, code, type, corps, cache = 'no-store') {
  res.writeHead(code, {
    'Content-Type': type + (type.startsWith('image') ? '' : '; charset=utf-8'),
    'Cache-Control': cache,
    'X-Content-Type-Options': 'nosniff',
    'Content-Security-Policy': "default-src 'self'; img-src 'self' blob:; frame-ancestors 'self'"
  })
  res.end(corps)
}

const serveur = http.createServer(async (req, res) => {
  const chemin = req.url.split('?')[0]
  try {
    if (req.method !== 'GET') return envoie(res, 405, 'text/plain', 'Lecture seule')
    const fichier = Object.hasOwn(FICHIERS, chemin) ? FICHIERS[chemin] : null
    if (fichier) return envoie(res, 200, fichier[1], fs.readFileSync(path.join(__dirname, 'public', fichier[0])))
    const page = chemin.startsWith('/donnees/') ? chemin.slice(9) : ''
    if (PAGES.has(page)) return envoie(res, 200, 'application/json', await donnees(page))
    const tuile = chemin.match(TUILE)
    if (tuile) {
      const r = await appel(`/api/carte/${tuile[1]}/${tuile[2]}/${tuile[3]}.png`)
      if (!r.ok) return envoie(res, 404, 'text/plain', 'Pas encore dessiné')
      return envoie(res, 200, 'image/png', Buffer.from(await r.arrayBuffer()), 'public, max-age=60')
    }
    envoie(res, 404, 'text/plain', 'Introuvable')
  } catch (erreur) {
    console.error(new Date().toISOString(), chemin, erreur.message)
    if (!res.headersSent) envoie(res, 502, 'application/json', '{"erreur":"Serveur de jeu injoignable"}')
  }
})
serveur.listen(PORT, HOST, () => console.log(`Site prêt sur http://${HOST}:${PORT}`))
