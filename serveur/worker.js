// Base commune du mod Hideout Guide : Cloudflare Worker + base D1 liée sous le nom « DB ».
// Reçoit les découvertes des joueurs après un raid, rend la base fusionnée au lancement du jeu.
// Aucun pseudo, aucune adresse IP n'est enregistrée : seulement un numéro au hasard par installation,
// pour pouvoir retirer d'un coup les relevés d'un joueur : DELETE FROM raids WHERE joueur = '...'.

const MAX_BODY = 400_000, MAX_RAIDS = 20, PER_DAY = 100, ALL_PER_DAY = 1000, KEPT = 1500;
const LANGS = ["fr", "en"];
const DAY = 86_400_000;

class Bad extends Error {}
const need = (ok, what) => { if (!ok) throw new Bad(what); };
const isObject = o => o !== null && typeof o === "object" && !Array.isArray(o);
const int = (n, min, max, what) => { need(Number.isInteger(n) && n >= min && n <= max, what); return n; };
const text = (s, max, what) => { need(typeof s === "string" && s.length <= max, what); return s.replace(/§.|[\p{Cc}\p{Co}\p{Cs}§]/gu, "").trim(); };
const word = (s, what) => { need(typeof s === "string" && /^[a-z0-9_:.\/-]{1,90}$/.test(s), what); return s; };
const list = (l, max, what) => { need(Array.isArray(l) && l.length <= max, what); return l; };
const pairs = (o, max, what) => { need(isObject(o) && Object.keys(o).length <= max, what); return Object.entries(o); };
const spot = (p, what) => { need(Array.isArray(p) && p.length === 2, what); return [int(p[0], -3000, 3000, what), int(p[1], -3000, 3000, what)]; };

/** Ne recopie que les champs connus : tout le reste est ignoré. */
export function cleanRaid(r) {
  need(isObject(r) && typeof r.id === "string" && /^[0-9a-f]{32}$/.test(r.id), "raid.id");
  const out = { id: r.id, carte: "raid", sorties: {}, creatures: [], fouilles: [] };
  need(r.carte === "raid", "raid.carte");
  if (r.depart != null) out.depart = spot(r.depart, "depart");
  for (const [k, p] of pairs(r.sorties ?? {}, 12, "sorties")) out.sorties[text(k, 60, "sorties")] = spot(p, "sorties");
  for (const c of list(r.creatures ?? [], 100, "creatures")) {
    need(isObject(c), "creatures");
    out.creatures.push({ mob: word(c.mob, "creatures"), x: int(c.x, -3000, 3000, "creatures"), z: int(c.z, -3000, 3000, "creatures") });
  }
  for (const f of list(r.fouilles ?? [], 150, "fouilles")) {
    need(isObject(f), "fouilles");
    // Un corps ne porte que l'identifiant d'une créature, jamais un nom.
    const mob = f.mob ? word(f.mob, "fouilles.mob") : "";
    const contenu = {};
    for (const [k, n] of pairs(f.contenu ?? {}, 60, "contenu")) contenu[text(k, 80, "contenu")] = int(n, 1, 9999, "contenu");
    out.fouilles.push({ x: int(f.x, -3000, 3000, "fouilles"), y: int(f.y, -100, 400, "fouilles"), z: int(f.z, -3000, 3000, "fouilles"),
      titre: text(f.titre ?? "", 60, "titre"), modele: text(f.modele ?? "", 90, "modele"), type: text(f.type ?? "", 90, "type"), mob, contenu });
  }
  return out;
}

export function cleanItem(i) {
  need(isObject(i), "item");
  const out = { stats: {}, marchands: {} };
  if (i.nom != null) out.nom = text(i.nom, 80, "item.nom");
  if (i.type != null) out.type = text(i.type, 60, "item.type");
  if (i.valeur != null) out.valeur = int(i.valeur, 0, 100_000_000, "item.valeur");
  for (const [k, v] of pairs(i.stats ?? {}, 30, "item.stats")) out.stats[text(k, 60, "item.stats")] = text(v, 60, "item.stats");
  if (i.effets != null) out.effets = list(i.effets, 20, "item.effets").map(e => text(e, 200, "item.effets"));
  for (const [k, o] of pairs(i.marchands ?? {}, 12, "item.marchands")) {
    need(isObject(o), "item.marchands");
    const offer = {};
    if (o.achat != null) offer.achat = int(o.achat, 0, 100_000_000, "achat");
    if (o.vente != null) offer.vente = int(o.vente, 0, 100_000_000, "vente");
    if (o.troc != null) offer.troc = list(o.troc, 20, "troc").map(t => text(t, 120, "troc"));
    out.marchands[text(k, 60, "item.marchands")] = offer;
  }
  return out;
}

