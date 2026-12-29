# CLAUDE.md — Règles de développement AlerteTCL

Ce fichier s'applique à toutes les modifications du projet, par tout agent ou développeur.

---

## Architecture cible

### Backend partagé — Kotlin Multiplatform (KMP)

Toute la logique métier **doit vivre dans `:shared`** (module KMP) et être partagée entre iOS et Android :

- Services réseau, parsing, modèles de données, ViewModels
- Aucun code métier dupliqué entre `AlerteTCL/` et `androidApp/`
- Le module `:shared` expose les APIs via `Shared.framework` (iOS) et directement via dépendance Gradle (Android)
- Migration iOS documentée dans `KMP_MIGRATION.md` ; le framework est lié et consommé par iOS

### Frontend natif

- **iOS** : SwiftUI + UIKit là où nécessaire (ex. `MKMapView` pour performance). Aucun cross-platform framework.
- **Android** : Jetpack Compose exclusivement. Aucun cross-platform framework.
- Les vues sont spécifiques à chaque plateforme — seule la logique est partagée.

---

## Règles de code — non négociables

### DRY et factorisation

- Zéro duplication. Toute logique apparaissant 2 fois doit être extraite.
- Extraire uniquement à la 2e occurrence — pas d'abstraction prématurée.
- Zéro code mort : aucune méthode, propriété, import ou variable inutilisée.
- Chaque fichier a une responsabilité unique et claire.
- La structure doit rester cohérente avec l'architecture existante.

### Qualité

- Zéro dette technique introduite intentionnellement.
- Zéro `force_cast` (`as!`), zéro `force_try` (`try!`) sauf cas documenté.
- Les `@Published` sur un `ObservableObject` impliquent `@MainActor` — toujours déclarer la classe `@MainActor`.
- Les mutations d'état passent par des méthodes — pas d'accès direct à des `var` depuis l'extérieur de leur type owner.

### Secrets

Le dépôt est public : ni mot de passe, ni clé, même un instant. Les identifiants de Grand Lyon ne vivent que dans les secrets du relais
Cloudflare. L'historique a été réécrit le 29 décembre 2026 : ne jamais fusionner ni renvoyer une copie d'avant cette date. `.githooks/pre-push` refuse les deux (`git config core.hooksPath .githooks`, une fois par clone), et les
vérifications automatiques relisent tout le code avec lui.

---

## Procédure obligatoire après chaque tâche

### 1. Build iOS

```bash
xcodebuild \
  -project AlerteTCL.xcodeproj \
  -scheme AlerteTCL \
  -destination "generic/platform=iOS Simulator" \
  -configuration Debug build \
  2>&1 | grep -E "error:|BUILD (SUCCEEDED|FAILED)" | grep -v "framework" | head -30
```

Résultat attendu : `** BUILD SUCCEEDED **`

### 2. Build Android

```bash
export JAVA_HOME=~/jdks/jdk-17.0.12.jdk/Contents/Home
export ANDROID_HOME=~/Library/Android/sdk
export PATH=$JAVA_HOME/bin:$PATH

./gradlew :androidApp:assembleDebug 2>&1 | tail -5
```

Résultat attendu : `BUILD SUCCESSFUL`

### 3. Vérification post-tâche

Avant de déclarer une tâche terminée, confirmer :

- [ ] Build iOS réussi
- [ ] Build Android réussi
- [ ] Aucune régression introduite (grep sur symboles modifiés)
- [ ] Aucune duplication créée
- [ ] Aucun code mort laissé

**Une tâche n'est pas terminée si l'un de ces points échoue.**

---

## Données GeoServer Grand Lyon — points d'attention

### Pagination du endpoint `/bus-lines`

Le endpoint GeoServer `/bus-lines` retourne **1727 features** mais avec une limite par défaut de 1000.
Toujours paginer via `startIndex` jusqu'à avoir récupéré `numberMatched` features : `wholeLayer` (module partagé) lit ainsi toutes
les couches de Grand Lyon (tracés, arrêts, qui approchent des 10 000 demandés d'un coup, stationnement, chantiers).
Sans pagination, les lignes 15, 52, 89, C5, C7, C12, S4A (et d'autres) sont silencieusement absentes.
Ces couches ne sont pas compressées (les chantiers pèsent 1,6 Mo) : ne jamais limiter à quelques secondes le temps total d'une
demande, un réseau lent n'en viendrait pas à bout. `wholeLayer` n'abandonne que si le serveur se tait, ou au bout d'une minute.

### Tracés et arrêts gardés sur le téléphone

Les tracés des lignes (22 Mo chez Grand Lyon) et les arrêts ne changent presque jamais : `KeptList` (module partagé, testé)
les garde sur le téléphone, et la carte s'ouvre avec eux sans rien demander. Au bout de deux jours, une copie neuve se
prépare en arrière-plan pour l'ouverture suivante. Le tout premier chargement se retente jusqu'à ce que le réseau réponde. Une
ligne est un `NetworkLine`, avec tous ses tracés ; un tracé est un `LinePath` : ses points sont rangés en nombres entiers, sans
ceux qui ne changent rien à moins d'un mètre. Ne pas les ranger autrement : un objet par point prenait des dizaines de Mo.

### Codes SIRI opérationnels (mapping dynamique)

Grand Lyon envoie dans le flux SIRI des codes internes (`code_ligne`) au lieu des noms commerciaux affichés aux voyageurs.
Le mapping est chargé dynamiquement depuis `/line-mapping` (proxy), construit à partir de l'attribut `code_ligne` des datasets GeoServer.

Les véhicules l'attendaient à chaque lancement : un dixième de seconde d'ordinaire, sept quand le relais n'en a pas de copie et relit les
22 Mo de tracés (mesuré le 27 décembre 2026). `LineMappingService` (module partagé, le même pour iOS et Android) le garde donc sur le
téléphone, comme les terminus des bus (`/bus-termini`) que la fiche d'un arrêt attend : `KeptTable`, testé, redemandé au bout de deux
jours, et une réponse incomplète ne fait oublier aucun code déjà connu.

Le Navigône N1 a deux autres noms chez Grand Lyon : « 7601 » dans le flux SIRI et les passages, « NAVI1 » dans les arrêts
(`TransitStop.withPublicNames`, à la lecture).

Note : SYTRAL n'implémente pas LinesDiscovery. Les seuls services SIRI disponibles sont :
- VehicleMonitoring (positions temps réel)
- EstimatedTimetables (horaires estimés)
- SituationExchange (alertes)

La topologie du réseau (noms de lignes, correspondances) est disponible dans les fichiers GTFS/NeTEx.

### Arrêt et cap d'un véhicule

Les positions viennent de deux systèmes, et rien dans le flux ne l'annonce (mesuré le 27 décembre 2026 sur 23 minutes de tout le
réseau, 12 715 positions). Le premier porte les trams, les trambus et onze bus sur douze : il dit le cap (`Bearing`, écrit même quand
il vaut 0) et le dernier arrêt atteint. Le second porte le Navigône et une quinzaine de lignes (86, 106, 140, 151, 153, 165, 211, 213,
216, 217, 218, 220, 247, C202, C204) : il ne dit pas de cap, et son arrêt est le prochain, sauf au départ, où il donne le premier tant
que le véhicule n'en est pas parti. C'est donc l'absence de cap qui dit lequel des deux on lit (`StopFinder.stop`,
`StopInfo.isAhead`) ; `StopApproach` compte les arrêts en conséquence, et `Headings` donne un cap à ces véhicules d'après leur
déplacement, ou leur prochain arrêt tant qu'on ne les a pas vus bouger. Le tout est dans le module partagé, testé (`LivePositionsTest`,
`HeadingsTest`, `StopApproachTest`).

