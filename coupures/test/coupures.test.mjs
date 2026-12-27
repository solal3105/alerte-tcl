// Lecture des alertes du dimanche 22 novembre 2026, 11 h 22, sur un extrait du réseau (lignes B, C,
// D, T3, T4, C8, 36 et 38). Lancer : node --test coupures/test/*.test.mjs
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { preparerReseau, analyser, identiteAlerte, lireCalendrier, lireTexte } from "../lib/analyse.mjs";
import { publier, memeContenu } from "../lib/publication.mjs";

const lire = (nom) => JSON.parse(readFileSync(new URL(nom, import.meta.url), "utf8"));
const reseau = preparerReseau(lire("reseau-extrait.json"));
const alertes = lire("alertes-22-novembre.json").values;
const MAINTENANT = "2026-11-22 11:22:09";
const publie = publier(analyser(alertes, reseau, MAINTENANT), "2026-11-22T10:22:09.000Z");
const de = (ligne) => publie.coupures.filter((c) => c.ligne === ligne);
const noms = (c, sens) => c.arrets.filter((a) => !sens || a.sens === sens).map((a) => a.nom);

test("le métro B interrompu sur toute la ligne est placé, avec toutes ses stations", () => {
  const [b] = de("B");
  assert.equal(b.gravite, "NO_SERVICE");
  assert.deepEqual(b.fenetres, [{ debut: "2026-11-22 04:30:00", fin: "2026-11-22 13:00:00" }]);
  assert.ok(b.effets.every((e) => e.effet === "interruption" && e.toute));
  assert.equal(b.traits.length, 1);
  assert.ok(b.traits[0].deuxSens);
  assert.ok(noms(b).includes("Saxe - Gambetta"));
  assert.ok(noms(b).length >= 10);
});

test("la D ne roule que de Gare de Vaise à Saxe-Gambetta, les lundis et mardis dès 21 h 20", () => {
  const [d] = de("D");
  assert.deepEqual(d.fenetres, [
    { debut: "2026-11-23 21:20:00", fin: "2026-11-24 01:30:00" },
    { debut: "2026-11-24 21:20:00", fin: "2026-11-25 01:30:00" },
  ]);
  assert.equal(d.horairesPartiels, false);
  const fermes = new Set(noms(d));
  for (const n of ["Garibaldi", "Grange Blanche", "Gare de Vénissieux"]) assert.ok(fermes.has(n), n);
  for (const n of ["Saxe - Gambetta", "Gare de Vaise-G.Collomb", "Bellecour"]) assert.ok(!fermes.has(n), n);
  assert.equal(d.bornes.length, 1);
});

test("la station La Soie de la T3 n'est fermée que vers Meyzieu", () => {
  const soie = de("T3").find((c) => c.titre.includes("La Soie"));
  assert.deepEqual(soie.arrets.map(({ nom, sens }) => [nom, sens]), [["Vaulx-en-Velin La Soie", "A"]]);
  assert.equal(soie.traits.length, 0);
});

test("la T3 du soir suit les dates de l'alerte et signale le titre qui les contredit", () => {
  const soir = de("T3").find((c) => c.effets.some((e) => e.effet === "interruption"));
  assert.deepEqual(soir.fenetres, [{ debut: "2026-11-23 20:30:00", fin: "2026-11-24 01:30:00" }]);
  assert.equal(soir.datesContradictoires, true);
  assert.ok(publie.coupures.filter((c) => c !== soir).every((c) => !c.datesContradictoires));
});

test("une déviation déjà dans les horaires et un arrêt reporté ne sont pas des coupures", () => {
  for (const c of publie.coupures) assert.ok(c.effets.every((e) => !e.integree && e.effet !== "arret-deplace"), c.ligne);
  // Le report de l'arrêt Musée des Confluences (36) n'apparaît pas ; sa limitation à Jean Jaurès, si.
  assert.deepEqual(de("36").map((c) => c.effets.map((e) => e.effet)), [["limitation", "limitation"]]);
});