let ready = false;
async function tables(db) {
  if (ready) return;
  await db.batch([
    db.prepare("CREATE TABLE IF NOT EXISTS raids (id TEXT PRIMARY KEY, joueur TEXT NOT NULL, recu INTEGER NOT NULL, langue TEXT NOT NULL, data TEXT NOT NULL)"),
    db.prepare("CREATE INDEX IF NOT EXISTS raids_recu ON raids (recu)"),
    db.prepare("CREATE TABLE IF NOT EXISTS items (id TEXT NOT NULL, langue TEXT NOT NULL, joueur TEXT NOT NULL, recu INTEGER NOT NULL, data TEXT NOT NULL, PRIMARY KEY (langue, id))"),
  ]);
  ready = true;
}

const json = (body, status = 200, more = {}) => new Response(typeof body === "string" ? body : JSON.stringify(body),
  { status, headers: { "content-type": "application/json; charset=utf-8", "x-content-type-options": "nosniff", ...more } });

async function receive(request, db) {
  if (Number(request.headers.get("content-length") ?? 0) > MAX_BODY) return json({ erreur: "trop gros" }, 413);
  const raw = await request.text();
  if (raw.length > MAX_BODY) return json({ erreur: "trop gros" }, 413);
  let body;
  try { body = JSON.parse(raw); } catch { throw new Bad("json"); }
  need(isObject(body) && body.v === 1, "version");
  need(typeof body.joueur === "string" && /^[0-9a-f-]{36}$/.test(body.joueur), "joueur");
  need(LANGS.includes(body.langue), "langue");
  // Une entrée invalide est écartée sans bloquer les autres.
  let refused = 0;
  const keep = (l, f) => l.flatMap(x => { try { return [f(x)]; } catch (e) { if (!(e instanceof Bad)) throw e; refused++; return []; } });
  const raids = keep(list(body.raids ?? [], MAX_RAIDS, "raids"), cleanRaid);
  const items = keep(pairs(body.items ?? {}, 400, "items"), ([id, i]) => [word(id, "items"), cleanItem(i)]);
  const now = Date.now();
  const count = await db.prepare("SELECT COUNT(*) AS tous, COALESCE(SUM(joueur = ?1), 0) AS lui FROM raids WHERE recu > ?2").bind(body.joueur, now - DAY).first();
  if (count.lui + raids.length > PER_DAY || count.tous + raids.length > ALL_PER_DAY) return json({ erreur: "trop de raids aujourd'hui" }, 429);
  const jobs = raids.map(r => db.prepare("INSERT OR IGNORE INTO raids (id, joueur, recu, langue, data) VALUES (?1, ?2, ?3, ?4, ?5)").bind(r.id, body.joueur, now, body.langue, JSON.stringify(r)));
  for (const [id, i] of items) jobs.push(db.prepare("INSERT INTO items (id, joueur, recu, data, langue) VALUES (?1, ?2, ?3, ?4, ?5) ON CONFLICT (langue, id) DO UPDATE SET joueur = ?2, recu = ?3, data = ?4")
    .bind(id, body.joueur, now, JSON.stringify(i), body.langue));
  if (jobs.length) await db.batch(jobs);
  return json({ ok: true, raids: raids.length, items: items.length, refuses: refused });
}

/** Les données sont déjà du JSON vérifié : on les colle sans les relire, pour rester sous la limite de calcul gratuite. */
async function send(db, lang) {
  const [raids, items] = await db.batch([
    db.prepare("SELECT data FROM raids WHERE langue = ?2 ORDER BY recu DESC LIMIT ?1").bind(KEPT, lang),
    db.prepare("SELECT id, data FROM items WHERE langue = ?1 LIMIT 2000").bind(lang),
  ]);
  return json(`{"v":1,"raids":[${raids.results.map(r => r.data).join(",")}],"items":{${items.results.map(i => JSON.stringify(i.id) + ":" + i.data).join(",")}}}`,
    200, { "cache-control": "public, max-age=60" });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url), path = url.pathname, lang = url.searchParams.get("langue") === "en" ? "en" : "fr";
    try {
      if (path !== "/decouvertes") return json({ erreur: "introuvable" }, 404);
      if (request.method !== "GET" && request.method !== "POST") return json({ erreur: "méthode" }, 405);
      await tables(env.DB);
      return request.method === "GET" ? await send(env.DB, lang) : await receive(request, env.DB);
    } catch (e) {
      if (e instanceof Bad) return json({ erreur: "invalide : " + e.message }, 400);
      console.error(e);
      return json({ erreur: "serveur" }, 500);
    }
  },
};