Dans l'application, un cap de 0 est un cap inconnu : le véhicule n'a ni flèche, ni 3D quand on le suit. Or TCL écrit 0 le plein nord, vers
où va un véhicule sur soixante. Tout cap connu, lu ou calculé, passe donc par `Headings.known`, qui l'écrit 360.

TCL cite ses arrêts et ses terminus par leur identifiant. Leurs noms se lisent dans la liste que le téléphone garde (`StopFinder`,
« Tracés et arrêts gardés sur le téléphone »), jamais dans une liste livrée avec l'application : quand TCL refait un arrêt, ses quais
changent d'identifiant, et une liste de trois mois ne nommait plus le terminus d'une course sur vingt.

### Numérotation des alertes trafic

Le champ `n` du flux `/alerts` n'est pas un identifiant : c'est le rang de l'alerte dans la réponse
(1, 2, 3…, renuméroté à chaque génération). S'en servir comme identifiant faisait repartir les
notifications tous les jours, puisque la disparition d'une alerte en tête décale toutes les autres.
L'identité vient de `AlertIdentity` (module partagé) : ligne, titre, début et empreinte du message.
Les entrées que TCL publie en double pour une même perturbation (une par objet concerné) sont
fusionnées à la lecture. Tout changement de cette règle doit s'accompagner d'une nouvelle base
silencieuse (`notifBaselineDone.v…` côté iOS, `baseline_done_v…` côté Android), sinon toutes les
alertes en cours repartent d'un coup en notification.

### Relais Cloudflare et charge sur Grand Lyon

