/**
 * Cloudflare Worker — Proxy TCL (toutes les APIs Grand Lyon)
 *
 * Routes :
 *   GET /alerts                      → tclalertetrafic_2/all.json
 *   GET /passages?id=<int>[&sortby=&sortorder=]  → tclpassagearret/all.json
 *   GET /vehicles                    → siri-lite/2.0/vehicle-monitoring.json
 *   GET /metro-funi-lines?<params>   → GeoServer tcllignemf_2_0_0/items
 *   GET /tram-lines?<params>         → GeoServer tcllignetram_2_0_0/items
 *   GET /rx-line?<params>            → GeoServer rx_rhonexpress.rxligne_2_0_0/items
 *   GET /bus-lines?<params>          → GeoServer tcllignebus_2_0_0/items
 *   GET /stops?<params>              → GeoServer tclarret/items
 *   GET /parc-relais                 → GeoServer tclparcrelaisst/items (statique)
 *   GET /parc-relais-tr              → GeoServer tclparcrelaistr/items (temps réel)
 *   GET /bus-termini                 → bus-lines stripped (ligne+sens+nom_destination)
 *   GET /line-mapping                → mapping code_ligne→ligne (toutes lignes, sans géométrie)
 *   GET /velov                       → jcd_jcdecaux.jcdvelov/all.json allégé (stations Vélo'v et disponibilité)
 *   GET /horaires/<fichier>          → fiches horaires théoriques (branche `horaires` du dépôt GitHub,
 *                                      construites chaque nuit par .github/workflows/horaires.yml)
 *   GET /velov-prevision/<fichier>   → modèle de prévision Vélo'v (index.json et modele.json de la branche
 *                                      `velov-prevision`, réentraîné chaque semaine par GitHub Actions)
 *   GET /coupures                    → coupures du réseau lues dans les alertes (coupures.json de la branche
 *                                      `coupures`, relue toutes les 5 minutes par .github/workflows/coupures.yml)
 *   GET /equipements                 → ascenseurs et escaliers mécaniques indisponibles (tclalerteaccessibilite),
 *                                      avec les quais de leur station (tclstation)
 *   GET /velov-releves               → {"jours":[…]} : jours UTC pour lesquels des relevés Vélo'v existent
 *   GET /velov-releves?jour=AAAA-MM-JJ → relevés des stations Vélo'v de ce jour UTC (un toutes les 5 minutes,
 *                                      lus par le robot d'entraînement ; voir « Relevés Vélo'v »)
 *   PUT /velov-releves               → import d'un hiver passé, fermé sans la clé IMPORT_KEY
 *
 * Les credentials Grand Lyon sont stockés en secrets Cloudflare chiffrés.
 * Aucune credential n'est dans le code ni dans le binaire iOS.
 *
 * Cache serveur (stale-while-revalidate) :
 *   Grand Lyon reçoit 1 requête toutes les N secondes quel que soit le nombre
 *   d'utilisateurs. Quand le cache est périmé, on sert l'ancienne réponse
 *   immédiatement et on rafraîchit en arrière-plan.
 *   Routes temps réel (vehicles, passages, alerts, parc-relais-tr, velov, coupures, equipements) : cache partagé
 *   par un objet durable (LiveCache), seul cache effectif sur une adresse *.workers.dev.
 *   Autres routes : caches.default.
 *   TTL par route : passages 15 s, vehicles/parc-relais-tr 30 s,
 *                   alerts 60 s, velov 60 s, coupures 60 s, parc-relais statique 1 h, horaires 1 h,
 *                   velov-prevision 1 h, GeoServer 24 h.
 *   /vehicles suit les vagues de publication de Grand Lyon (vehiclesFreshness) et
 *   annonce la prochaine dans l'en-tête X-Refresh-In, que les applications suivent.
 *   /velov-releves ne passe par aucun cache : il lit l'historique de l'objet durable VelovReadings.
 *
 * Tâches planifiées (crons de wrangler.toml, voir SCHEDULED_JOBS) : relevé des stations Vélo'v
 * toutes les 5 minutes ; collecte des positions chaque minute une fois R2 activé.
 *
 * Déploiement : bash cloudflare-worker/deploy.sh
 */

const DATA_BASE     = "https://data.grandlyon.com";
const DOWNLOAD_BASE = "https://download.data.grandlyon.com/ws/rdata";
const GEO_BASE      = `${DATA_BASE}/geoserver/ogc/features/v1/collections`;

const ALERTS_URL    = `${DOWNLOAD_BASE}/tcl_sytral.tclalertetrafic_2/all.json`;
const PASSAGES_URL  = `${DOWNLOAD_BASE}/tcl_sytral.tclpassagearret/all.json`;
// MaximumVehicles=3000 couvre largement la totalité du parc TCL (~800 véhicules en heure de pointe).
// Sans ce paramètre, Grand Lyon répond avec ≤ 200 véhicules par défaut (MoreData: true ignoré).
const VEHICLES_URL  = `${DATA_BASE}/siri-lite/2.0/vehicle-monitoring.json?MaximumVehicles=3000`;
// Ascenseurs et escaliers mécaniques indisponibles, et stations du métro : le code de lieu d'une panne (5101)
// est celui des accès de sa station sans leur dernier chiffre (51011, 51012), qui portent les identifiants de ses quais.
const OUTAGES_URL   = `${DOWNLOAD_BASE}/tcl_sytral.tclalerteaccessibilite/all.json?maxfeatures=1000`;
const STATIONS_URL  = `${GEO_BASE}/sytral:tcl_sytral.tclstation/items?f=application/json&limit=1000`;
// Stations Vélo'v (données ouvertes publiques, ~460 stations) : le relais ne garde que les champs utiles.
const VELOV_URL     = `${DOWNLOAD_BASE}/jcd_jcdecaux.jcdvelov/all.json?maxfeatures=1000`;

// Fichiers JSON publiés par GitHub Actions sur des branches du dépôt et relayés sous
// /<branche>/<fichier> : fiches horaires théoriques (`horaires`), modèle de prévision Vélo'v
// (`velov-prevision`).
const GITHUB_RAW = "https://raw.githubusercontent.com/solal3105/alerte-tcl";
// Seuls les fichiers listés ici sont relayés — le worker n'est pas un proxy ouvert.
const PUBLISHED_FILES = new Map([
  ["horaires",        /^(index\.json|lignes\/[A-Z0-9]{1,16}\/[AR]\.json)$/],
  ["velov-prevision", /^(index|modele)\.json$/],
]);