test("une alerte terminée disparaît, une alerte à venir garde ses fenêtres", () => {
  const apres = publier(analyser(alertes, reseau, "2026-11-22 13:30:00"), "x");
  assert.equal(apres.coupures.filter((c) => c.ligne === "B").length, 0);
  assert.equal(apres.coupures.filter((c) => c.ligne === "D").length, 1);
});

test("l'identité d'une alerte est celle des applications", () => {
  // Même valeur dans AlertIdentityTest (module partagé).
  const a = { ligne_com: "D", ligne_cli: "D", titre: "Titre", debut: "2026-11-23 21:20:00", message: "Métro D ne circule pas." };
  assert.equal(identiteAlerte(a), "D|D|Titre|2026-11-23 21:20:00|c4c01b3c");
  assert.equal(identiteAlerte({ ...a, message: "" }), "D|D|Titre|2026-11-23 21:20:00|811c9dc5");
});

test("une alerte sans précision d'heure garde la période publiée", () => {
  const { fenetres, restreint } = lireCalendrier({ titre: "Travaux", message: "La ligne ne circule pas.", debut: "2026-11-23 04:30:00", fin: "2026-11-24 01:30:00" });
  assert.equal(restreint, false);
  assert.deepEqual(fenetres, [{ debut: "2026-11-23 04:30:00", fin: "2026-11-24 01:30:00" }]);
});

test("des jours cités comme ceux où la ligne circule normalement sont retirés de la coupure", () => {
  // Alerte du métro D publiée le 30 novembre 2026 : les 7 et 8 décembre ne sont pas les seuls jours coupés.
  const { fenetres, contradiction } = lireCalendrier({
    titre: "Travaux modernisation ligne D - Du 30/11 au 15/12",
    message: "En raison de travaux de modernisation, du 30 novembre au 15 décembre, les lundis et mardis à partir de 21h20 environ, la ligne D circule uniquement de Gare de Vaise à Vieux-Lyon Cathédrale Saint-Jean. Derniers départs complets de la ligne : De Gare de Vénissieux vers Gare de Vaise : 21h20 De Gare de Vaise vers Gare de Vénissieux : 21h32Plus d'information en cliquant ici. Les 7 et 8 décembre, à l'occasion de la Fête des Lumières, la ligne circule normalement.",
    debut: "2026-11-30 21:20:00",
    fin: "2026-12-16 01:30:00",
  });
  assert.equal(contradiction, false);
  assert.deepEqual(fenetres, [
    { debut: "2026-11-30 21:20:00", fin: "2026-12-01 01:30:00" },
    { debut: "2026-12-01 21:20:00", fin: "2026-12-02 01:30:00" },
    { debut: "2026-12-14 21:20:00", fin: "2026-12-15 01:30:00" },
    { debut: "2026-12-15 21:20:00", fin: "2026-12-16 01:30:00" },
  ]);
});

