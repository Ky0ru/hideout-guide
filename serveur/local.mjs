// Fait tourner worker.js ici, avec un vrai SQLite. « test » lance les vérifications, « serveur » écoute sur 127.0.0.1:8787.
import { DatabaseSync } from "node:sqlite";
import http from "node:http";
import worker from "./worker.js";

const sql = new DatabaseSync(":memory:");
const statement = (q, args = []) => ({
  bind: (...a) => statement(q, a),
  run() { const s = sql.prepare(q); return /^\s*SELECT/i.test(q) ? { results: s.all(...args) } : (s.run(...args), { results: [] }); },
  async first() { return sql.prepare(q).get(...args) ?? null; },
});
const env = { DB: { prepare: q => statement(q), async batch(l) { sql.exec("BEGIN"); try { const r = l.map(s => s.run()); sql.exec("COMMIT"); return r; } catch (e) { sql.exec("ROLLBACK"); throw e; } } } };
const post = b => call("POST", b), call = (method, body, path = "/decouvertes") => worker.fetch(new Request("http://x" + path, { method, body: body === undefined ? undefined : typeof body === "string" ? body : JSON.stringify(body) }), env);

if (process.argv[2] === "serveur") {
  http.createServer(async (q, r) => {
    if (q.url === "/fin") process.exit(0);
    const chunks = []; for await (const c of q) chunks.push(c);
    const a = await worker.fetch(new Request("http://x" + q.url, { method: q.method, body: q.method === "POST" ? Buffer.concat(chunks) : undefined }), env);
    r.writeHead(a.status, Object.fromEntries(a.headers)); r.end(await a.text());
  }).listen(8787, "127.0.0.1", () => console.log("prêt"));
} else {
  let bad = 0;
  const check = (ok, what) => { console.log((ok ? "ok  " : "ÉCHEC ") + what); if (!ok) bad++; };
  const A = "11111111-1111-4111-8111-111111111111", B = "22222222-2222-4222-8222-222222222222", id = n => n.toString(16).padStart(32, "0");
  const raid = n => ({ id: id(n), carte: "raid", depart: [112, 500], sorties: { "Sortie gratuite": [268, 509] }, creatures: [{ mob: "hideout_drowner", x: 1, z: 2 }],
    fouilles: [{ x: 34, y: 67, z: 244, titre: "Conteneur", modele: "hideout:duffel_bag", type: "decor", contenu: { "Balles 9x18": 9 } }] });
  const item = { nom: "Kit AI-2", type: "CONSOMMABLE", stats: { Poids: "0.1 kg" }, marchands: { Infirmerie: { achat: 1000, vente: 500 } } };
  const get = async () => (await call("GET")).json();
  let j = await get();
  check(j.raids.length === 0 && Object.keys(j.items).length === 0, "base vide lisible");
  check((await call("POST", { v: 1, langue: "fr", joueur: A, raids: [{ ...raid(1), pseudo: "Quelqu'un" }], items: { "qore:ai2": item } })).status === 200, "envoi accepté");
  await call("POST", { v: 1, langue: "fr", joueur: A, raids: [raid(1)] });
  await call("POST", { v: 1, langue: "fr", joueur: B, raids: [raid(2)], items: { "qore:ai2": { ...item, valeur: 7 } } });
  j = await get();
  check(j.raids.length === 2, "deux joueurs fusionnés, un raid renvoyé ne compte qu'une fois");
  check(j.items["qore:ai2"].valeur === 7 && j.items["qore:ai2"].marchands.Infirmerie.vente === 500, "dernier prix gardé");
  check(!JSON.stringify(j).includes("Quelqu'un") && !JSON.stringify(j).includes(A), "ni champ inconnu ni numéro de joueur dans la base");
  await call("POST", { v: 1, langue: "fr", joueur: A, raids: [{ ...raid(3), fouilles: [{ x: 1, y: 1, z: 1, nom: "Ky0ru", contenu: {} }, { x: 1, y: 1, z: 1, mob: "host", contenu: {} }] }] });
  j = await get();
  check(!JSON.stringify(j).includes("Ky0ru") && JSON.stringify(j).includes('"host"'), "aucun nom de corps gardé, seulement l'espèce d'un mob");
  for (const [what, body] of [["json cassé", "{"], ["sans langue", { v: 1, joueur: A }], ["joueur invalide", { v: 1, langue: "fr", joueur: "x'; DROP TABLE raids", raids: [] }],
    ["trop de raids d'un coup", { v: 1, langue: "fr", joueur: A, raids: Array.from({ length: 21 }, (_, n) => raid(50 + n)) }]]) check((await call("POST", body)).status === 400, "refusé : " + what);
  const mixed = await (await post({ v: 1, langue: "fr", joueur: A, raids: [{ ...raid(9), depart: [1e9, 0] }], items: { a: { valeur: "9" }, b: { nom: "x".repeat(81) }, "A'; DROP": {}, c: { nom: "§cTruc\ue001" } } })).json();
  check(mixed.refuses === 4 && mixed.items === 1 && (await get()).items.c.nom === "Truc", "entrées fausses écartées sans bloquer les bonnes, couleurs et icônes retirées");
  check((await (await call("GET", undefined, "/decouvertes?langue=en")).json()).raids.length === 0, "français et anglais séparés");
  check((await call("POST", "x".repeat(400_001))).status === 413, "refusé : trop gros");
  check((await call("GET", undefined, "/")).status === 404 && (await call("DELETE")).status === 405, "autres adresses et méthodes refusées");
  let last = 0; for (let n = 0; n < 6; n++) last = (await call("POST", { v: 1, langue: "fr", joueur: A, raids: Array.from({ length: 20 }, (_, k) => raid(1000 + n * 20 + k)) })).status;
  check(last === 429 && (await call("POST", { v: 1, langue: "fr", joueur: B, raids: [raid(5000)] })).status === 200, "limite par jour, sans bloquer les autres");
  check((await get()).raids.length === 84, "rien de refusé n'est entré dans la base");
  process.exit(bad ? 1 : 0);
}