const GEO_COLLECTIONS = {
  "metro-funi-lines": "sytral:tcl_sytral.tcllignemf_2_0_0",
  "tram-lines":       "sytral:tcl_sytral.tcllignetram_2_0_0",
  "rx-line":          "sytral:rx_rhonexpress.rxligne_2_0_0",
  "bus-lines":        "sytral:tcl_sytral.tcllignebus_2_0_0",
  "stops":            "sytral:tcl_sytral.tclarret",
  "parc-relais":      "sytral:tcl_sytral.tclparcrelaisst",
  "parc-relais-tr":   "sytral:tcl_sytral.tclparcrelaistr",
};

// TTL (secondes) par route — fréquence de rafraîchissement côté serveur.
// En dehors de ces routes, les collections GeoServer statiques utilisent GEO_TTL.
const ROUTE_TTL = {
  "/vehicles":       30,   // positions temps réel : sert à la reprise après échec, la fraîcheur suit vehiclesFreshness
  "/passages":       15,   // prochains passages
  "/parc-relais-tr": 30,   // occupation P+R temps réel
  "/alerts":         60,   // alertes trafic
  "/velov":          60,   // disponibilité des stations Vélo'v
  "/coupures":       60,   // coupures du réseau, republiées au plus toutes les 5 minutes
  "/equipements":    300,  // ascenseurs et escaliers mécaniques indisponibles
  "/parc-relais":    3600, // données P+R statiques
  "/horaires":       3600, // fiches horaires, régénérées chaque nuit
  "/velov-prevision": 3600, // modèle de prévision Vélo'v, réentraîné chaque semaine
};
const GEO_TTL = 86400; // lignes, arrêts — données quasi-statiques
// Attente maximale d'un rafraîchissement bloquant (cache très périmé) avant de servir l'ancienne réponse.
const REFRESH_WAIT_MS = 4000;
// Abandon d'une requête amont des routes temps réel : un appel bloqué ne doit pas geler le cache.
const UPSTREAM_TIMEOUT_MS = 8000;
// Délai avant un nouvel essai après un échec amont (au plus le TTL de la route).
const RETRY_AFTER_FAILURE_MS = 10000;

const ALLOWED_UA        = /^AlerteTCL\//;
const ALLOWED_SORTBY    = new Set(["heurepassage", "id"]);
const ALLOWED_SORTORDER = new Set(["asc", "desc"]);

function parsePositiveInt(raw) {
  if (!raw) return null;
  const n = parseInt(raw, 10);
  if (isNaN(n) || n <= 0 || String(n) !== String(raw).trim()) return null;
  return n;
}

/**
 * Effectue la requête upstream et stocke le résultat dans caches.default.
 * On utilise max-age=86400 pour que Cloudflare conserve l'entrée longtemps ;
 * la fraîcheur réelle est gérée par notre header X-Cached-At.
 */