test("les exceptions au calendrier d'une coupure, sous toutes leurs tournures", () => {
  const jours = (message, debut, fin) => lireCalendrier({ titre: "Travaux", message, debut, fin }).fenetres.map((w) => w.debut.slice(0, 10));
  // Travaux du soir : lundis 30 novembre, 7 et 14 décembre, mardis 1er, 8 et 15 décembre.
  const soirs = (exception) => jours(`Du 30 novembre au 15 décembre, les lundis et mardis à partir de 21h20, la ligne D circule uniquement de Gare de Vaise à Vieux-Lyon. ${exception}`, "2026-11-30 21:20:00", "2026-12-16 01:30:00");
  const tousLesSoirs = ["2026-11-30", "2026-12-01", "2026-12-07", "2026-12-08", "2026-12-14", "2026-12-15"];
  for (const exception of [
    "Les 7 et 8 décembre, la ligne circule normalement.",
    "Le lundi 7 et le mardi 8 décembre, la ligne fonctionne normalement.",
    "Les 7 et 8 décembre : circulation normale.",
    "Pas de travaux les 7 et 8 décembre.",
    "Sauf les 7 et 8 décembre.",
    "À l'exception des 7 et 8 décembre.",
    "Du 7 au 8 décembre, la ligne circule normalement.",
  ]) assert.deepEqual(soirs(exception), ["2026-11-30", "2026-12-01", "2026-12-14", "2026-12-15"], exception);
  assert.deepEqual(soirs("Les mardis, la ligne circule normalement."), ["2026-11-30", "2026-12-07", "2026-12-14"]);
  // Dans le doute, la coupure reste : service normal à certaines heures, ou exceptions qui ne
  // laisseraient aucun soir coupé.
  for (const rien of [
    "Du 30 novembre au 15 décembre, la ligne circule normalement en journée.",
    "Les 7 et 8 décembre, la ligne circule normalement jusqu'à 23h.",
    "En semaine, la ligne circule normalement.",
  ]) assert.deepEqual(soirs(rien), tousLesSoirs, rien);

  // Une coupure du 1er au 10 décembre (samedi 5, dimanche 6).
  const semaine = (message) => jours(message, "2026-12-01 05:00:00", "2026-12-11 01:00:00");
  for (const coupe of [
    "Le 2 décembre, des travaux empêchent la ligne de circuler normalement.",
    "Le 2 décembre, la station Bellecour est fermée, le reste de la ligne circule normalement.",
    "La ligne circule normalement, sauf le 2 décembre.",
  ]) assert.deepEqual(semaine(coupe), ["2026-12-02"], coupe);
  for (const weekEnd of [
    "La ligne ne circule pas, sauf le week-end.",
    "La ligne ne circule pas. Le week-end, la ligne circule normalement.",
    "La ligne ne circule pas. Les samedis et dimanches, la ligne circule normalement.",
  ]) assert.deepEqual(semaine(weekEnd), ["2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04", "2026-12-07", "2026-12-08", "2026-12-09", "2026-12-10"], weekEnd);
  assert.deepEqual(jours("La ligne ne circule pas. Le 5 décembre, reprise du trafic.", "2026-12-01 05:00:00", "2026-12-06 01:00:00"), ["2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04"]);
  const { restreint } = lireCalendrier({ titre: "Travaux", message: "Le 2 décembre, la ligne circule normalement.", debut: "2026-12-02 05:00:00", fin: "2026-12-03 01:00:00" });
  assert.equal(restreint, false);
});

test("plusieurs plages d'heures dans la même journée, comme un jour de grève", () => {
  const plages = (message, fin = "2026-12-26 22:00:00") => lireCalendrier({ titre: "Mouvement social 26/12", message, debut: "2026-12-26 04:30:00", fin })
    .fenetres.map((w) => `${w.debut.slice(11, 16)}-${w.fin.slice(11, 16)}`);
  // Alerte du métro A publiée le 26 décembre 2026.
  assert.deepEqual(plages("La ligne A ne circule pas jusqu'à 6h du matin, puis de 12h à 14h, puis de 20h à 22h. Mouvement social"), ["04:30-06:00", "12:00-14:00", "20:00-22:00"]);
  assert.deepEqual(plages("La ligne B ne circule pas jusqu'à 6h, puis de 11h10 à 22h."), ["04:30-06:00", "11:10-22:00"]);
  assert.deepEqual(plages("La ligne ne circule pas à partir de 21h et jusqu’à 23h.", "2026-12-27 01:30:00"), ["21:00-23:00"]);
  assert.deepEqual(plages("La ligne ne circule pas de 21h jusqu'à 1h.", "2026-12-27 01:30:00"), ["21:00-01:00"]);
  // « Environ » : la fin publiée reste, et le titre qui répète le texte ne double rien.
  assert.deepEqual(plages("Ne circule pas jusqu'à 12h environ. Le métro est interrompu jusqu'à 12h environ.", "2026-12-26 13:00:00"), ["04:30-13:00"]);
});