Le relais (`cloudflare-worker/`) tourne sur une adresse `*.workers.dev`, où `caches.default` n'a aucun
effet : sans cache réel, chaque appel des applications partait jusqu'à data.grandlyon.com, qui s'en est
plaint en octobre 2026. Les routes temps réel (`/vehicles`, `/passages`, `/alerts`, `/parc-relais-tr`,
`/velov`, `/equipements`) passent donc par l'objet durable `LiveCache` (`liveRoute` dans `worker.js`) : au plus une
requête amont par TTL et par clé, quel que soit le nombre d'utilisateurs. Toute nouvelle route qui
interroge Grand Lyon souvent doit passer par `liveRoute`. Les routes presque fixes (tracés, arrêts, `/line-mapping`) restent sur
`caches.default`, qui leur répond bien de mémoire : un dixième de seconde, sauf la première demande d'un centre Cloudflare (mesuré le
27 décembre 2026). Mesurer avant de dire qu'une route coûte à Grand Lyon. `/vehicles` ne suit pas un TTL fixe : la copie
expire juste avant la vague suivante attendue chez Grand Lyon (`vehiclesFreshness`, calée sur le dernier
appel qui a ramené des positions nouvelles, pas sur l'heure des positions, trompeuse) et l'en-tête `X-Refresh-In` dit aux applications quand redemander (`LivePolling`,
module partagé, 15 s si l'en-tête manque). Mise en ligne manuelle : `bash cloudflare-worker/deploy.sh`,
qui vérifie aussi que le cache répond.

### Rhônexpress (ligne RX)

Présent dans le flux SIRI (véhicules actifs), absent de `/bus-lines`. Grand Lyon lui donne une couche à part, mais elle ne porte plus
que ses stations, reliées par des droites de plusieurs kilomètres : la carte traversait la ville d'un trait. Son tracé vient donc
toujours de la copie que l'application apporte (`tcl_transit_lines.json`, la même sur les deux plateformes, `EmbeddedLinesTest`) : ne
pas la refaire à partir de la couche actuelle.

### Où est mon bus et suivi d'un bus

`StopBoard` (module partagé) donne à chaque passage un seul état (`PassagePhase` : théorique, direct,
à l'approche ; pas d'« à l'arrêt », la position ayant toujours au moins 45 s de retard) lu par
la fiche d'arrêt, la grille horaire et la carte ; aucune vue, iOS comme Android, ne recalcule un délai de son côté ni n'affiche le `delaipassage` texte de TCL. Un
véhicule n'est montré que rattaché à un passage annoncé, jamais avec un chiffre à lui (demande de Solal
du 30 septembre 2026). Règles dans `DESIGN.md` (« Prochains passages d'un arrêt »).
La fiche d'un arrêt attend des dizaines de réponses, dans n'importe quel ordre : `StopSheetAnswers` (module partagé, testé) les reçoit
et dit quoi montrer. Ne pas refaire ce tri dans une vue : sur Android, chaque quai qui répondait interrompait la lecture des fiches
horaires, et la fiche écrivait « aucun passage » avant de les avoir lues.
TCL annonce les arrivées comme des départs : une course qui finit à l'arrêt n'y est pas montrée (`LineTimetable.leavesFor`), et à un quai
qui sert les deux sens, c'est la fiche horaire qui dit celui d'une course plus courte que sa ligne (`goingTo`). Un nom d'arrêt ne suffit
pas à le savoir : des boucles repartent de là où elles finissent.
`StopApproach` (module partagé) croise les positions SIRI (un arrêt, voir « Arrêt et cap d'un véhicule » ; heure
prévue ; retard) avec la fiche horaire du sens pour donner, à un arrêt, le nombre d'arrêts restants et une arrivée estimée
(horaire prévu de la course corrigé du retard). L'âge de la position reste affiché. La course elle-même se reconnaît dans
`VehicleRun`, pour lui comme pour le trajet que montre la fiche d'un véhicule (`VehicleJourney`, testé, `DESIGN.md`, « Fiche d'un
véhicule ») : son prochain arrêt, les suivants et leurs heures, celles que donnerait la fiche de chaque arrêt. Les lignes dessinées dans ces
fiches et dans les horaires prennent leurs places et leurs mesures dans `VehicleTracks.kt` (`JourneyTrack`, `ApproachTrack`, `TrackStop`,
testés) : les vues ne font que les peindre (`LineTrack.swift`, `LineTrack.kt`). Le suivi d'un bus en arrière-plan (activité en direct,
notification) a été retiré à la demande de Solal le 16 septembre 2026 : ne pas le réintroduire.

### Stations Vélo'v

Route `/velov` du proxy : `jcd_jcdecaux.jcdvelov/all.json` (données publiques, sans identifiant) allégé
aux champs affichés, cache 60 s. Modèle `VelovStation`, service `VelovService`. Les Vélo'v ont leur onglet,
le deuxième (refonte du 1er décembre 2026 : `VelovMapView` sur iOS, `ui/velov/VelovScreen.kt` sur
Android, route `velov`) ; la carte Transport ne montre que le réseau TCL (décision du 19 septembre 2026, ne
pas les y remettre) et « Autour de moi » ne les montre plus. Les stations restent le type
`ParkingType.VELOV` des vues modèles parkings (`ParkingViewModel` partagé pour Android,
`ParkingViewModel.swift` pour iOS), rafraîchies toutes les minutes, point coloré de loin et carré avec le
nombre dès `MapStyle.ZOOM_STOPS`. En haut de la carte, « Où allez-vous ? » (voir « Trajet Vélo'v ») et les
filtres en capsules (`VelovFilter` : Tous, Classiques, Électriques, Places ; `FavoritesStore.velovFilter`,
`UserDefaults` `parking.velovFilter`). Une station touchée ouvre une fiche compacte posée sur la carte
(`VelovStationCard`, module partagé), « Détails » la fiche complète. Erreur de chargement d'une carte
Android (parkings, Vélo'v) : `MapDataErrorCard` (`ui/map/MapDataError.kt`). Règles dans `DESIGN.md`
(« Vélo'v »).

### Prévision Vélo'v

La prévision d'une station (tous les vélos, classiques, électriques et places dans les 24 h, par pas de
15 min, avec déciles et chance d'en trouver au moins un) se calcule sur l'appareil :
`VelovForecastService` (module partagé) garde sur le téléphone le modèle publié et `VelovForecastModel`
le parcourt (forêts LightGBM aplaties ; test de référence contre le prototype `prevision.js`,
`VelovForecastTest`). Ce qui s'affiche vient aussi du module partagé, par filtre de la carte
(`VelovFilter`) : `VelovForecastSheet` pour la fiche (graphique des 24 h parcouru au doigt, bande des chances, fourchette,
chance, période à risque, « Plus sûr à côté »), `VelovForecastMapPanel` et `VelovForecastMarker` pour la
barre d'heure de la carte (une ligne fine : l'heure, la piste, une croix qui ramène à « Maintenant » ;
fourchette « 3–8 » sur les marqueurs, la même que la fiche ; les 96 échéances sont calculées d'avance en
arrière-plan par `prepareMarkers`, seulement quand la barre a quitté « Maintenant », puis après chaque
relevé et à chaque changement de filtre ; à « Maintenant », rien n'est calculé) ; les vues (`VelovForecastViews.swift`, `ui/velov/VelovForecastViews.kt`)
ne font que dessiner, règles dans `DESIGN.md` (« Prévision Vélo'v »). Aucune prévision n'est montrée si le dernier contrôle du modèle
(`verifie`) a plus de 21 jours (`VelovForecastFreshness`) : mieux vaut rien que du faux. Tout tourne sans
intervention : le relais relève l'état des stations toutes les 5 minutes à partir de sa copie de `/velov`
(objet durable `VelovReadings`, 75 jours gardés, et quatre hivers passés, route `/velov-releves`), sans requête de plus chez Grand
Lyon tant que l'application est utilisée ; chaque lundi, `.github/workflows/velov-prevision.yml` lance
`velov-prevision/build_forecast.py`, qui réapprend sur les huit semaines précédentes (et, à l'approche des fêtes, sur les Noëls
passés : `christmas.py`, sans eux aucun modèle ne passait le contrôle le 28 décembre 2026), contrôle sur la
dernière semaine et ne publie (branche orpheline `velov-prevision`, relayée sous `/velov-prevision/`) qu'un
modèle qui passe les garde-fous et n'est pas moins bon que celui en ligne. Formats, seuils et amorce :
`velov-prevision/README.md`. Ne jamais publier de relevés station par station dans le dépôt.

### Onglet « Autour de moi »

Quatre onglets : Transport, Vélo'v, Autour de moi, Info (route Android `ville`, `CityView` / `CityScreen`).
Accueil = la ville immobile en fond, une simple image (`CitySnapshot` sur iOS ; `CityPicture` sur Android, prise de la carte dès qu'elle
est dessinée) : une carte vivante garderait sa mémoire, et Android la refaisait à chaque retour. L'image se refait quand on revient d'un
autre quartier (`MapOpening.stillShows`, module partagé, testé). Par-dessus, des tuiles de verre (`CityTile`, module partagé : trois
types de stationnement et les chantiers, textes `title`/`subtitle`, et un film de la mascotte, voir « Films de la mascotte »). Puis la
carte choisie
(`ParkingMapView(parkingType:)` / `TravauxMapView` ; `ParkingScreen(type)` / `TravauxScreen`) : iOS la
pousse dans une `NavigationStack` (retour système), Android pose une capsule de retour et un
`BackHandler`. Style verre partagé : `glassSurface` + `MapGlassButton` (iOS, `GlassStyle.swift`),
`Modifier.glass` (Android, `ui/components/Glass.kt`) ; jamais de verre dans du verre. La fiche d'un
parking n'affiche que des données réelles (pas de « type d'usagers » ni de « type d'ouvrage »).
Pastille « Nouveau » de la prévision Vélo'v sur l'onglet Vélo'v : `NewBadges` (module partagé, testé ;
jusqu'au 1er mars 2027, tant que la prévision n'y a pas été vue et qu'une prévision existe), « vue »
retenue par chaque plateforme dès que la barre d'heure de la carte s'affiche. Le modèle de prévision pèse plusieurs Mo : au
lancement, il se met à jour au besoin, dix secondes après la carte, mais n'est pas lu (`VelovForecastService.keepUpToDate`,
`isKept`) ; il l'est quand les stations s'affichent (`warmUp`).

### Fluidité entre onglets

Sur iOS, la `TabView` garde les quatre onglets vivants : un onglet caché ne doit rien faire. La carte
Transport arrête son animation des véhicules (`AnimationClock`, 10 images par seconde) et le direct
quand un autre onglet est affiché (`LiveMapRepresentable(isShown:)`, `LiveMapView.onDisappear`) ; revenir
sur un onglet ou dans l'application ne redemande que ce qui a vieilli : les alertes et les coupures au bout de cinq minutes, ou dès la
minute suivante si le réseau ne les avait pas données (`TrafficNews.isOutdated`, `NetworkCutsService.isOutdated`), les positions quand
le relais en a de nouvelles (`LivePolling.resumeDelayMs`, module partagé, testé). Les cartes de parkings et de
Vélo'v ne relisent leurs données au retour sur l'onglet que si elles ont plus d'une minute
(`ParkingViewModel.isFresh`), et la prévision de la carte Vélo'v n'est calculée que si la barre d'heure a
quitté « Maintenant ». Les tracés du réseau sous la carte Vélo'v sont chargés une fois. Sur Android, la
navigation retire l'écran quitté, et sa carte se refait au retour, là où on l'avait laissée (`rememberMapCamera`). Un onglet y remplace
l'autre en 0,2 s (`TAB_CHANGE`) : la bibliothèque y passe 0,7 s d'ordinaire, et les deux cartes se dessinent l'une sur l'autre pendant ce
temps. Quand l'application passe en arrière-plan, la carte Transport n'anime plus rien, sur les deux plateformes ; sur Android, tout ce qui
se répète (relevés, passages, heure) passe par `WhileShown`, qui s'arrête aussi.

Sur Android, une carte où rien ne bouge ne doit rien redessiner : elle s'est longtemps redessinée sans arrêt. Les véhicules ne lui
sont renvoyés que s'ils ont avancé, ses noms ne se fondent que quand elle bouge (MapLibre les replace à chaque envoi), et le point
bleu ne suit que les changements de cap qui se voient (`SteadyCompass`).
Les badges des arrêts se dessinent un à un, quand la carte les demande (`OnStyleImageMissingListener`) : préparés d'avance, ceux de tout
le réseau occupaient 70 Mo à chaque ouverture de l'onglet, pour les quelques dizaines qu'on voit. Compose retient les vues et les boutons
des derniers écrans quittés, ceux de la carte Transport pendant toute la visite. Une carte se pose donc dans un cadre qu'elle quitte avec
son écran (`ManagedMapView`), et ce que l'écran tient d'elle, il l'oublie en partant (`rememberMapPart`) : sinon tout ce qu'elle avait
chargé restait en mémoire (85 Mo pour une carte sur l'émulateur). Avant de se fermer, elle s'arrête (`rememberManagedMapView`), même si
l'onglet l'avait déjà arrêtée en le quittant : une carte qui n'est prête qu'après se met en marche d'elle-même, et son point bleu fermait
l'application en tournant sur une carte fermée.

Une carte s'ouvre là où l'on est sans passer par la ville (`MapOpening`, module partagé, testé ; `opensOnUser` sur iOS, `openMap` sur
Android) : partir de la ville puis plonger sur nous lui faisait dessiner tout le chemin au moment où le téléphone a le plus à faire. Sur
iOS, toutes les cartes, Transport comprise, ne se déplacent qu'en recevant un `MapMove`. Sur Android, la position demandée pour une carte
ne l'est plus une fois l'écran quitté : la demande la retenait tout entière en mémoire, jusqu'à trente secondes.

Toute réponse du réseau se lit et se convertit dans `safeRequest` et `safeDecode` (module partagé, testé), hors du fil de l'interface. Les
vues modèles partagées tournent sur ce fil, et Ktor y lisait la réponse par petits morceaux, un entre deux images : sur Android, les
chantiers mettaient jusqu'à quarante secondes à se lire quand la carte avait beaucoup à dessiner, et la demande expirait avant.

Sans réseau, tout ce qui se répète se redemande toutes les trois secondes (`PhoneNetwork`, module partagé, testé ;
`NetworkConfiguration.pause` sur iOS) : la demande échoue sur place, ne coûte rien, et l'écran se complète dès la sortie du métro. Une
boucle attend donc toujours sa réponse avant sa pause : redemandée avant, elle n'aboutirait jamais sur un réseau lent. Ce qui manque à
l'écran (chantiers, arceaux, alertes, coupures) se redemande de même tant qu'il n'est pas venu, et de moins en moins souvent quand c'est
le serveur qui ne répond pas : `untilAnswered`, sur les deux plateformes, au rythme de `RetryPace` (module partagé, testé).

Dans un tunnel, le téléphone croit souvent encore capter, et les demandes se taisent au lieu d'échouer. Les routes en direct du relais
passent donc par `askRelay` (module partagé, testé ; `NetworkConfiguration.askRelay` pour les demandes propres à iOS) : le relais répondant
toujours, son silence dit que le réseau manque, et l'application aussi. Toute demande prend sa durée avec `within`, qui laisse au serveur
moins de temps pour se taire que pour répondre : c'est à ce silence qu'OkHttp reconnaît une connexion devenue muette. Avec une durée plus
courte que le silence permis, il la gardait, et toutes les demandes suivantes s'y perdaient (reproduit le 27 décembre 2026). Une liste en
direct que le réseau n'a pas donnée garde ses derniers passages, et ne dit jamais que rien n'est annoncé (`LiveDepartures`,
`StopSheetAnswers`).

Les cartes iOS sont des `MKMapView` (réglages communs : `AppMap.swift`), jamais des `Map` de SwiftUI : celles-ci montent une vue
entière par repère et, avec les stations Vélo'v, l'ouverture de l'onglet figeait l'écran deux fois un quart de seconde sur
l'iPhone de Solal (26 décembre 2026). Vélo'v, parkings et chantiers passent par la même vue, `PlacesMap` : des repères
(`MapPlace`) dont l'image, dessinée une fois, vient de `PlaceImages.swift`, et des tracés (`MapShape`), comparés par identifiant
pour ne toucher que ce qui change. L'écran n'observe pas la position et ne publie que ce qu'il montre : chaque changement le fait
repasser sur tous ses repères. Les tracés de toutes les cartes, Transport comprise, passent par `MapShapeLayer` : il les prépare hors du
fil de l'interface, puis les pose tous d'un coup.

Les arceaux (7 500, 5 Mo chez Grand Lyon) et les places de deux-roues se demandent par carrés de deux kilomètres (`MapTiles`, module
partagé, testé), là où la carte s'est arrêtée et seulement s'ils manquent. Ne pas charger une zone par défaut à l'ouverture : la
carte restait vide une dizaine de secondes, le temps de recevoir la ville entière.

Sur iOS, une feuille posée sur la carte Transport ne se redessine pas à chaque position reçue. L'écran de la carte (`LiveMapView`) tient
donc ses modèles sans les suivre (`LiveMapModels`) ; seuls les suivent la carte, ce qui est posé dessus (`LiveMapOverlay`) et, dans une
feuille, la vue qui montre des véhicules (`liveVehicles(from:)`). Quand l'écran les suivait, « Lignes et horaires » refaisait sa
recherche et toutes ses rangées à chaque vague : un sixième de seconde sans une image, sur un iPhone simulé (27 décembre 2026). Ce qui
n'intéresse qu'une feuille (les passages d'un arrêt) vit dans cette feuille. Ce que montrent les feuilles de lignes (« Mes lignes »,
signes de la grille, coupures annoncées, familles de lignes, lignes suivies, alertes converties pour le module partagé) est gardé par
`AlertViewModel` et ne se recalcule que si les données changent, ou à la minute ; les couleurs des lignes sont lues une fois par ligne
(`LineColorHelper`, vidé à chaque nouvelle palette). Sur iOS, ce que trouve le texte tapé dans « Où
allez-vous ? » vit dans `VelovTripSearchResults`, observé par la seule feuille de recherche : la carte
Vélo'v et ses stations ne se redessinent pas à chaque lettre.

Sur iOS, Kotlin fait le ménage de sa mémoire toutes les quelques secondes, et l'application attend qu'il ait parcouru tout ce que le
module partagé garde : des milliers d'arrêts, de lignes ou de stations tiennent donc en peu d'objets, sans champ que rien n'affiche,
et ce qui se répète n'est gardé qu'une fois (`StopMergingEngine`, `KeptList`, `LinePath`). Les heures d'une fiche horaire tiennent
en un seul tableau (`TimetableTrips`) : un grand arrêt en garde près d'un demi-million, et avec un objet par heure sa fiche figeait
l'écran en s'ouvrant. De même pour les arbres de la prévision Vélo'v (`FlatForest`) et ses marqueurs, gardés en nombres pour les 96
échéances et faits à la demande (`VelovForecastMarkers`). Un calcul du module partagé ne se lance jamais en priorité basse sur iOS : ce ménage attend
que chaque fil s'arrête, et l'interface avec lui. Le reste du ménage se fait sans arrêter l'application (`SharedMemory`) ; ne pas
l'espacer davantage : à une minute, la mémoire occupée montait d'une cinquantaine de Mo sans gain mesurable. L'heure de Lyon se
lit avec `LYON_TIME` : chercher le fuseau à chaque heure affichée faisait relire son fichier à l'iPhone des dizaines de fois par seconde.

### Trajet Vélo'v

« Où allez-vous ? » (onglet Vélo'v) propose la station où prendre un vélo et celle où le rendre, avec la
prévision. Logique partagée et testée (`VelovTripTest`, `VelovPlaceTest`) : `VelovTripDraft` (départ,
arrivée, recherche ; les deux plateformes ne le changent que par ses fonctions), `VelovTripViewModel`
(Kotlin pour Android, `VelovTripViewModel.swift` qui garde un `VelovTripDraft` pour iOS),
`VelovTripPlanner` (stations ouvertes à moins de 600 m, la plus proche où la chance est au moins
« probable » à l'heure où l'on y arrive, sinon la meilleure ; trois vélos ou places sans prévision ;
chaque bout est un `VelovTripEnd` : phrase de bilan, raison des stations écartées, toutes les stations,
la retenue d'abord), `VelovTripTexts` (dont `symbol(zone, filter)`, le pictogramme des marqueurs),
`VelovDistances`. Adresses : `PlaceSearchService`, géocodage public de l'IGN (Géoplateforme,
`data.geopf.fr`) ; seul le texte tapé part, jamais la position ni rien d'autre sur la personne. On planifie
un trajet (demande de Solal du 1er décembre 2026) : l'heure de départ se règle avec la barre d'heure
(n'importe quel quart d'heure des 24 h), puis deux vues, « Départ » et « Arrivée » (`VelovTripZone`), qui
cadrent chacune la carte sur la zone avec toutes ses stations et leur état à l'heure où l'on y sera. Pas
de « Y aller à pied » ni de feuille « Autres stations ». Aucun itinéraire à vélo dessiné : marche en
pointillés, trait droit entre les stations retenues. Vues : `VelovTripViews.swift`,
`ui/velov/VelovTripViews.kt` et `VelovMapLayers.kt`. Règles dans `DESIGN.md` (« Trajet Vélo'v »).

### Dessins des véhicules

Un dessin en 3D par modèle de véhicule lyonnais, le même dans toute l'interface : `VehicleModel` (module partagé,
`VehicleModelTest`) donne celui d'un véhicule suivi en direct d'après son numéro de parc (séries des trambus 49xx, des
trolleybus et des bus articulés, à compléter quand TCL reçoit une nouvelle série ; sinon un bus) et celui d'une ligne d'après
l'index des fiches horaires ; `VehicleDrawing` porte l'échelle commune et les places. `VehicleType.TROLLEY`, reçu pour les
lignes TB, désigne le trambus : les vrais trolleybus (C1, C2, C13, C14, C18) arrivent en `BUS`. Vues : `VehicleIllustration`
et `VehicleProfile` sur les deux plateformes, règles dans `DESIGN.md` (« Dessins des véhicules »). Sur la page d'une ligne
perturbée, le véhicule a l'air embêté (`isWorried`). Les images et les modèles sont exportés d'un atelier 3D qui n'est pas
dans ce dépôt : ne pas les retoucher à la main.

### Véhicules en 3D

Le moteur est écrit dans le module partagé (`vehicle3d/`, testé), sans bibliothèque : `Model3D` lit un modèle
(`modeles3d/<clé>.l3d`), une `Frame` porte les réglages d'une image, et `VehicleShader` donne aux deux plateformes le même
programme de dessin, écrit une fois pour OpenGL ES 3 et Metal ; `VehicleRenderer` (Metal sur iOS, OpenGL ES sur Android) ne
fait que peindre. Les paupières ont leur propre programme, le seul qui renonce à peindre certains points (`DrawState.isCut`,
`VehicleShaderTest`). Ne jamais remettre de `discard` dans celui du véhicule : la carte graphique calculait alors aussi tout ce qui
est caché, une image coûtait six fois plus, et la fiche ne tenait que 40 images par seconde sur l'iPhone de Solal (27 décembre
2026).

Il ne tourne en direct que pour un seul véhicule à la fois, à deux endroits : sa fiche (`LiveVehicle`, vue `LiveVehicleView`) et
la carte quand on le suit (`LiveMiniature`, voir « Véhicule suivi sur la carte »), chacun sur une file à lui (`VehicleStage`). Les
deux sont des `Performer` : il tient leurs gestes et ne rend une image que si elle diffère de la dernière peinte. Passé son salut,
un véhicule se repose et ne fait plus que cligner des yeux. Sur Android, `Pace` (module partagé, testé) mesure ce que prend une image de
la fiche : un téléphone trop lent la peint avec moins de points, et celui qui ne suivrait pas même ainsi garde le dessin.
Partout ailleurs, il peint une image une seule fois (`StillVehicle`, `StillPainter` sur chaque plateforme), que l'interface
déplace ensuite : les véhicules de l'accueil. Ne pas ajouter de 3D en direct :
sur l'iPhone de Solal, elle saccadait l'accueil et la page d'info (26 décembre 2026). Ce qui doit bouger est un film.

### Films de la mascotte

`Film` (module partagé) donne la liste de ces vidéos sur fond transparent : l'accueil, le haut de la page « À propos », les
quatre tuiles d'« Autour de moi », la cloche de « Mes lignes » vide et les trois écrans vides (`NothingFound`, `DataOutage`).
Chacun part d'une image fixe et y revient, avec une version de nuit quand son décor en change (`hasNight`). Le système lit la
vidéo de son côté ; `FilmView` montre l'image fixe tant qu'elle n'est pas prête, hors de l'écran et avec « Réduire les
animations ». Celui de la page « À propos » répond au doigt en reprenant à `answersFrom`. Dans « Autour de moi », un seul bouge
à la fois (`CityTile.next`).
iOS lit la transparence (`AlerteTCL/Films/<clé>.mov`, HEVC avec couche alpha, encodé par Apple). Android ne sait pas : sa
vidéo (`res/raw/film_<clé>.mp4`, H.264) porte l'image en haut et son opacité en bas, que `FilmStage` réunit sur la carte
graphique. Les films sortent du même atelier que les dessins ; `PicturesTest` vérifie que chaque film et chaque dessin a tous
ses fichiers sur les deux plateformes. Règles dans `DESIGN.md` (« Mascotte »).

### Véhicule suivi sur la carte

Sur la carte Transport, seul le véhicule qu'on suit (celui qu'on a touché) se montre en 3D ; tous les autres gardent leur
marqueur à toutes les hauteurs (demande de Solal du 26 décembre 2026). Ne pas remettre tous les véhicules en miniature : les
repeindre pendant que la carte tournait la faisait saccader sur son iPhone (mesuré : jusqu'à 460 images en six secondes).
`LiveMiniature` (module partagé, testé) tient ce qu'il fait et ne rend une image que s'il faut repeindre ; `MiniatureCamera`
(testé) calcule sa vue, sa taille et la place de ses pieds d'après sa place à l'écran ; `MapMiniature` (testé) porte sa taille
selon le zoom, sa netteté et son modèle allégé (`modeles3d/<clé>-carte.l3d`, sorti du même atelier que les autres). Vues :
`MiniatureStage` dans `VehicleAnnotationView` (`MapAnnotations.swift`, le `VehicleLook` d'un véhicule) sur iOS, qui le met à jour
à chaque image du geste (`mapViewDidChangeVisibleRegion`) ; `FollowedVehicle` sur Android, trente fois par seconde au plus, où la
rotation de la carte reste désactivée. Trajets par les rues : `StreetRoutes` (testé), préparés hors de l'interface pour les
seules lignes à l'écran ; `AnimatedVehicle` les suit d'une position reçue à la suivante, jamais plus loin, et un véhicule que TCL
donne soudain dans l'autre sens se retourne en moins d'une seconde (`StreetRide.bearing`). Règles dans `DESIGN.md` (« Sur la
carte »).

### Accueil

Refait le 24 décembre 2026. Un nouveau venu choisit ses lignes et dit s'il donne sa position ; qui avait déjà l'application
voit une seule page après une mise à jour qui change `Intro.REVISION`. Tout ce qui s'écrit est dans `Intro` (`IntroStep`),
tout ce qui avance dans `IntroProgress` et `WelcomeCast`, tout ce qui bouge dans `WelcomeStage`, `WelcomeMove`,
`WelcomePicture` et `IconBackdrop` (module partagé, testés) ; les vues (`IntroView.swift`, `IntroScene.swift`,
`IntroPictures.swift`, `IntroCard.swift`, `ui/intro/`) ne font que dessiner, règles dans `DESIGN.md` (« Accueil »). Aucune 3D
n'y tourne : le tram de l'icône est un film (`Film.WELCOME`), les autres véhicules ont trois visages peints d'avance
(`WelcomeFace`), et le système déplace ces images (Core Animation sur iOS, des couches sur Android). Chaque plateforme dit à
quelle hauteur sa carte met notre position (`mapCenter`) : le repère (`WelcomePin`) s'y enfonce et la carte s'ouvre là. Un
téléphone qui a déjà répondu à la question de la position ne voit pas cet écran. Pour annoncer une nouvelle version : changer
le texte de `IntroStep.NEWS` et augmenter la révision. Les lignes choisies sont suivies aussitôt (`LineSubscriptions`) ; les
notifications ne sont demandées qu'à ce moment-là et sur la cloche d'une ligne, la position sur son écran et sur le bouton de
recentrage. La carte se charge sous le dernier écran (`onLastStep`), jamais avant : elle ralentirait la scène. Seules la liste des lignes,
qu'une page montre, et la table de leurs codes, que les premiers véhicules attendent, sont demandées dès l'ouverture.

### Page « À propos »

L'onglet Info, refait le 25 décembre 2026 sur une maquette approuvée par Solal. Tout ce qui s'y écrit et s'y ouvre est dans
`About` (module partagé, testé), qui sait que quelques réponses et quelques crédits changent d'un téléphone à l'autre
(`Phone`). Ce qui se dessine y est aussi : `AboutOpening` (la place du tram, un film, `Film.ABOUT`, et du décor de l'icône) et
une classe par affiche, `NetworkPoster`, `CityPoster` et `NightPoster`, dans un cadre commun, `PosterFrame`. Les vues
(`AboutView.swift`, `AboutOpeningView.swift`, `ProjectPosters.swift`, `ui/about/`) ne font que peindre, règles dans
`DESIGN.md` (« Page « À propos » »). Les images et les deux polices des affiches sont dans `apropos/`, à la racine, que les
deux applications embarquent tel quel (`AboutImage`). La photo de Solal (`portrait.webp`) est de Marie Allenou, pour
Rue89Lyon, qui a donné son accord : leur nom reste dans `About.credits`. Une autre photo (plus haute que large, le visage en
haut) demande de changer ce crédit.

Le mouvement d'une affiche est connu d'avance : sur iPhone, `MovingDrawing` le confie en une fois à Core Animation ; sur
Android, l'instant n'est lu qu'au moment de dessiner. Ne pas revenir à une vue recalculée à chaque image : la page défilait
par à-coups tant qu'une affiche s'animait (30 à 50 images par seconde au lieu de 60 ; retour de Solal du 26 décembre 2026).

### Fiches horaires théoriques (GTFS)

Les horaires d'une journée entière (fiches horaires par ligne, sens et date) ne viennent pas
d'une API Grand Lyon mais du GTFS SYTRAL, découpé chaque nuit par `horaires/build_timetables.py`
(GitHub Actions, `.github/workflows/horaires.yml`) et publié sur la branche orpheline `horaires`.
Le proxy les relaie sous `/horaires/index.json` et `/horaires/lignes/<CLÉ>/<A|R>.json`.
Format et conventions (sens A/R, minutes ≥ 1440 après minuit) : `horaires/README.md`.
Logique partagée : `TimetableService` / `LineTimetable` (KMP), consommés directement par iOS
(framework `Shared` lié par la phase Xcode « Module partagé Kotlin », cf. `KMP_MIGRATION.md`).
L'index n'est demandé qu'une fois, quel que soit le nombre d'écrans qui l'attendent (`SharedRequest`). Celui du lancement précédent reste
sur le téléphone (`KeptIndex`, module partagé, testé) et sert en attendant le réseau : sans lui, une application ouverte dans le métro
ne connaissait plus les lignes suivies, et « Mes lignes » se disait vide. La carte attend celui du réseau (`awaitIndex`, redemandé
jusqu'à ce qu'il réponde) ; un écran qui veut seulement le plus récent prend `fetchIndex`. Le sens d'une carte de la
fiche d'un arrêt est celui de son quai (`directionOf`) : une course qui s'arrête avant le bout de sa ligne ne nomme aucun des deux, et
recevait parfois les horaires de l'autre.
La grille d'un arrêt (`TimetableDay`, testé) se prépare une fois par jour affiché : chaque seconde, seul le rang du prochain départ se
relit, et une rangée ne se redessine que si l'un de ses départs passe.
Les bouts de ligne (`LineTermini`) viennent aussi des fiches : ne pas demander les tracés des trams pour lire leurs noms. Un quai
que sa fiche ne connaît pas s'y retrouve par son nom avec `DirectionMatching.sameName` ; `namesMatch`, plus large, ne sert qu'aux
bouts de ligne : tous les arrêts d'une commune commencent par son nom, et « Champagne Lanessan » montrait les heures de cinq arrêts.

### Lignes du réseau et renumérotations

Aucune liste de lignes embarquée : `LineRegistry` (module partagé) est rempli depuis l'index des
fiches horaires à chaque chargement (régénéré chaque nuit), et sert aux écrans d'alertes comme à la
détection du mode d'une ligne, donc à jour après une renumérotation (la 21 devenue 121 en septembre
2026) sans mise à jour de l'application. La règle sur le nom ne sert que pour une ligne inconnue de l'index.
Les filtres de lignes enregistrés sont purgés des numéros disparus (`MapFilterTexts.keepKnownLines`)
et un bandeau « Tout afficher » apparaît quand les filtres masquent tous les véhicules.

### Coupures du réseau

La carte montre ce qui ne circule pas (ligne arrêtée, tronçon fermé, arrêt non desservi, et quand),
lu dans le texte des alertes TCL. Cette lecture ne tourne pas dans les applications mais sur GitHub
(`.github/workflows/coupures.yml`, toutes les 5 minutes, `coupures/`, tests `node --test
coupures/test/*.test.mjs`), publiée sur la branche orpheline `coupures` et relayée sous `/coupures`
(`liveRoute`, 60 s) : une tournure nouvelle de TCL se corrige sans nouvelle version. Format et règles de
lecture : `coupures/README.md`. Côté applications, `NetworkCutsService` lit le fichier et `NetworkCuts`
(module partagé, testé par `NetworkCutsTest`) décide de tout ce qui s'affiche : dessin de la carte,
marques des arrêts, blocs de la page d'une ligne, page « Coupures annoncées », phrases. `StopBoard` retire
les horaires prévus pendant une coupure (`cutWindows`). La carte ne dessine qu'une coupure en cours, placée et
à des heures connues : la ligne y passe en pointillés à sa couleur (`NetworkCuts.mapCuts` et
`drawnLine`), sans repère (demande de Solal du 26 décembre 2026). Les vues (`NetworkCutViews.swift`,
`LiveMapRepresentable.swift`, `ui/cuts/NetworkCutViews.kt`, `ui/live/NetworkCutsMapLayer.kt`) ne font que
dessiner ; règles dans `DESIGN.md` (« Coupures du réseau »). Pas de tracé de déviation.

### Ascenseurs et escaliers mécaniques

TCL publie en continu ceux qui sont hors service (`tclalerteaccessibilite`, compte Grand Lyon exigé), jamais la liste de tous, et les champs
`ascenseur` / `escalator` des arrêts sont faux pour la moitié du métro : l'application ne dit donc jamais qu'une station a ou n'a pas
d'ascenseur. Le relais les donne sous `/equipements` (`liveRoute`, 5 min) avec les quais de leur station, lus dans `tclstation` : le
`code_lieu` d'une panne est l'`id_station` de ses accès sans son dernier chiffre. Les stations de tram n'y sont pas : elles se retrouvent
par leur nom. `StationNews` (module partagé, testé) décide de tout ce qui s'écrit, dans la fiche d'un arrêt et la page d'une ligne ;
`StationNewsService` le demande. Vues : `StationEquipmentViews.swift` et `ui/lines/StationEquipmentViews.kt`, règles dans `DESIGN.md`
(« Ascenseurs et escaliers mécaniques »).

### Lignes et horaires

Le trafic, les fiches horaires et les coupures annoncées n'ont qu'une entrée, la capsule « Lignes et
horaires » en bas à gauche de la carte Transport (refonte du 1er décembre 2026, plus d'onglets Trafic et
Horaires) : recherche d'une ligne ou d'un arrêt, « Mes lignes » (les lignes suivies avec la cloche, c'est-à-dire
les abonnements `LineSubscriptions` ; l'étoile des favoris ne sert qu'aux filtres), « Coupures annoncées »
et toutes les lignes, puis la page de chaque ligne (état, coupures, alertes, horaires par sens, à venir,
cloche). Sans les alertes de TCL (`TrafficNews` : pas de réseau, ou lues il y a plus d'une heure), aucune ligne ne se dit circuler
normalement : l'état est inconnu et s'écrit ainsi. Une ligne en pointillés touchée sur la carte ouvre la même page, une notification aussi (iOS `NotificationService.touchedLink`, Android
extra `MainActivity.EXTRA_LINE`) : la demande est gardée jusqu'à ce que la carte soit là, et servie une seule fois. Tout ce qui s'écrit vient de `LinesHub` (module partagé, testé par
`LinesHubTest`) et de `NetworkCuts` ; vues : `LinesHubViews.swift` et `LinePageView.swift` sur iOS,
`ui/lines/` sur Android ; règles dans `DESIGN.md` (« Lignes et horaires »).

### Couleurs, textes et règles d'interface

- Toute couleur sémantique vient de `AppColors` (module partagé) : `Color.appAccent`… et les
  extensions de `AppColorTokens.swift` côté iOS, l'objet `Tokens` côté Android. Aucune couleur
  système nommée ni hexadécimale dans une vue. Les lignes utilisent `LineColors` (palette GTFS).
- L'accent Android est fixe (pas de couleur dynamique Material) ; le thème est `AlerteTCLTheme`.
- Abonnements aux notifications : `LineSubscriptions` (règles + JSON), distincts des favoris qui ne
  servent qu'aux filtres. Règle de notification : `AlertNotifications`. Dates des alertes : `AlertDates`. Ces règles ont des tests dans `commonTest`.
- Pas de widgets Android (décision produit du 15 septembre 2026) ; les widgets iOS restent (voir « Widgets iOS »).
- Un véhicule sans nouvelle position depuis `Vehicle.HIDE_AFTER_SECONDS` (90 s, module partagé) quitte
  la carte : filtre à chaque fetch dans les vues modèles et relecture chaque seconde côté carte.
- Grille de zoom partagée `MapStyle.ZOOM_*` (niveaux MapLibre ; iOS convertit via `MapStyle.zoomLevel`) :
  tout seuil de visibilité sur la carte s'y réfère, aucune valeur de zoom en dur dans les vues.
- Ordre de la carte Transport, du bas vers le haut : lignes coupées en pointillés, tracés, arrêts,
  marques des arrêts, véhicules, véhicule touché (`MapMarkerOrder` sur iOS, `addLayerUnder` sur
  Android). Les véhicules ne participent pas aux collisions de MapKit (sinon les arrêts clignotent à
  leur passage). Règle dans `DESIGN.md`.
- Marqueur véhicule : de loin (sous `MapStyle.ZOOM_VEHICLE_BODY`), point à la couleur de la ligne portant le sens
  de marche en blanc (à la couleur du texte de son badge si la ligne est blanche, `LineColors.dotHeadingHex`) ; de près,
  pictogramme du type dans le disque, numéro de ligne en capsule juste dessous ; celui
  qu'on suit, sa miniature en 3D (voir « Véhicule suivi sur la carte ») ; aucun indicateur de délai sur la carte (décision du
  20 septembre 2026, le délai reste dans la fiche) ; état du trafic dans la capsule « Lignes et horaires » (voir plus
  haut). Boutons de carte en deux couleurs seulement (`MapGlassButton(active:)` / `MapCircleFab(active)`), vue
  satellite dans les filtres sur Transport, pas de capsule « LIVE ». Lignes scolaires JD exclues des
  arrêts et des passages (`TransitStop.isDisplayedLine`) ; un arrêt où ne passent qu'elles n'est pas sur la carte.
- Les composants communs sont décrits dans `DESIGN.md` : badge de ligne (`LineBadge`), en-tête de
  feuille (`SheetHeader`), états chargement / vide / erreur, textes des alertes.
- Crédits du fond de carte : les cartes Android masquent le bouton d'attribution de MapLibre (choix de
  Solal du 12 octobre 2026, pour ne pas charger la carte). La licence d'OpenStreetMap exige pourtant de
  les citer : c'est le bas de la page « À propos » qui le fait (`About.credits` : OpenStreetMap avec lien
  vers sa page de copyright, OpenMapTiles via OpenFreeMap, Esri pour la vue satellite ; Plans d'Apple
  sur iOS). Ne pas les retirer, et y ajouter toute nouvelle source de carte.

### Widgets iOS

Six widgets, refaits le 20 septembre 2026 (les trois premiers gardent leurs identifiants WidgetKit, noms d'intents et de paramètres d'avant, et `WidgetStore` relit les anciens enregistrements `widgetStops` / `widgetStopsIndex` : les widgets déjà posés survivent à la mise à jour) : « Prochains passages », « Tableau de départs », « Trafic sur
mes lignes », « Places de parking », « Station Vélo'v », « Travaux autour de moi ». Le dossier
`WidgetCommon/` (dossier synchronisé Xcode, membre de l'app et de l'extension) porte le catalogue
(`WidgetKind`, `WidgetLink` pour les liens `alertetcl://`), le stockage partagé (`WidgetStore`, JSON dans
l'app group), le thème (`WidgetTheme`, jetons `AppColors` publiés par l'app ; `WidgetLinePalette` relit
la palette officielle), les entrées et les vues de chaque widget, la capture de carte des chantiers
(`WorksMapSnapshot`), la lecture des dates du réseau (`FeedDate`) et les exemples (`WidgetSamples`). L'extension `AlerteTCLWidget/` ne lie pas le
module Kotlin : ses services (`Services/`) lisent le relais et le GeoServer, ses réglages et
chronologies sont dans `Widgets/`. Règles d'affichage (21 septembre 2026) : chaque widget est un panneau, pas une fiche. Aucun titre, son
contenu dit ce qu'il montre ; un seul chiffre domine, en très gros ; la couleur vient des badges de
ligne, des bandeaux d'état et des jauges, jamais d'un voile de fond ; les tailles moyennes et grandes
remplissent leur hauteur (rangées étirées, séparateurs `WidgetRule`) plutôt que de laisser du vide ;
un temps d'attente s'écrit toujours avec la couleur du texte, jamais celle d'une ligne (une ligne
claire ne se lit pas), et un `Link` porte `.tint(.primary)` pour ne pas teindre son contenu en bleu ;
une information n'est écrite qu'une fois (pas de nombre repris dans une phrase, pas d'adresse de
station) ; les unités sont les plus courtes qui restent justes (« 702 places », « 3 élec », « 12
chantiers à 1 km », « Tout roule ») ; l'heure des données n'apparaît que si elles datent de plus d'un
quart d'heure ou que le réseau n'a pas répondu (`WidgetStamp`). Les briques communes sont
`WidgetStat` (pictogramme et chiffre), `WidgetChip`, `WidgetSegmentedBar`, `WidgetRule`, `WidgetLabel`
et `WidgetStamp`. Pour juger une mise en page sans poser les widgets : `xcrun simctl launch <simulateur>
com.solal.AlerteTCL -render-widgets` écrit `widgets-clair.png` et `widgets-sombre.png` dans les documents
de l'application (`WidgetBoardRender`, en debug seulement), avec les six widgets dans toutes leurs tailles.
Côté app, `WidgetBridge` publie arrêts, abonnements et couleurs
puis recharge les chronologies ; `WidgetViews.swift` porte la feuille « Ajouter au widget » (multi-sens),
la galerie (onglet Info, aperçus rendus avec les vraies vues) et la liste des arrêts enregistrés. Les
liens des widgets ouvrent la fiche de l'arrêt, du parking, de la station, du chantier, la page d'une ligne, le trafic ou la
galerie (`WidgetLink`, routé par `ContentView`, comme une notification touchée). iOS ne montre qu'une feuille à la fois, et celle d'un
autre onglet reste devant : un lien ferme d'abord ce qui était resté ouvert (`OpenSheets`), et tout écran qui ouvre des feuilles porte
`closesSheets`. La position des widgets exige `NSWidgetWantsLocation`
dans l'Info.plist de l'extension. L'adresse du relais est `ProxyEndpoint.baseURL` (mise à jour par
`deploy.sh`). Quand le direct annonce moins de deux passages (fin de service, nuit), `PassagesService` complète avec les fiches horaires théoriques (`TimetableService` de l'extension, lecture minimale du format 1 sur trois journées de service, quai reconnu par identifiant puis par nom) : le widget affiche alors « demain 05:12 » et « horaires prévus », et se recharge une heure avant le premier passage. La même fiche dit quelles courses annoncées plus courtes que la ligne sont dans le sens du widget (`sameWay`).