async function doRefresh(cacheKey, upstreamURL, authHeaders, cache) {
  const upstream = await fetch(upstreamURL, { method: "GET", headers: authHeaders });
  const body = await upstream.arrayBuffer();

  if (upstream.ok) {
    const toStore = new Response(body, {
      status: upstream.status,
      headers: {
        "Content-Type": "application/json",
        "Cache-Control": "public, max-age=86400",
        "X-Cached-At":  String(Date.now()),
      },
    });
    await cache.put(cacheKey, toStore);
  }

  return new Response(body, {
    status:  upstream.status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

/**
 * Routes dérivées (réponse recomposée côté serveur) : cache frais → réponse immédiate ;
 * cache périmé → ancienne réponse immédiate et recomposition en arrière-plan ;
 * aucun cache → recomposition bloquante (premier utilisateur seulement).
 */
async function cachedDerived(request, ctx, ttl, refresh) {
  const cache    = caches.default;
  const cacheKey = new Request(request.url);
  const cached = await cache.match(cacheKey);
  if (cached) {
    const cachedAt   = parseInt(cached.headers.get("X-Cached-At") ?? "0", 10);
    const ageSeconds = (Date.now() - cachedAt) / 1000;
    if (ageSeconds >= ttl) ctx.waitUntil(refresh(cacheKey, cache));
    const body = await cached.arrayBuffer();
    return new Response(body, {
      status:  cached.status,
      headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
    });
  }
  return refresh(cacheKey, cache);
}

/** Met en cache une réponse recomposée (JSON déjà sérialisé) et la renvoie. */
async function storeDerived(cacheKey, cache, json) {
  const buf = new TextEncoder().encode(json);
  const toStore = new Response(buf, {
    status: 200,
    headers: {
      "Content-Type": "application/json",
      "Cache-Control": "public, max-age=86400",
      "X-Cached-At":  String(Date.now()),
    },
  });
  await cache.put(cacheKey, toStore);
  return new Response(buf, {
    status: 200,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

/** Réponse d'erreur amont relayée telle quelle, sans mise en cache. */
async function passThroughError(upstream) {
  const body = await upstream.arrayBuffer();
  return new Response(body, {
    status: upstream.status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

/**
 * Chargement de /velov : ~460 stations et 500 Ko côté Grand Lyon,
 * réduits aux champs affichés (≈40 Ko). Horodatage converti en secondes epoch.
 */
async function loadVelov() {
  const upstream = await fetch(VELOV_URL, {
    headers: { "Accept": "application/json", "User-Agent": "AlerteTCL-proxy/1.0" },
    signal: AbortSignal.timeout(UPSTREAM_TIMEOUT_MS),
  });
  if (!upstream.ok) return passThroughError(upstream);
  const data = await upstream.json();
  const stations = (data.values ?? []).map(s => {
    const avail = s.total_stands?.availabilities ?? s.main_stands?.availabilities ?? {};
    const updated = s.last_update ? Date.parse(String(s.last_update).replace(" ", "T")) : NaN;
    return {
      id:       Number(s.number),
      name:     s.name ?? "",
      address:  s.address ?? "",
      lat:      Number(s.lat),
      lng:      Number(s.lng),
      bikes:    Number(avail.bikes ?? s.available_bikes ?? 0),
      ebikes:   Number(avail.electricalBikes ?? 0),
      mbikes:   Number(avail.mechanicalBikes ?? 0),
      stands:   Number(avail.stands ?? s.available_bike_stands ?? 0),
      capacity: Number(s.total_stands?.capacity ?? s.bike_stands ?? 0),
      open:     s.status === "OPEN",
      updated:  Number.isNaN(updated) ? null : Math.floor(updated / 1000),
    };
  }).filter(s => Number.isFinite(s.lat) && Number.isFinite(s.lng) && s.id > 0);
  return new Response(JSON.stringify({ stations }), { headers: { "Content-Type": "application/json" } });
}

// Quais de chaque station du métro (code de lieu → identifiants), relus une fois par jour.
let stationQuays = { at: 0, byPlace: new Map() };

/** Les stations ne changent presque jamais : un échec garde les dernières connues, et les pannes partent sans attendre mieux. */
async function readStationQuays() {
  if (Date.now() - stationQuays.at < GEO_TTL * 1000) return stationQuays.byPlace;
  try {
    const upstream = await fetch(STATIONS_URL, { signal: AbortSignal.timeout(UPSTREAM_TIMEOUT_MS) });
    if (!upstream.ok) return stationQuays.byPlace;
    const byPlace = new Map();
    for (const { properties } of (await upstream.json()).features) {
      const place = Math.floor(properties.id_station / 10);
      const quays = byPlace.get(place) ?? new Set();
      for (const id of (properties.desserte ?? "").split(",")) if (Number(id) > 0) quays.add(Number(id));
      byPlace.set(place, quays);
    }
    stationQuays = { at: Date.now(), byPlace };
  } catch { /* les dernières connues */ }
  return stationQuays.byPlace;
}

/** Chargement de /equipements : les pannes du moment, réduites à ce que lisent les applications (StationOutagesFile). */
async function loadStationOutages(env) {
  const [upstream, quays] = await Promise.all([
    fetch(OUTAGES_URL, { headers: grandLyonHeaders(env), signal: AbortSignal.timeout(UPSTREAM_TIMEOUT_MS) }),
    readStationQuays(),
  ]);
  if (!upstream.ok) return passThroughError(upstream);
  const rows = (await upstream.json()).values ?? [];
  return new Response(JSON.stringify({
    format: 1,
    updated: rows.map(row => row.date_maj ?? "").sort().at(-1) || null,
    outages: rows.map(row => ({
      type:    row.type_equipement ?? "",
      station: row.nom_station ?? "",
      quays:   [...(quays.get(Number(row.code_lieu)) ?? [])],
      place:   row.equipement ?? "",
      cause:   row.cause ?? "",
      end:     row.fin_indispo || null,
      advice:  row.consequence ?? "",
    })),
  }), { headers: { "Content-Type": "application/json" } });
}

/**
 * Variante de doRefresh pour /bus-termini :
 * Fetche la collection bus-lines complète (22 MB) côté serveur,
 * ne conserve que ligne/sens/nom_destination (≈50 KB), cache le résultat allégé.
 */
async function doRefreshBusTermini(cacheKey, authHeaders, cache) {
  const upstreamURL = `${GEO_BASE}/${GEO_COLLECTIONS["bus-lines"]}/items?limit=5000&f=json&sortby=gid`;
  const upstream = await fetch(upstreamURL, { method: "GET", headers: authHeaders });
  if (!upstream.ok) return passThroughError(upstream);

  const data = await upstream.json();
  const stripped = JSON.stringify({
    features: data.features.map(f => ({
      properties: {
        ligne:           f.properties.ligne           ?? null,
        sens:            f.properties.sens            ?? null,
        nom_destination: f.properties.nom_destination ?? null,
      },
    })),
  });
  return storeDerived(cacheKey, cache, stripped);
}

/**
 * Variante de doRefresh pour /line-mapping :
 * Fetche toutes les collections de lignes (bus paginé, metro/funi, tram, RX),
 * extrait uniquement code_ligne → ligne, et retourne un objet mapping compact.
 * Payload upstream : ~22 MB → retourné au client : ~30 KB.
 */
async function doRefreshLineMapping(cacheKey, authHeaders, cache) {
  const mapping = {};

  // Collecte les entrées code_ligne → ligne depuis une liste de features GeoServer
  function extractMapping(features) {
    for (const f of features) {
      const code = (f.properties?.code_ligne ?? "").trim();
      const ligne = (f.properties?.ligne ?? "").trim();
      if (code && ligne && code !== ligne) {
        mapping[code] = ligne;
      }
    }
  }

  // Bus-lines : paginé (1727 features, GeoServer limite à 1000 par page)
  let offset = 0;
  let total = null;
  let pageCount = 0;
  do {
    const url = `${GEO_BASE}/${GEO_COLLECTIONS["bus-lines"]}/items?limit=1000&startIndex=${offset}&sortby=gid&f=json`;
    const resp = await fetch(url, { method: "GET", headers: authHeaders });
    if (!resp.ok) break;
    const data = await resp.json();
    if (total === null) total = data.numberMatched ?? 0;
    extractMapping(data.features ?? []);
    pageCount = (data.features ?? []).length;
    offset += pageCount;
  } while (pageCount > 0 && offset < total);

  // Metro/funi, tram, RX — petit nombre de features, pas besoin de pagination
  for (const key of ["metro-funi-lines", "tram-lines", "rx-line"]) {
    const url = `${GEO_BASE}/${GEO_COLLECTIONS[key]}/items?limit=100&f=json`;
    const resp = await fetch(url, { method: "GET", headers: authHeaders });
    if (!resp.ok) continue;
    const data = await resp.json();
    extractMapping(data.features ?? []);
  }

  return storeDerived(cacheKey, cache, JSON.stringify({ mapping }));
}

/**
 * Stratégie stale-while-revalidate :
 *  - Cache frais (age < ttl)  → réponse immédiate depuis le cache.
 *  - Cache périmé (age ≥ ttl) → réponse immédiate depuis le cache stale
 *                                + refresh en arrière-plan (ctx.waitUntil).
 *  - Aucun cache               → attend la réponse upstream (premier utilisateur).
 *
 * Résultat : Grand Lyon reçoit au plus 1 requête par TTL, quel que soit
 * le nombre d'utilisateurs qui polleraient en même temps.
 */
async function cachedProxyFetch(cacheKeyURL, upstreamURL, authHeaders, ctx, ttl) {
  const cache    = caches.default;
  const cacheKey = new Request(cacheKeyURL);

  const cached = await cache.match(cacheKey);
  if (cached) {
    const cachedAt   = parseInt(cached.headers.get("X-Cached-At") ?? "0", 10);
    const ageSeconds = (Date.now() - cachedAt) / 1000;

    if (ageSeconds < ttl) {
      // Fraîche — servir directement depuis le cache
      const body = await cached.arrayBuffer();
      return new Response(body, {
        status:  cached.status,
        headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
      });
    }

    // Très périmée (première demande après une période creuse) : servir cette entrée
    // montrerait des passages vieux de plusieurs dizaines de minutes, que les applications
    // écartent comme passés (« Aucun passage prévu »). On rafraîchit AVANT de répondre,
    // avec une attente bornée ; l'ancienne réponse ne sert que si l'amont ne répond pas à temps.
    const hardCapSeconds = Math.max(ttl * 4, 60);
    if (ageSeconds >= hardCapSeconds) {
      const refresh = doRefresh(cacheKey, upstreamURL, authHeaders, cache).catch(() => null);
      ctx.waitUntil(refresh);
      const fresh = await Promise.race([
        refresh,
        new Promise(resolve => setTimeout(() => resolve(null), REFRESH_WAIT_MS)),
      ]);
      if (fresh && fresh.ok) return fresh;
      const body = await cached.arrayBuffer();
      return new Response(body, {
        status:  cached.status,
        headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
      });
    }

    // Modérément périmée — servir le stale immédiatement + rafraîchir en arrière-plan
    ctx.waitUntil(doRefresh(cacheKey, upstreamURL, authHeaders, cache));
    const body = await cached.arrayBuffer();
    return new Response(body, {
      status:  cached.status,
      headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
    });
  }

  // Cache miss — doit attendre upstream (uniquement le tout premier utilisateur)
  return doRefresh(cacheKey, upstreamURL, authHeaders, cache);
}

/** En-têtes des appels authentifiés à Grand Lyon (identifiants en secrets Cloudflare). */
function grandLyonHeaders(env) {
  return {
    Authorization: `Basic ${btoa(`${env.GRANDLYON_USERNAME}:${env.GRANDLYON_PASSWORD}`)}`,
    Accept: "application/json",
    "User-Agent": "AlerteTCL-Proxy/1.0",
  };
}

// ── Cache partagé des routes temps réel ────────────────────────────────────
// caches.default n'a aucun effet sur une adresse *.workers.dev : toutes les requêtes des
// applications partaient jusqu'à Grand Lyon (459 requêtes SIRI en cinq minutes, relevées par
// data.grandlyon.com le 8 octobre 2026). Chaque réponse temps réel est donc gardée par un objet
// durable LiveCache, un par clé et unique sur tout le réseau Cloudflare, qui ne laisse partir
// qu'une requête amont à la fois : Grand Lyon reçoit au plus une requête par TTL et par clé,
// quel que soit le nombre d'utilisateurs. Chaque instance du worker garde aussi la dernière
// réponse en mémoire jusqu'au TTL, pour ne pas solliciter l'objet durable à chaque appel.

/**
 * Route temps réel de l'URL : { key, ttl, load(env) }, { error } si les paramètres sont
 * invalides, null pour une autre route. La clé ne retient que les paramètres utiles, pour
 * qu'une query string arbitraire ne contourne pas le cache.
 */
function liveRoute(url) {
  const { pathname, searchParams } = url;
  const relay = (upstreamURL) => (env) =>
    fetch(upstreamURL, { headers: grandLyonHeaders(env), signal: AbortSignal.timeout(UPSTREAM_TIMEOUT_MS) });
  switch (pathname) {
    case "/vehicles":
      return { key: pathname, ttl: ROUTE_TTL[pathname], load: relay(VEHICLES_URL), freshness: vehiclesFreshness };
    case "/alerts":
      return { key: pathname, ttl: ROUTE_TTL[pathname], load: relay(ALERTS_URL) };
    case "/parc-relais-tr":
      return {
        key: pathname, ttl: ROUTE_TTL[pathname],
        load: relay(`${GEO_BASE}/${GEO_COLLECTIONS["parc-relais-tr"]}/items?f=application/json&limit=100&sortby=gid`),
      };
    case "/velov":
      return { key: pathname, ttl: ROUTE_TTL[pathname], load: loadVelov };
    case "/equipements":
      return { key: pathname, ttl: ROUTE_TTL[pathname], load: loadStationOutages };
    case "/coupures":
      // Lues par GitHub Actions, demandées par chaque application à l'ouverture de la carte puis
      // toutes les quelques minutes : sans ce cache, chaque appel partirait chez GitHub. Aucune
      // credential Grand Lyon ne part vers GitHub.
      return {
        key: pathname, ttl: ROUTE_TTL[pathname],
        load: () => fetch(`${GITHUB_RAW}/coupures/coupures.json`, {
          headers: { Accept: "application/json", "User-Agent": "AlerteTCL-Proxy/1.0" },
          signal: AbortSignal.timeout(UPSTREAM_TIMEOUT_MS),
        }),
      };
    case "/passages": {
      // Chaque arrêt (et chaque tri) a sa propre clé.
      const stopId = parsePositiveInt(searchParams.get("id"));
      if (!stopId) return { error: new Response("Bad Request: missing or invalid id", { status: 400 }) };
      let query = `?id=${stopId}`;
      let upstreamURL = `${PASSAGES_URL}?field=id&value=${stopId}&compact=false&maxfeatures=2000`;
      const sortby = searchParams.get("sortby");
      const sortorder = searchParams.get("sortorder");
      if (sortby && ALLOWED_SORTBY.has(sortby)) {
        query += `&sortby=${sortby}`;
        upstreamURL += `&sortby=${sortby}`;
      }
      if (sortorder && ALLOWED_SORTORDER.has(sortorder)) {
        query += `&sortorder=${sortorder}`;
        upstreamURL += `&sortorder=${sortorder}`;
      }
      return { key: pathname + query, ttl: ROUTE_TTL[pathname], load: relay(upstreamURL) };
    }
    default:
      return null;
  }
}

// Les positions arrivent chez Grand Lyon par vagues, environ toutes les 30 s, à des instants
// irréguliers, et la position la plus récente d'une vague peut déjà avoir 0 à 25 s quand elle
// paraît : l'heure des positions ne dit donc pas quand la vague a été publiée (le 21 octobre
// 2026, s'y fier faisait appeler Grand Lyon 5 fois par minute). On se cale sur ce qu'on observe :
// une copie dont la position la plus récente a changé vient d'une nouvelle vague, publiée au
// plus tôt depuis notre appel précédent ; la suivante est attendue VEHICLES_WAVE_MS plus tard.
// VEHICLES_WAVE_MS est un peu plus court que l'écart moyen entre vagues : on arrive parfois en
// avance, on redemande alors VEHICLES_RETRY_MS plus tard, ce qui recale l'horloge au plus près
// de la vague (2 à 3 appels par minute). Vague manquée : VEHICLES_LATE_MS ; flux arrêté (nuit,
// panne) : VEHICLES_STALLED_GAP_MS.
const VEHICLES_WAVE_MS        = 29000;
const VEHICLES_RETRY_MS       = 4000;
const VEHICLES_LATE_AFTER_MS  = 45000;
const VEHICLES_LATE_MS        = 15000;
const VEHICLES_STALLED_MS     = 120000;
const VEHICLES_STALLED_GAP_MS = 45000;
const RECORDED_AT = /"RecordedAtTime"\s*:\s*"([^"]+)"/g;

/** { freshUntil, newest, changedAt } d'une copie des véhicules, d'après la copie précédente. */
function vehiclesFreshness(body, fetchedAt, previous) {
  let newest = 0;
  for (const match of new TextDecoder().decode(body).matchAll(RECORDED_AT)) {
    const time = Date.parse(match[1]);
    if (time > newest) newest = time;
  }
  const changed = !previous?.changedAt || newest > previous.newest;
  const changedAt = changed ? fetchedAt : previous.changedAt;
  const sinceChange = fetchedAt - changedAt;
  const gap = changed                              ? VEHICLES_WAVE_MS
            : sinceChange < VEHICLES_LATE_AFTER_MS ? VEHICLES_RETRY_MS
            : sinceChange < VEHICLES_STALLED_MS    ? VEHICLES_LATE_MS
            :                                        VEHICLES_STALLED_GAP_MS;
  return { freshUntil: fetchedAt + gap, newest, changedAt };
}

/**
 * Réponse servie aux applications depuis une entrée de cache { status, body, at, freshUntil }.
 * X-Refresh-In (ms) dit aux applications quand redemander pour tomber sur la copie suivante.
 */
function liveResponse(entry) {
  return new Response(entry.body, {
    status: entry.status,
    headers: {
      "Content-Type": "application/json",
      "Cache-Control": "no-store",
      "X-Cached-At": String(entry.at),
      "X-Fresh-Until": String(entry.freshUntil),
      "X-Refresh-In": String(Math.max(0, entry.freshUntil - Date.now())),
    },
  });
}

// Mémoire de l'instance du worker : clé → { status, body, at, freshUntil } (réponses réussies seulement).
const isolateEntries = new Map();
const ISOLATE_MAX_ENTRIES = 300;

async function serveLive(route, env) {
  const kept = isolateEntries.get(route.key);
  if (kept && Date.now() < kept.freshUntil) return liveResponse(kept);

  const stub = env.LIVE_CACHE.get(env.LIVE_CACHE.idFromName(route.key));
  const response = await stub.fetch(`https://live-cache${route.key}`);
  if (response.ok) {
    if (isolateEntries.size >= ISOLATE_MAX_ENTRIES) isolateEntries.clear();
    const entry = {
      status: response.status,
      body: await response.arrayBuffer(),
      at: parseInt(response.headers.get("X-Cached-At") ?? "0", 10),
      freshUntil: parseInt(response.headers.get("X-Fresh-Until") ?? "0", 10),
    };
    isolateEntries.set(route.key, entry);
    return liveResponse(entry);
  }
  // L'objet durable perd sa copie quand il reste inactif ; si Grand Lyon ne répond pas à ce
  // moment-là, la dernière copie connue de cette instance vaut mieux qu'une erreur.
  return kept ? liveResponse(kept) : response;
}

/**
 * Objet durable : dernière réponse d'une route temps réel, en mémoire (perdue quand l'objet,
 * inactif quelques secondes, est déchargé : la demande suivante la recharge).
 *  - Fraîche (avant freshUntil : ttl, ou vague suivante pour les véhicules) → servie telle quelle.
 *  - Périmée                             → servie, rafraîchissement en arrière-plan ; pour une route
 *    calée sur les vagues amont, la nouvelle copie est attendue (au plus REFRESH_WAIT_MS).
 *  - Très périmée (après une période creuse) ou absente → rafraîchissement attendu
 *    (au plus REFRESH_WAIT_MS si une ancienne réponse existe, sinon jusqu'à la réponse amont).
 * Un seul rafraîchissement à la fois ; après un échec, pas de nouvel essai avant
 * min(ttl, RETRY_AFTER_FAILURE_MS).
 */
export class LiveCache {
  constructor(state, env) {
    this.env = env;
    this.entry = null;      // { status, body, at, freshUntil }
    this.refreshing = null; // Promise<{ status, body, at, freshUntil }>
    this.failedAt = 0;
  }

  async fetch(request) {
    const route = liveRoute(new URL(request.url));
    if (!route || route.error) return new Response("Not Found", { status: 404 });

    const now = Date.now();
    if (this.entry && now < this.entry.freshUntil) return liveResponse(this.entry);

    const ttlMs = route.ttl * 1000;
    const mayRetry = now - this.failedAt >= Math.min(ttlMs, RETRY_AFTER_FAILURE_MS);
    const refresh = this.refreshing ?? (mayRetry ? this.refresh(route) : null);
    if (!refresh) return this.entry ? liveResponse(this.entry) : new Response("Bad Gateway", { status: 502 });

    if (!this.entry) return liveResponse(await refresh);
    // Route calée sur les vagues amont : la copie suivante vient d'être publiée, on l'attend.
    // Sinon, même règle que cachedProxyFetch : au-delà de max(4 × ttl, 60 s), l'ancienne réponse
    // montrerait des passages déjà écartés par les applications ; on attend la nouvelle.
    if (route.freshness || now - this.entry.at >= Math.max(ttlMs * 4, 60_000)) {
      let timer;
      await Promise.race([refresh, new Promise(resolve => { timer = setTimeout(resolve, REFRESH_WAIT_MS); })]);
      clearTimeout(timer);
    }
    return liveResponse(this.entry);
  }

  refresh(route) {
    this.refreshing = (async () => {
      try {
        const upstream = await route.load(this.env);
        const body = await upstream.arrayBuffer();
        const at = Date.now();
        const freshness = route.freshness
          ? route.freshness(body, at, this.entry)
          : { freshUntil: at + route.ttl * 1000 };
        const result = { status: upstream.status, body, at, ...freshness };
        if (upstream.ok) this.entry = result;
        else this.failedAt = Date.now();
        return result;
      } catch {
        this.failedAt = Date.now();
        const at = Date.now();
        return { status: 502, body: "Bad Gateway", at, freshUntil: at };
      } finally {
        this.refreshing = null;
      }
    })();
    return this.refreshing;
  }
}

// ── Relevés Vélo'v ─────────────────────────────────────────────────────────
// Toutes les 5 minutes (déclencheur planifié), l'état de chaque station est relevé et gardé
// READINGS_KEPT_DAYS jours : le robot hebdomadaire de GitHub Actions les lit par /velov-releves
// pour réentraîner le modèle de prévision. Les hivers, eux, restent (voir WINTER_START) : à Noël, il
// a besoin des Noëls passés. Le relevé part de la copie de /velov tenue par le cache
// partagé, comme une application : Grand Lyon ne reçoit rien de plus que la requête par TTL déjà
// permise (copie fraîche → réutilisée ; périmée → c'est cet appel qui la fait rafraîchir).
// L'historique vit dans un objet durable à part (VelovReadings, SQLite) : LiveCache reste un cache
// en mémoire sur le chemin des applications, que la lecture d'une journée entière (≈ 2,6 Mo) ne
// doit pas ralentir. Une ligne par relevé (≈ 9 Ko de JSON pour ≈ 460 stations), pas une par
// station : 288 écritures par jour au lieu de 130 000, l'offre gratuite en permet 100 000.
const READINGS_FIELDS = ["id", "elec", "meca", "places", "capacite", "ouvert"];
const READINGS_KEPT_DAYS = 75;
// Du 20 octobre au 10 janvier : les vacances de Noël et les huit semaines d'avant, dont le robot tire
// l'habitude des stations (velov-prevision/christmas.py). On garde l'hiver en cours et KEPT_WINTERS passés.
const WINTER_START = "10-20";
const WINTER_END = "01-10";
const KEPT_WINTERS = 4;
// Âge maximal de la copie de /velov pour être relevée : plus vieille, c'est que l'amont ne répond
// plus (dernière copie connue resservie). Une journée UTC est donc figée ce délai après minuit.
const READINGS_MAX_AGE_SECONDS = 600;
const DAY_SECONDS = 86400;

/** Début (secondes epoch) du jour UTC « AAAA-MM-JJ », null si ce n'est pas une date réelle. */
function parseDay(raw) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(raw)) return null;
  const time = Date.parse(`${raw}T00:00:00Z`);
  return !Number.isNaN(time) && isoDay(time / 1000) === raw ? time / 1000 : null;
}

/** Jour UTC « AAAA-MM-JJ » d'un instant en secondes epoch. */
function isoDay(seconds) {
  return new Date(seconds * 1000).toISOString().slice(0, 10);
}

/** Premier jour (secondes epoch) du plus ancien hiver encore gardé à l'instant `seconds`. */
function oldestKeptWinter(seconds) {
  const day = isoDay(seconds);
  const winter = parseInt(day.slice(0, 4), 10) - (day.slice(5) < WINTER_START ? 1 : 0);
  return parseDay(`${winter - KEPT_WINTERS}-${WINTER_START}`);
}

/** L'unique objet durable qui garde les relevés. */
function velovReadings(env) {
  return env.VELOV_READINGS.get(env.VELOV_READINGS.idFromName("velov"));
}

/** Relève les stations depuis la copie partagée de /velov ; rien n'est enregistré si l'amont a échoué. */
async function collectVelovReadings(env) {
  const copy = await serveLive(liveRoute(new URL("https://relais/velov")), env);
  if (!copy.ok) return;
  const { stations } = await copy.json();
  if (!stations.length) return;
  await velovReadings(env).fetch("https://velov-readings/", {
    method: "POST",
    body: JSON.stringify({
      t: Math.floor(parseInt(copy.headers.get("X-Cached-At"), 10) / 1000),
      updated: stations.reduce((newest, s) => Math.max(newest, s.updated ?? 0), 0),
      // Triées par identifiant : deux copies aux mêmes valeurs donnent le même texte.
      stations: stations
        .map(s => [s.id, s.ebikes, s.mbikes, s.stands, s.capacity, s.open ? 1 : 0])
        .sort((a, b) => a[0] - b[0]),
    }),
  });
}

/**
 * Range dans l'historique les relevés d'un hiver que le relais n'a pas vu lui-même (PUT /velov-releves).
 * Fermé d'ordinaire : il faut le secret IMPORT_KEY, posé le temps d'un import (`wrangler secret put
 * IMPORT_KEY`) puis retiré (`wrangler secret delete IMPORT_KEY`).
 */
function importReadings(request, env) {
  if (!env.IMPORT_KEY || request.headers.get("Authorization") !== `Bearer ${env.IMPORT_KEY}`) {
    return new Response("Forbidden", { status: 403 });
  }
  return velovReadings(env).fetch("https://velov-readings/", { method: "PUT", body: request.body });
}

/**
 * Objet durable : historique des relevés Vélo'v, une ligne par relevé.
 *   t        heure (secondes epoch) à laquelle le relais a lu les stations chez Grand Lyon
 *   updated  mise à jour de station la plus récente annoncée par Grand Lyon (0 si aucune)
 *   stations JSON [[id, elec, meca, places, capacite, ouvert], …] trié par identifiant
 * POST enregistre un relevé (tâche planifiée seulement) ; PUT range ceux d'un hiver passé, que le worker
 * ne relaie qu'avec la clé d'import (voir importReadings) ;
 * GET liste les jours, GET ?jour= rend les relevés d'un jour (paramètre validé par le worker).
 */
export class VelovReadings {
  constructor(state) {
    this.sql = state.storage.sql;
    this.sql.exec(
      "CREATE TABLE IF NOT EXISTS readings (t INTEGER PRIMARY KEY, updated INTEGER NOT NULL, stations TEXT NOT NULL)"
    );
  }

  async fetch(request) {
    if (request.method === "POST") return this.store(await request.json());
    if (request.method === "PUT") return this.restore(await request.json());
    const day = new URL(request.url).searchParams.get("jour");
    return day === null ? this.days() : this.day(day);
  }

  /**
   * Enregistre un relevé, sauf s'il n'apprend rien :
   *  - copie trop vieille (amont en panne) ou pas plus récente que le dernier relevé (même copie
   *    du cache resservie) ;
   *  - flux figé chez Grand Lyon : même dernière mise à jour ET mêmes valeurs que le dernier
   *    relevé. Les deux conditions ensemble, pour qu'une station à l'horloge déréglée, qui
   *    bloquerait la dernière mise à jour, n'arrête pas la collecte pour toujours.
   * Un trou dans les heures des relevés veut donc dire « pas de donnée nouvelle », jamais « rien n'a bougé ».
   * Le premier enregistrement d'un jour purge ceux d'avant (voir purge).
   */
  store({ t, updated, stations }) {
    const payload = JSON.stringify(stations);
    const [last] = this.sql.exec("SELECT t, updated, stations FROM readings ORDER BY t DESC LIMIT 1").toArray();
    const tooOld = Date.now() / 1000 - t > READINGS_MAX_AGE_SECONDS;
    const known = last && (t <= last.t || (updated === last.updated && payload === last.stations));
    if (!tooOld && !known) {
      this.sql.exec("INSERT INTO readings (t, updated, stations) VALUES (?, ?, ?)", t, updated, payload);
      if (!last || isoDay(last.t) !== isoDay(t)) this.purge(t);
    }
    return new Response(null, { status: 204 });
  }

  /**
   * Retire les jours au-delà de READINGS_KEPT_DAYS, sauf ceux des hivers gardés. Des jours entiers : à part
   * aujourd'hui, un jour listé n'est jamais amputé de son début. Une fois par jour et pas à chaque relevé :
   * la requête parcourt tous les hivers, et l'offre gratuite limite les lignes lues.
   */
  purge(t) {
    this.sql.exec(
      `DELETE FROM readings WHERE t < ? OR (t < ? AND strftime('%m-%d', t, 'unixepoch') > ? AND strftime('%m-%d', t, 'unixepoch') < ?)`,
      oldestKeptWinter(t), t - t % DAY_SECONDS - READINGS_KEPT_DAYS * DAY_SECONDS, WINTER_END, WINTER_START
    );
  }

  /** Range les relevés [{t, stations}, …] d'un jour passé ; un relevé déjà gardé n'est jamais remplacé. */
  restore(releves) {
    for (const { t, stations } of releves) {
      this.sql.exec("INSERT OR IGNORE INTO readings (t, updated, stations) VALUES (?, 0, ?)", t, JSON.stringify(stations));
    }
    return new Response(null, { status: 204 });
  }

  /** {"jours":["AAAA-MM-JJ",…]} : une lecture d'index par jour gardé, pas un parcours de la table. */
  days() {
    const firstFrom = (from) => this.sql.exec("SELECT MIN(t) AS t FROM readings WHERE t >= ?", from).one().t;
    const jours = [];
    for (let t = firstFrom(0); t !== null; t = firstFrom(t - t % DAY_SECONDS + DAY_SECONDS)) {
      jours.push(isoDay(t));
    }
    return new Response(JSON.stringify({ jours }), {
      headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
    });
  }

  /**
   * Relevés d'un jour UTC, dans l'ordre. Le JSON est assemblé à partir des textes enregistrés,
   * sans les relire : une journée pèse ≈ 2,6 Mo. Un jour passé ne changera plus, il peut être
   * gardé longtemps par celui qui le lit ; le jour en cours, jamais.
   */
  day(jour) {
    const start = parseDay(jour);
    const end = start + DAY_SECONDS;
    const releves = this.sql
      .exec("SELECT t, stations FROM readings WHERE t >= ? AND t < ? ORDER BY t", start, end)
      .toArray()
      .map(row => `{"t":${row.t},"stations":${row.stations}}`);
    const closed = Date.now() / 1000 >= end + READINGS_MAX_AGE_SECONDS;
    return new Response(
      `{"jour":"${jour}","champs":${JSON.stringify(READINGS_FIELDS)},"releves":[${releves.join(",")}]}`,
      {
        headers: {
          "Content-Type": "application/json",
          "Cache-Control": closed ? "public, max-age=31536000, immutable" : "no-store",
        },
      }
    );
  }
}

// ── Collecte des positions ─────────────────────────────────────────────────
// Une photo compacte du flux véhicules par minute, compressée, rangée par jour et par minute
// (positions/AAAA-MM-JJ/HH-MM.json.gz, heure UTC). Elle servira à apprendre les temps de
// parcours réels ; rien n'est lu par les applications.
const POSITIONS_PREFIX = "positions";

function refValue(field) {
  if (field == null) return null;
  return typeof field === "object" ? (field.value ?? null) : field;
}

function compactCall(call) {
  if (!call) return null;
  return {
    stop:    refValue(call.StopPointRef),
    order:   call.Order ?? null,
    aimed:   call.AimedArrivalTime ?? call.AimedDepartureTime ?? null,
    expected: call.ExpectedArrivalTime ?? call.ExpectedDepartureTime ?? null,
  };
}

async function collectPositions(env) {
  if (!env.POSITIONS || !env.GRANDLYON_USERNAME || !env.GRANDLYON_PASSWORD) return;
  const upstream = await fetch(VEHICLES_URL, { headers: grandLyonHeaders(env) });
  if (!upstream.ok) return;
  const data = await upstream.json();

  const vehicles = [];
  for (const delivery of data?.Siri?.ServiceDelivery?.VehicleMonitoringDelivery ?? []) {
    for (const activity of delivery.VehicleActivity ?? []) {
      const journey = activity.MonitoredVehicleJourney ?? {};
      const location = journey.VehicleLocation ?? {};
      const onward = journey.OnwardCalls?.OnwardCall ?? journey.OnwardCalls ?? [];
      vehicles.push({
        id:       refValue(journey.VehicleRef) ?? refValue(activity.VehicleMonitoringRef),
        line:     refValue(journey.LineRef),
        dir:      refValue(journey.DirectionRef),
        dest:     refValue(journey.DestinationRef),
        journey:  journey.FramedVehicleJourneyRef?.DatedVehicleJourneyRef ?? null,
        lat:      location.Latitude ?? null,
        lon:      location.Longitude ?? null,
        bearing:  journey.Bearing ?? null,
        delay:    journey.Delay ?? null,
        status:   journey.VehicleStatus ?? null,
        at:       activity.RecordedAtTime ?? null,
        call:     compactCall(journey.MonitoredCall),
        onward:   Array.isArray(onward) ? onward.slice(0, 3).map(compactCall) : [],
      });
    }
  }

  const now = new Date();
  const iso = now.toISOString();
  const key = `${POSITIONS_PREFIX}/${iso.slice(0, 10)}/${iso.slice(11, 16).replace(":", "-")}.json.gz`;
  const payload = JSON.stringify({ at: iso, count: vehicles.length, vehicles });
  const compressed = await new Response(
    new Blob([payload]).stream().pipeThrough(new CompressionStream("gzip"))
  ).arrayBuffer();
  await env.POSITIONS.put(key, compressed, {
    httpMetadata: { contentType: "application/json", contentEncoding: "gzip" },
    customMetadata: { count: String(vehicles.length) },
  });
}

// Tâches planifiées : expression cron (telle qu'écrite dans wrangler.toml) → collecte. Chaque
// expression déclenche son propre appel ; une expression absente de wrangler.toml ne tourne pas
// (les positions attendent R2).
const SCHEDULED_JOBS = {
  "*/5 * * * *": collectVelovReadings,
  "* * * * *":   collectPositions,
};

export default {
  // Un échec est consigné (wrangler tail) sans faire échouer l'appel : la collecte suivante repart de zéro.
  async scheduled(event, env, ctx) {
    const job = SCHEDULED_JOBS[event.cron];
    if (job) ctx.waitUntil(job(env).catch(error => console.error(`Tâche planifiée « ${event.cron} » : ${error}`)));
  },

  async fetch(request, env, ctx) {
    const userAgent = request.headers.get("User-Agent") ?? "";
    if (!ALLOWED_UA.test(userAgent)) {
      return new Response("Forbidden", { status: 403 });
    }
    if (request.method === "PUT" && new URL(request.url).pathname === "/velov-releves") {
      return importReadings(request, env);
    }
    if (request.method !== "GET") {
      return new Response("Method Not Allowed", { status: 405 });
    }

    if (!env.GRANDLYON_USERNAME || !env.GRANDLYON_PASSWORD) {
      return new Response("Worker misconfigured: missing secrets", { status: 500 });
    }
    const authHeaders = grandLyonHeaders(env);

    const parsedURL = new URL(request.url);
    const { pathname, searchParams } = parsedURL;
    // search = la query string brute (ex: "?f=application/json&limit=10000")
    // On l'utilise pour les routes GeoServer afin d'éviter que URLSearchParams
    // encode les caractères valides comme '/' en '%2F'.
    const rawSearch = parsedURL.search;

    // ── /vehicles | /passages | /alerts | /parc-relais-tr | /velov | /coupures ─
    // Routes temps réel : cache partagé (voir liveRoute et LiveCache).
    const live = liveRoute(parsedURL);
    if (live) return live.error ?? serveLive(live, env);

    // ── /velov-releves[?jour=AAAA-MM-JJ] ─────────────────────────────────────
    // Historique des stations Vélo'v pour le robot d'entraînement (voir VelovReadings).
    if (pathname === "/velov-releves") {
      const day = searchParams.get("jour");
      if (day !== null && parseDay(day) === null) {
        return new Response("Bad Request: invalid jour", { status: 400 });
      }
      return velovReadings(env).fetch(`https://velov-readings/${day === null ? "" : `?jour=${day}`}`);
    }

    // La clé de cache = URL complète du worker (sans credentials, qui restent
    // dans authHeaders et ne sont jamais dans l'URL).
    const cacheKeyURL = request.url;

    // ── /bus-termini ─────────────────────────────────────────────────────────
    // Retourne ligne+sens+nom_destination pour toutes les lignes bus (géométrie strippée).
    // Payload : 22 MB côté GeoServer → ≈50 KB retourné au client.
    if (pathname === "/bus-termini") {
      return cachedDerived(request, ctx, GEO_TTL, (cacheKey, cache) => doRefreshBusTermini(cacheKey, authHeaders, cache));
    }

    // ── /line-mapping ────────────────────────────────────────────────────────
    // Retourne {"mapping": {"code_ligne": "ligne_commerciale", ...}} pour toutes
    // les lignes TCL. Utilisé par l'app pour résoudre les codes SIRI opérationnels.
    if (pathname === "/line-mapping") {
      return cachedDerived(request, ctx, GEO_TTL, (cacheKey, cache) => doRefreshLineMapping(cacheKey, authHeaders, cache));
    }

    // ── /horaires/<fichier> | /velov-prevision/<fichier> ─────────────────────
    // Relais des fichiers publiés sur GitHub (PUBLISHED_FILES). Aucune credential Grand Lyon
    // n'est envoyée à GitHub : on passe des en-têtes publics.
    const [, branch, file] = pathname.match(/^\/([^/]+)\/(.+)$/) ?? [];
    const publishedFiles = PUBLISHED_FILES.get(branch);
    if (publishedFiles) {
      if (!publishedFiles.test(file)) {
        return new Response("Not Found", { status: 404 });
      }
      const publicHeaders = { Accept: "application/json", "User-Agent": "AlerteTCL-Proxy/1.0" };
      return cachedProxyFetch(cacheKeyURL, `${GITHUB_RAW}/${branch}/${file}`, publicHeaders, ctx, ROUTE_TTL[`/${branch}`]);
    }

    // ── /metro-funi-lines | /tram-lines | /bus-lines | /stops ───────────────
    // ── /parc-relais | /parc-relais-tr ─────────────────────────────────────
    // On forward la query string brute (rawSearch) pour ne pas ré-encoder
    // des caractères valides comme '/' dans "f=application/json".
    // GeoServer exige un sortby explicite sur les collections sans clé primaire
    // (metro, tram, bus) — on injecte sortby=gid si l'app ne le fournit pas.
    const collection = GEO_COLLECTIONS[pathname.slice(1)];
    if (collection) {
      let qs = rawSearch;
      if (!searchParams.has("sortby")) {
        qs = qs ? `${qs}&sortby=gid` : "?sortby=gid";
      }
      const upstreamURL = `${GEO_BASE}/${collection}/items${qs}`;
      const ttl = ROUTE_TTL[pathname] ?? GEO_TTL;
      return cachedProxyFetch(cacheKeyURL, upstreamURL, authHeaders, ctx, ttl);
    }

    return new Response("Not Found", { status: 404 });
  },
};