test("« ne circule pas entre X et Y » coupe le tronçon entre ces deux arrêts, pas toute la ligne", () => {
  const seule = (ligne, mode, message) => publier(analyser([{ ligne_com: ligne, ligne_cli: ligne, mode, titre: "Incident", message, debut: "2026-11-22 10:00:00", fin: "2026-11-22 23:00:00", typeseverite: "SIGNIFICANT_DELAYS" }], reseau, MAINTENANT), "x").coupures;

  const [b] = seule("B", "Métro", "Le métro B ne circule pas entre Saxe-Gambetta et Stade de Gerland en raison d'un incident. Des bus relais sont mis en place.");
  assert.ok(b.effets.every((e) => e.effet === "interruption" && !e.toute));
  assert.deepEqual([...new Set(noms(b))].sort(), ["Debourg", "Jean Macé", "Place Jean Jaurès"]);
  assert.deepEqual([...new Set(b.bornes.map((x) => x.nom))].sort(), ["Saxe - Gambetta", "Stade de Gerland Le LOU"]);
  assert.equal(b.traits.length, 1);
  assert.ok(b.traits[0].deuxSens);

  // Deux stations voisines : rien n'est fermé, seul le tronçon entre elles ne roule pas.
  const [d] = seule("D", "Métro", "La ligne D est interrompue entre Bellecour et Guillotière Gabriel Péri.");
  assert.equal(d.arrets.length, 0);
  assert.equal(d.traits.length, 1);
  assert.deepEqual([...new Set(d.bornes.map((x) => x.nom))].sort(), ["Bellecour", "Guillotière Gabriel Péri"]);

  // Depuis un terminus : la ligne ne va plus jusque-là, le terminus est fermé lui aussi.
  const [t3] = seule("T3", "Tram", "La ligne T3 ne circulera pas de Gare Part-Dieu Villette à Vaulx-en-Velin La Soie, de 21h à 23h.");
  assert.deepEqual(t3.fenetres, [{ debut: "2026-11-22 21:00:00", fin: "2026-11-22 23:00:00" }]);
  assert.ok(t3.effets.every((e) => e.effet === "limitation"));
  assert.ok(noms(t3).includes("Gare Part-Dieu Villette"));
  assert.ok(!noms(t3).includes("Vaulx-en-Velin La Soie"));
  assert.deepEqual([...new Set(t3.bornes.map((x) => x.nom))], ["Vaulx-en-Velin La Soie"]);

  // Entre ses deux terminus : toute la ligne.
  const [c] = seule("C", "Métro", "La ligne C ne circule pas entre Hôtel de Ville et Cuire.");
  assert.ok(c.effets.every((e) => e.toute));

  // Des heures ou des dates à la place des arrêts : toute la ligne, comme avant.
  for (const message of [
    "La ligne C ne circule pas entre 20h et 22h.",
    "La ligne C ne circule pas de 12h à 14h, puis de 17h30 à 22h.",
    "La ligne C ne circulera pas entre le 3 et le 5 janvier.",
    "La ligne C ne circule pas du lundi au vendredi.",
  ]) assert.deepEqual(lireTexte(message).effets, [{ type: "ligne" }], message);
  // Un arrêt dont le nom commence par un chiffre reste un arrêt.
  assert.deepEqual(lireTexte("La ligne 67 ne circule pas entre 8 Mai 1945 et Meyzieu Z.i., dans les deux sens.").effets, [{ type: "coupe", de: "8 Mai 1945", a: "Meyzieu Z.i.", direction: null }]);
  assert.deepEqual(lireTexte("Le tram T1 ne circule pas entre Quai Claude Bernard et Gare Part-Dieu V.Merle jusqu'à 18h.").effets, [{ type: "coupe", de: "Quai Claude Bernard", a: "Gare Part-Dieu V.Merle", direction: null }]);
});

test("deux publications qui ne diffèrent que par l'heure ont le même contenu", () => {
  assert.ok(memeContenu(publie, { ...publie, genere: "2026-11-22T11:00:00.000Z" }));
  assert.ok(!memeContenu(publie, { ...publie, coupures: publie.coupures.slice(1) }));
});
