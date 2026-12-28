# Charte d'interface de Lyon Pocket

Ce document fixe ce que les deux applications, iOS et Android, ont en commun à l'écran. Chaque
plateforme l'implémente avec ses composants natifs (SwiftUI d'un côté, Jetpack Compose de l'autre),
mais une seule fois : un composant par usage, réutilisé partout. Les valeurs elles-mêmes (couleurs,
textes, règles d'état) vivent dans le module partagé Kotlin et ne sont jamais recopiées dans une vue.

## Couleurs

Toutes les couleurs sémantiques viennent de `AppColors` (module partagé, `shared/.../design/AppColors.kt`).
Une vue n'emploie jamais une couleur système nommée (`.blue`, `Color.Red`, `0xFF43A047`…). Côté
iOS, les jetons se lisent par `Color.appAccent`, `.appSuccess`, `.appWarning`, `.appError`,
`.appFavorite` et par les extensions `TransportMode.color`,
`AlertSeverity.color`, `TravauxImportance.color`, `Parking.availabilityColor`. Côté Android, par
l'objet `Tokens` (`ui/theme/Tokens.kt`) qui expose les mêmes noms à Compose.

| Jeton | Clair | Sombre | Usage |
|---|---|---|---|
| accent | `#1565C0` | `#0A84FF` | boutons principaux, liens, sélection, icônes actives |
| success | `#2E7D32` | `#66BB6A` | service normal, position récente, parking libre, ouvert |
| successSoft | `#9CC79F` | `#3E6B41` | vert atténué : palier « probable » sur la bande des chances de la prévision Vélo'v |
| warning | `#EF6C00` | `#FFA726` | perturbation, position vieillissante, parking presque plein |
| error | `#D32F2F` | `#EF5350` | perturbation majeure, position obsolète, parking complet, fermé |
| favorite | `#F9A825` | `#FFD54F` | étoile des lignes favorites |
| mapChrome | `#F2F2F7` | `#1C1C1E` | haut des cartes « Autour de moi », sous le titre et les filtres : la carte en sort par un dégradé de transparence posé par les vues |
| iconGreen | `#5FF483` à `#36DA62` | `#11402F` | disque de l'icône de l'application, qui sert de décor à l'accueil |
| iconBlue | `#0089FE` à `#14B4FD` | `#0E3260` | secteur bleu de ce disque |
| openingGreen, openingBlue | `#5CF081` à `#36DA62`, `#0C95FE` | `#0D6B34` à `#0A5429`, `#0B4FA6` | le même décor, en haut de la page « À propos » |
| onOpening | `#04240F` | `#FFFFFF` | texte posé sur ce décor |

L'accent est fixe sur les deux plateformes : Android n'emprunte pas la couleur du fond d'écran
(couleur dynamique Material désactivée) pour que l'interface soit la même que sur iOS.

Les lignes ont leurs couleurs officielles (palette `route_color` du GTFS, via `LineColors`) ; tant
qu'une ligne n'y figure pas, elle est neutre (fond discret, liseré, texte foncé), aucune charte n'est
écrite en dur. Cette palette s'applique partout où une ligne apparaît, filtres compris. Une couleur de ligne ne sert qu'à désigner cette ligne. Les modes
de transport ont une couleur d'iconographie (`AppColors.mode`), réservée aux filtres et aux onglets,
jamais utilisée pour représenter une ligne.

Les tracés des lignes sur la carte prennent la couleur officielle de la ligne, avec une épaisseur par
mode définie une fois (`MapStyle` : métro 4, tramway 3,5, funiculaire 3, bus C 2,5, bus 2), une légère
transparence et, sur Android, un liseré clair qui les détache du fond. Quatre lignes sont blanches chez
TCL (la 113, l'A32…) : leur tracé est gris, et leurs flèches ont la couleur du texte de leur badge
(`LineColors`), sinon elles se perdent dans le plan. Toucher un véhicule isole sa
ligne : seuls ses véhicules et son tracé restent visibles, quels que soient les réglages de tracés, le
bandeau trafic s'efface et un bandeau décrit le véhicule (ligne, direction, fraîcheur de la position,
retard, arrêt) avec deux boutons, « Voir plus » pour sa fiche et « Fermer » pour tout
réafficher (bouton rond en haut à droite). Le véhicule touché, et lui seul, devient sur la carte sa
miniature en 3D (« Dessins des véhicules »). Le même bandeau, sans « Voir plus », sert au filtre lancé depuis la fiche d'un arrêt.
Chaque véhicule est un disque à la couleur de sa ligne portant le pictogramme de son type (bus, tram,
trolley, navigone…), son numéro de ligne dans une capsule juste en dessous, et sa flèche de cap :
rien d'autre que la couleur de la ligne sur un véhicule. Le délai depuis la dernière position ne se
lit que dans la fiche du véhicule. La grille de zoom est partagée (`MapStyle` : points sous 13,5,
arrêts à 14,5, badges de lignes sur les arrêts et véhicules qui suivent les rues à 16), convertie sur
iPhone depuis la largeur visible.

Ce qui bouge passe devant ce qui ne bouge pas. Du dessous vers le dessus : les lignes coupées en
pointillés, les tracés des lignes, les arrêts (ceux du métro devant ceux du tram, devant ceux des bus),
les marques des arrêts touchés par une coupure, les véhicules, et le véhicule touché tout en haut (`MapMarkerOrder` sur iPhone, ordre des couches sur Android). Un véhicule ne masque jamais un
arrêt qu'il croise : l'arrêt reste dessous, visible dès que le véhicule repart. Toucher la carte ouvre
le marqueur du dessus.

Sous un arrêt, de près, ses quatre premières lignes dans l'ordre du réseau, le métro et le tram d'abord, puis « +N ».

Sur la carte Transport, deux boutons ronds seulement, les filtres et la position, et en bas à gauche la
capsule « Lignes et horaires » (voir plus bas). La vue satellite se règle dans les filtres. Les boutons
ronds des cartes (et ceux des cartes de l'onglet « Autour de moi ») n'ont que deux couleurs : l'accent
sur verre au repos, disque d'accent plein avec pictogramme blanc quand le bouton est actif (satellite
affiché, filtres en cours). Il n'y a plus de capsule « LIVE » en bas à gauche : le rafraîchissement est
automatique et silencieux ; seuls restent les messages d'état (flux vide, données figées, sources en
erreur), au-dessus de la capsule. Il n'y a pas de bandeau trafic en haut de la carte.

Un véhicule dont TCL n'a pas retransmis la position depuis 90 s (règle partagée
`Vehicle.HIDE_AFTER_SECONDS`, relue chaque seconde sur la carte) disparaît de la carte ; sa fiche,
si elle est ouverte, garde la dernière position connue et signale qu'elle est obsolète.

Quand les filtres enregistrés (type de véhicule, lignes) ne laissent aucun véhicule sur la carte, un
bandeau « Vos filtres masquent tous les véhicules » avec « Tout afficher » remplace le silence ; les
numéros de lignes qui ont disparu du réseau sont retirés des filtres au chargement.

## Prochains passages d'un arrêt

La fiche d'un arrêt répond à une question : quand passe mon bus, et puis-je y croire ? Chaque passage a
un seul état, calculé dans le module partagé (`StopBoard`, `PassageStatus`, testés) et lu par la fiche
d'arrêt, la grille horaire et la carte : Théorique → Suivi en direct → À l'approche. Une fois le bus
passé, il quitte la fiche et se grise dans la grille.
L'état croise trois sources qui ne se rafraîchissent pas au même rythme : les annonces TCL de l'arrêt,
les positions des véhicules (`StopApproach` : arrêts restants, horaire prévu de la course corrigé du
retard) et la fiche horaire. Pour un véhicule, TCL ne donne qu'un arrêt : le dernier qu'il a atteint ou, pour
le Navigône et une quinzaine de lignes, le prochain (`StopInfo.isAhead`). Sa position a toujours au moins
45 s de retard : les arrêts restants se comptent depuis celui qui suit le dernier atteint, un véhicule dont le
dernier arrêt est celui de l'usager y est déjà passé, et rien n'affirme
où il se trouve à l'instant. Un véhicule n'apparaît que rattaché à un passage annoncé (son arrivée
estimée à moins de 10 min de l'annonce), dont il donne alors l'heure : jamais un chiffre à part qu'on
ne saurait relier à rien. Un véhicule dont l'arrêt est prévu dans plus d'une heure n'est pas
en route et n'est pas compté. Tout se recalcule chaque seconde avec l'heure
courante, jamais à partir du délai texte de TCL. Un bus dont le dernier arrêt atteint précède celui de
l'usager et qui y est attendu dans moins de trois minutes est « À l'approche » partout. Il n'y a pas
d'état « À l'arrêt » : un bus vu à l'arrêt en est le plus souvent déjà reparti (remarque de Solal du
4 octobre 2026). Une
annonce dépassée depuis moins de deux minutes reste « À l'approche » ; un bus à l'approche que TCL
n'annonce plus reste affiché.

En haut, le nom de l'arrêt en grand, sa commune, le pictogramme PMR (ou l'ascenseur hors service) et la croix qui ferme. À partir de
quatre lignes, une rangée de badges les rappelle : toucher le sien mène à sa carte. Puis une carte par ligne, celles qu'on suit d'abord (`StopSheet.lines`).

Sur iOS, c'est une liste du système (`List`, `.insetGrouped`) : une section par ligne, puis celle des équipements et « Ajouter au widget ». Android
reprend la même forme avec ses cartes et ses styles de texte Material. Partout, une rangée (`StopSheetRow`) a son signe à gauche, badge ou
pictogramme, dans une colonne de même largeur : tous les textes de la fiche partent du même bord, et les traits aussi. Deux tailles de texte dans
une rangée, celle du titre et celle du reste ; seul le temps d'attente est un peu plus grand. Les heures sont toujours de la couleur du texte,
jamais en gris (demande de Solal du 28 décembre 2026 : « c'est illisible »).

Un sens, une rangée (`StopPassages.group`) :

- où il va (le bout de la ligne, ou celui de la branche quand toutes les courses de l'arrêt y vont) et, à droite, dans combien de
  temps : un délai (« 4 min »), un mot (« À l'approche ») ou, au-delà d'une heure, l'heure ; jamais une heure passée. Un point vert qui bat
  (à une quinzaine d'images par seconde : il bat tant que la fiche reste ouverte) dit que le véhicule est suivi en direct ; un horaire
  seulement prévu n'a pas de point, et la phrase du dessous l'écrit (« Prévu 14:34 ») ;
- « jusqu'à Debourg » pour une course qui s'arrête avant, « vers St Germain Gare » pour une course de l'autre branche (121) : où
  s'arrête une course se lit toujours en entier. Un bus encore garé au départ de sa course n'est rattaché à aucun passage (il n'est pas
  parti : l'annonce TCL fait foi) ;
- ses heures, dans l'ordre et en une phrase (`PassageTexts.hours`) : « Prévu 23:05, puis 23:20 et 23:35 », « 23:20, puis 23:35, dernier à
  00:12 », « Prévu 00:12, dernier passage, puis demain 05:12 et 05:30 ». Que se passe-t-il si je le rate ? Le dernier départ de la journée est rappelé quand il
  part dans moins de deux heures ; la nuit, la fiche horaire prend le relais ;
- quand le véhicule est reconnu, la voie qui mène à l'arrêt, toujours à la même échelle (`ApproachTrack`, module partagé, testé) : votre
  arrêt est le gros anneau à droite, les quatre d'avant sont plus petits, le véhicule est de profil là où il en est. Derrière lui la voie est
  pâle ; s'il est plus loin que ces quatre arrêts, elle est en pointillés devant lui. Il glisse d'un arrêt au suivant. Dessous,
  « Encore 2 arrêts avant le vôtre » ou « Votre arrêt est le suivant », puis sa ponctualité. L'âge de la position ne s'affiche que
  lorsqu'elle date (plus de 45 s), en gris, et le délai prend alors un « ~ ».

Toucher le haut d'un sens ouvre tous ses horaires, toucher le véhicule cadre la carte sur lui et sur l'arrêt. Une coupure se dit sous le sens
qu'elle touche, ou une seule fois au bas de la carte quand elle les touche tous. Sur iOS, « Ajouter au widget » est la dernière rangée.

Chaque couleur a un seul sens : la palette de la ligne pour son badge et sa voie, le vert pour le
direct, l'orange pour un écart à l'horaire (« À l'heure » n'a pas de couleur).
Les sens d'un arrêt sont connus à toute heure (dessertes des quais et terminus, `LineTermini`).

Les quais d'un arrêt, les bouts de ligne et la fiche horaire de chaque sens répondent chacun de leur côté. `StopSheetAnswers` (module
partagé, testé) reçoit leurs réponses et dit quoi montrer ; les deux plateformes demandent et dessinent. Rien ne s'écrit avant d'être
su, et ce qui est affiché ne s'en va pas :

- la fiche s'ouvre avec la première carte qui a quelque chose à dire : un passage reçu ou, dès qu'un quai a répondu, des horaires
  prévus (la nuit, un quai qui tarde ne les retient pas) ;
- un quai qui répond ne change que ses propres passages, et un quai que le réseau lâche garde les derniers ;
- un sens sans passage dit « Chargement des horaires… » tant que son quai ou sa fiche horaire n'a pas répondu, puis « Aucun passage
  prévu aujourd'hui ni demain. », « Aucun passage annoncé pour l'instant. » si la ligne n'en a pas, ou « Impossible de charger les
  passages. » si le réseau ne l'a pas donnée ;
- un sens qui ne fait qu'arriver à cet arrêt (terminus) n'est pas affiché, ni une course qui y finit au milieu d'autres qui en
  repartent : TCL annonce les arrivées comme les départs, mais personne n'y monte (`leavesFor`). Tant que la fiche horaire n'est pas lue,
  leur destination, au nom de l'arrêt, les laisse deviner : une carte ou un passage peut venir un instant plus tard, jamais s'en aller ;
- quand il n'y a aucun sens à montrer, la fiche dit pourquoi (`StopNotice`) : on ne fait qu'arriver à cet arrêt, aucun passage n'est
  annoncé, ou le réseau manque, avec « Réessayer ».

Dans la grille horaire du jour, le départ suivi porte le même état : un départ ne se grise qu'une fois
le bus passé (le premier passage à venir est rattaché à sa course), à défaut deux minutes après son
heure, et la section « En direct » écrit les passages avec le même gros texte, ceux des courses plus
courtes que la ligne compris : la grille les compte aussi. Le titre dit où l'on va ce jour-là : le bout de
la ligne ou, un jour où aucune course n'y va (le T4 pendant les vacances), là où elles finissent, sans
repère à côté de chaque minute. Titre, heures, minutes et repères de la légende viennent de
`TimetableDay` (module partagé, testé), préparés une fois par jour affiché ; l'heure avance chaque
seconde, mais une rangée ne se redessine que quand l'un de ses départs passe. La grille s'ouvre sur
l'heure du prochain départ, puis reste où on l'a laissée.

La présentation est la même sur iOS (`StopSheet.swift`, `LineBoardCard.swift`, `TimetableViews.swift`) et Android (`StopSheet.kt`,
`LineBoardCard.kt`, `TimetableScreens.kt`). Le suivi d'un bus en arrière-plan (activité en direct) a été essayé puis retiré le
16 septembre 2026.

## Fiche d'un véhicule

Le bandeau d'un véhicule touché sur la carte dit « Dernier arrêt atteint : Génovéfains », ou « Prochain arrêt : Saint-Vincent » quand
c'est lui que TCL donne, et dessous « À l'heure ». Le bandeau se retire tant qu'une fiche d'arrêt est ouverte.

« Voir plus » ouvre sa fiche, qui dit où il va et où il en est (refonte du 27 décembre 2026 : Solal trouvait que le dessin en 3D et le
pictogramme du bus juste en dessous faisaient double emploi). De haut en bas :

- le badge de sa ligne et sa destination en grand, puis « 2 min de retard · position d'il y a 32 s », relue chaque seconde. Le retard et
  l'avance sont en orange. TCL dit en avance un véhicule garé au départ de sa course : il part à l'heure, et c'est ce qui s'écrit
  (`Vehicle.lateness`). Quand il a quitté la carte faute de position récente, une phrase le dit ;
- le véhicule en 3D, posé sur sa ligne (`JourneyTrack`, module partagé, testé) : un trait à sa couleur, d'un bord à l'autre de l'écran,
  pâle derrière lui, plein devant. À gauche l'arrêt qu'il a derrière lui, à droite le prochain, chacun sous son anneau. Quand il en passe un,
  la ligne avance sous lui. Elle commence au départ de sa course et finit à son terminus ;
- « Ensuite » : ses prochains arrêts jusqu'au bout de sa course, et l'heure estimée à chacun, celle que donnerait la fiche de cet arrêt. S'il en
  reste beaucoup, les trois premiers et le terminus se lisent d'emblée, les autres sont repliés (« 12 autres arrêts ») ;
- « Le véhicule » : son modèle, son numéro de parc et ses photos, d'où ils viennent.

Ce trajet vient de `VehicleJourney` (module partagé, testé) : TCL ne donne qu'un arrêt par véhicule, et sa course se reconnaît dans la
fiche horaire (97 véhicules sur 100, mesuré le 27 décembre 2026 sur 12 715 positions de tout le réseau). Pour les autres, la fiche ne montre
que cet arrêt et la ligne s'efface devant le véhicule. Le dernier arrêt atteint n'a jamais d'heure : l'horaire prévu ne dit pas quand le véhicule
y est passé (remarque de Solal du 4 octobre 2026) ; un véhicule qui attend au départ dit « Départ prévu à 10:31 ». Un arrêt ou un
terminus dont on n'a pas le nom ne s'écrit pas. iOS : `VehicleSheet.swift` ; Android : `VehicleSheet.kt`.

## Autour de moi

L'onglet « Autour de moi » (Transport, Vélo'v, Autour de moi, Info : quatre onglets) s'ouvre sur la carte de la ville,
immobile et centrée sur la position, sous un voile qui s'épaissit vers le bas ; par-dessus, des tuiles de verre neutre,
chacune avec le tram de l'icône dans une petite scène (« Mascotte »), une par entrée de `CityTile` (module partagé, dans
l'ordre de l'énumération) : « Parkings voiture », « Arceaux vélos » et « Places deux-roues motorisés », deux par rangée, une
tuile seule sur sa rangée prenant toute la largeur, puis « Travaux » en pleine largeur. Les Vélo'v n'y sont plus : ils ont
leur onglet (refonte du 1er décembre 2026, voir « Vélo'v »). Chaque tuile porte son titre et une ligne descriptive
(`CityTile.title` / `subtitle`).

Une tuile ouvre la carte correspondante (parkings ou chantiers). Sur iOS elle est poussée dans une
`NavigationStack` : bouton de retour système, geste de balayage, titre de la tuile en ligne, barre
transparente. Sur Android, une capsule de verre en haut rappelle la tuile et ramène à l'accueil, et le
geste retour du système fait de même ; elle est posée sur le dégradé de `mapChrome` vers le transparent
(`MapTopBar`, `ui/components/MapTopBar.kt`, le même pour toutes les cartes de l'onglet et pour celle des
Vélo'v).

Tout l'onglet est en verre : tuiles et capsule de retour Android reposent sur `glassSurface` (iOS :
un voile de `appMapChrome` et un liseré `neutralBorder` sur Liquid Glass dès iOS 26, sur un matériau
translucide avant ; le verre seul d'iOS 27 laissait trop passer la carte, et un voile plus léger
laissait le thème sombre à moitié clair sur les cartes claires) ou `Modifier.glass` (Android, fond
translucide et liseré en dégradé). Les boutons ronds des cartes sont, sur iOS 26, le style de bouton en
verre plein du système (`.glassProminent`, teinté `appMapChrome` au repos, de l'accent actif), qui
répond au toucher sans délai ; jamais un effet de verre posé par-dessus un bouton. Sur iOS, le haut de
chaque carte (`MapTopBar` : retour, titre, recherche et filtres des Vélo'v) est posé sur un dégradé de
`appMapChrome` vers le transparent, et le bas, derrière la barre d'onglets, sur le même dégradé à
l'envers (`MapBottomFade`) : la barre d'onglets se lit sur n'importe quel fond et garde la teinte du
haut, en clair comme en sombre. Aucun des deux ne capte de toucher. Jamais de verre dans du verre.
L'accent de l'application est la teinte de toute l'interface
(interrupteurs compris), pas la couleur « primaire » du système. La fiche d'un parking ne montre que ce
que la donnée contient (plus de « type d'usagers » ni de « type d'ouvrage » inventés).

Une nouveauté se signale par une pastille « Nouveau » (`NewBadges.LABEL`). Celle de la prévision Vélo'v
est posée sur l'onglet Vélo'v (`NewBadges.showsVelovForecast`) : tant que la prévision n'y a pas été vue
(chaque plateforme le retient et le note dès que la barre d'heure de la carte s'affiche), qu'une
prévision peut s'y montrer, et jusqu'au 1er mars 2027 à minuit, heure de Lyon.

## Accueil

À la première ouverture, l'accueil fait connaissance en trois écrans au plus, sans jamais couper le mouvement : l'icône
de l'application s'ouvre et son tram en sort, puis on choisit les lignes qu'on prend, puis on dit si l'on donne sa
position. Qui avait déjà l'application voit une seule page (`IntroStep.NEWS`), une fois par mise à jour qui change
`Intro.REVISION`. Les textes et l'ordre viennent d'`Intro`, l'avancement d'`IntroProgress`, le décor et les véhicules
d'`IconBackdrop`, `WelcomeStage` et `WelcomeMove` (module partagé, testés) ; chaque plateforme retient la révision vue
(`intro.seenRevision` dans les préférences iOS, `intro_seen_revision` dans le stockage Android). Vues : `IntroView.swift`,
`IntroScene.swift` et `IntroCard.swift` sur iOS, `ui/intro/` sur Android.

L'accueil va à l'essentiel (demande de Solal du 24 décembre 2026 : aucun détail inutile), et rien ne doit y saccader (demande du
26 décembre) : c'est une vidéo et des images que le système déplace, jamais de la 3D calculée sur le moment.

- **Un seul véhicule à la fois** : le tram de l'icône, puis celui de la dernière ligne choisie, qui arrive en roulant
  pendant que l'autre s'en va ; l'autre attend qu'il soit prêt, pour que la scène ne soit jamais vide. Sa girouette porte le
  numéro et la destination. Quand le même modèle sert la ligne suivante, il reste, sa girouette change et il s'en réjouit ; les
  lignes de tram gardent celui de l'icône, qui n'a pas de girouette.
- **Le décor est l'icône elle-même**, agrandie jusqu'à remplir l'écran : disque `iconGreen`, secteur `iconBlue`, aux
  teintes de nuit quand le téléphone est en sombre. Au départ, l'icône dessinée et la première image du film se superposent : le tram y est
  vu sous le même angle que dans l'icône, encore au repos ; sur Android, l'écran de démarrage, qui montre déjà l'icône, reste
  là jusqu'à ce que la nôtre soit dessinée.
- **Une carte en bas de l'écran** (coins de 34, fond du système) porte un titre en 28 gras, une phrase ou deux en 17, un
  bouton plein à l'accent et au plus un bouton discret. Sa hauteur suit son contenu. Ni points d'avancement, ni
  compteur, ni « Passer » : chaque question a son « plus tard ». Un bouton de verre ramène à l'écran d'avant.
- **Les lignes** sont toutes là, par famille, dans leurs couleurs ; en toucher une la suit aussitôt (`LineSubscriptions`),
  la cercle et la coche. « Choisir plus tard » devient « Continuer » dès qu'une ligne est suivie.
- **Une question du téléphone ne vient qu'après un geste qui l'explique** : les notifications quand on continue avec des
  lignes suivies, ou plus tard avec la cloche d'une ligne ; la position sur « Utiliser ma position ». Cet écran ne paraît
  pas si la personne a déjà répondu.
- **La position a son repère** : quand l'écran la demande, une goutte au bleu de l'icône tombe du ciel à côté du véhicule,
  qui s'en réjouit. C'est le seul objet de l'accueil avec les véhicules, sur ce seul écran.
- **À la fin**, la vraie carte se découvre par un disque qui grandit, comme l'icône au début. Elle s'est chargée dessous
  pendant le dernier écran. Position donnée : le repère bondit jusqu'au milieu de la carte et s'y enfonce, le disque s'ouvre
  à cet endroit, celui où la carte met notre position ; elle s'y est cadrée sans glisser, pour être en place avant lui.
  Sinon, le véhicule s'en va et le disque s'ouvre au même endroit.
- Avec « Réduire les animations », tout est en place d'emblée. Quand le texte est très grand, il défile et les boutons
  restent à l'écran. Sans réseau, la liste des lignes propose de réessayer et « Choisir plus tard » reste offert. Le
  lecteur d'écran ne lit que la carte : la scène est un décor.

## Page « À propos » (onglet Info)

Refaite le 25 décembre 2026 sur une maquette approuvée par Solal. Elle présente l'application, dit qui l'a faite et comment lui
écrire, avec très peu de texte. Dans l'ordre :

1. **Le tram de l'icône**, en grand sur le vert et le bleu de l'icône, puis « Lyon Pocket » et sa promesse. Il est d'abord
   vu comme dans l'icône, encore au repos, puis il se réveille, salue et revient à sa pose. C'est une vidéo (« Mascotte ») : la page
   défile sans à-coups. Quand on le touche, il salue de nouveau.
2. **Qui l'a faite** : une carte avec une petite photo, un nom, deux phrases et quatre réseaux. Jamais de grande photo de lui.
3. **Les questions fréquentes** : une carte, une question par ligne, la réponse s'ouvre dessous. Puis « Écrivez-moi », la seule
   entrée pour écrire. Sur iPhone, la galerie des widgets s'ouvre depuis la réponse à « Comment ajouter un widget ? ».
4. **Ses autres projets** : une grande affiche chacun, à ses couleurs et avec ses vraies images ; la toucher l'ouvre. Elle
   s'anime une seule fois, quand on la voit jusqu'au bas de son titre, puis ne bouge plus.
5. **Les remerciements et les crédits**, centrés et discrets, dont ceux des cartes, que leurs licences exigent.

Avant d'ajouter quelque chose, se demander pourquoi quelqu'un l'ouvrirait ici. Pas de texte d'explication, d'étiquette ni de
compteur ; pas d'autre véhicule que le tram du haut. Les lignes des titres et des phrases courtes ont des longueurs voisines.
Jusqu'à 400 points de large, les marges et les grands textes se resserrent ; au-delà de 560, le contenu reste au milieu. Rien ne
se lit à travers l'heure et la batterie : quand la page défile, les mots du haut s'effacent dessous, puis un voile couvre le reste.
En très grands textes, seul le nom reste à côté de la photo et les phrases passent dessous ; les affiches, qui sont des images,
gardent leur mise en page et le lecteur d'écran lit leur titre. Avec « Réduire les animations », le tram reste comme dans
l'icône et les affiches sont finies d'emblée.

## Ouverture d'une carte

Une carte s'ouvre là où l'on est, d'un coup, sans montrer toute la ville avant : là où le téléphone nous savait en dernier, puis elle
glisse jusqu'à nous si nous sommes ailleurs (`MapOpening`, module partagé, testé). Elle ne nous suit pas ensuite, et reste où elle est si
on l'a déplacée entre-temps. Sans position autorisée, ou à plus de 80 km de Lyon, où elle serait vide, elle montre la ville. Quand on
revient sur un onglet, sa carte est où on l'avait laissée ; une fois l'application fermée, même par le téléphone, elle s'ouvre de nouveau
là où l'on est.

Une carte cachée par une feuille va d'un coup où elle doit être, sans glisser : un arrêt choisi dans la recherche est déjà au milieu quand
la feuille se ferme.

Le bouton « Ma position » (`LocateButton`) répond toujours : il amène la carte sur nous, en demandant la position au téléphone la première
fois. Si on l'a refusée, ou si la localisation du téléphone est coupée, une fenêtre du système dit laquelle des deux et mène aux
réglages (`LocationRefusal`, module partagé) ; au retour, la carte y va d'elle-même. Jamais de bouton qui ne fait rien.

## Filtres de la carte Transport

Une feuille en quatre parties, dans cet ordre : « Bus d'un arrêt » quand une ligne est isolée ;
« Carte » (vue satellite, tracés des bus, des trams, du métro et du funiculaire, chaque ligne avec son
pictogramme sur carré teinté) ; « Véhicules affichés »
(un interrupteur par type présent sur la carte, avec le dessin du véhicule et leur nombre) ; « Lignes » (recherche,
favoris, toutes les lignes, dix d'abord). « Tout réafficher » dans la barre quand un filtre est actif.
Les lignes scolaires « Junior Direct » (JD…) n'apparaissent ni sur les arrêts ni dans les prochains
passages (`TransitStop.isDisplayedLine`, module partagé, testé). Un arrêt où ne passent qu'elles n'est
pas sur la carte : sa fiche n'aurait rien à dire.

## Vélo'v

Les Vélo'v ont leur onglet, le deuxième, entre Transport et Autour de moi (refonte du 1er décembre
2026 ; iOS `VelovMapView`, Android `ui/velov/VelovScreen.kt`). La carte Transport ne montre toujours que
le réseau TCL (décision du 19 septembre 2026). Les stations viennent du relais `/velov` (données
ouvertes du Grand Lyon), relevées à l'ouverture, toutes les minutes et au retour dans l'application.

**La carte.** En haut, sur le dégradé de `MapTopBar`, la capsule de verre « Où allez-vous ? » (voir
« Trajet Vélo'v ») et, dessous, les filtres en capsules (`VelovFilter` : Tous, Classiques, Électriques,
Places, chacun avec son pictogramme), qui disent ce que compte chaque station ; le filtre est retenu
(`FavoritesStore.velovFilter`, `UserDefaults` `parking.velovFilter`). De loin, chaque station est un point
à la couleur de disponibilité (vert dès 3, orange à 1 ou 2, rouge à 0, gris fermée, barème de
`VelovStation.availabilityFor` sur les jetons des parkings) ; dès le zoom des arrêts
(`MapStyle.ZOOM_STOPS`), un carré arrondi avec le pictogramme du filtre et son nombre. En bas, au-dessus
de la barre d'onglets, le bouton de position, puis une seule chose à la fois : la fiche d'un trajet, la
fiche compacte d'une station ou la barre d'heure de la prévision (voir « Prévision Vélo'v »), absente
sans prévision. Le geste retour d'Android ferme le trajet ou la fiche ouverte. Le rouge du type est le
jeton `AppColors.velov`.

**La fiche compacte.** Toucher une station pose sa fiche en bas de la carte, en verre, la carte restant
visible au-dessus (`VelovStationCard`, module partagé) : le nom en gros, « 3 min à pied · 24 bornes »
dessous (sans position, la taille seule), une croix pour fermer ; puis l'état du moment dans une case
compacte à trois comptes (classiques, électriques, places : chacun son pictogramme, son nombre et son
mot, dans l'ordre de `VelovFilter.detailed`, lus par `shownCount` et `VelovTexts.unit` ; « Station
fermée » sinon), ou, quand la barre d'heure était ailleurs qu'à « Maintenant », ce qui est prévu à cette
heure-là (`VelovForecastSheet.readout`) ; ensuite « Les prochaines 24 heures » en bande des chances et la
période à risque ; enfin deux boutons, « À pied » (l'itinéraire dans l'application de cartes) et
« Partir d'ici » (un trajet qui part de la station). « Détails », ou la fiche glissée vers le haut, ouvre
la fiche complète ; glissée vers le bas, elle se ferme. Le geste qui commence sur la fiche ne fait pas
bouger la carte. Ni adresse ni heure de mise à jour.

**La fiche complète** s'ouvre à sa pleine hauteur : le nom et la marche, l'état du moment dans la même
case, ce qui est prévu (voir « Prévision Vélo'v ») et l'itinéraire à pied. Elle garde le filtre de la
carte, et le changer dans la fiche le change sur la carte.

Les barèmes métier sont au même endroit : importance et avancement d'un chantier, progression d'un
chantier (du rouge au vert en onze paliers), disponibilité et type d'un parking, nature d'un chantier
(`TravauxNatureChantier.colorHex`).

## Prévision Vélo'v

La fiche d'une station et la carte des stations montrent ce qui est prévu dans les 24 heures, par pas
d'un quart d'heure. Tout ce qui s'écrit et se dessine vient du module partagé (`VelovForecastSheet`,
`VelovForecastMapPanel`, `VelovForecastMarker`, obtenus par `VelovForecastService`) : aucune vue ne
calcule un nombre, un mot ou une couleur. Sans prévision (modèle pas encore arrivé ou plus confirmé par
le robot, station fermée ou inconnue du modèle), la fiche et la carte restent ce qu'elles étaient.

Ce qui est prévu suit le filtre de la carte (`VelovFilter` : Tous, Classiques, Électriques, Places), avec
les mêmes titres et le même ordre ; la fiche s'ouvre sur le filtre de la carte. Chaque filtre a sa
propre courbe, sa fourchette, sa chance et ses voisines. Les mots (`VelovTexts`) : « vélos »,
« classiques », « électriques », « places », au singulier jusqu'à 1 (« 0 vélo », « 1 place »).

**Le temps.** Les mêmes échéances sur la fiche et sur la carte : l'échéance 0 est « Maintenant »
(l'état réel, rien n'y est prévu), les 96 suivantes tombent tous les quarts d'heure à partir de l'heure
où les stations ont été relevées, et la carte passe à la fiche l'échéance de sa barre d'heure. Une heure
s'écrit « 19 h 15 », « 9 h », arrondie à cinq minutes (une prévision n'est pas juste à la minute), à
l'heure de Lyon ; « demain » commence à minuit. Les repères sont les heures rondes toutes les 6 h,
écrites sous le graphique de la fiche, de simples traits sur la barre de la carte.

**La chance** d'en trouver au moins un (`VelovChance`) : un pourcentage entier, jamais 0 ni 100 (de 1
à 99), et quatre paliers lus sur ce pourcentage affiché. Le mot ne s'accorde pas, il vaut pour un vélo
comme pour une place.

| Palier | À partir de | Texte | Bande des chances | Marqueur de carte |
|---|---|---|---|---|
| quasi sûr | 90 % | success | success | vert |
| probable | 70 % | success | successSoft | vert |
| incertain | 40 % | warning | warning | orange |
| peu probable | en dessous | error | error | rouge |

**La fiche**, sous l'état réel de la station :

- le sélecteur de filtre, le même que celui de la carte (le changer dans la fiche le change sur la
  carte), puis l'heure de l'échéance : « Maintenant », « Dans 30 min · 19 h 15 », « Demain · 8 h 30 »
  (le lendemain à plus de deux heures ; avant, le délai reste plus parlant) ;
- le chiffre principal : la fourchette « 7 à 17 vélos » (déciles 10 et 90 arrondis, « 12 vélos » s'ils
  donnent le même nombre), ou le compte réel à l'échéance 0. Dessous, « 8 fois sur 10 » : la part des
  cas où cette fourchette a dit vrai pendant la semaine de contrôle du robot, pour ce filtre, arrondie
  au dixième et jamais « 10 fois sur 10 » ; rien si le robot ne l'a pas mesurée ;
- à droite, la chance (« 29 % ») et son palier (« peu probable ») dans la couleur du palier ; rien à
  l'échéance 0 ;
- le graphique des 24 heures : la valeur la plus probable (trait), la fourchette 10-90 (bande claire) et
  la fourchette 30-70 (bande soutenue), de l'état réel (premier point) à la dernière échéance, sur une
  échelle de 0 à la capacité, seul nombre écrit sur l'axe. Les courbes sont lissées sur trois échéances
  pour le dessin ; la fourchette écrite, elle, ne l'est pas. Un trait pointillé marque minuit, avec à sa
  droite le nom du jour qui commence ; il n'est pas écrit quand la place y manque, tard dans la nuit : à
  gauche, il se lisait avec le nombre de l'échelle comme une date (« lundi 16 ») ;
- la bande des chances, sous le graphique et alignée sur lui, qui prend la couleur du palier de chaque
  échéance, puis les heures rondes. Ni pouce ni piste de curseur : le doigt glisse sur le graphique, la
  bande ou les heures, et l'échéance choisie est marquée sur le graphique par un trait vertical et un
  point sur la courbe (les lecteurs d'écran règlent l'ensemble comme un curseur, par quart d'heure) ;
- la période à risque, s'il y en a une : la première suite d'échéances « peu probable », « Souvent vide
  demain de 7 h à 9 h 45 » (« Souvent sans classique », « Souvent sans électrique », « Souvent
  pleine » ; « vers 7 h » pour une seule échéance ; « à partir de 17 h » si elle court jusqu'à la
  dernière échéance, rien ne disant qu'elle s'arrête là ; « demain » seulement si elle commence le lendemain),
  précédée d'un triangle d'avertissement, phrase et triangle à la couleur `warning`. Sans période à
  risque, pas de phrase ;
- « Plus sûr à côté », seulement quand la chance est « incertain » ou « peu probable » : les deux
  stations ouvertes les plus proches, à moins de 600 m à vol d'oiseau, où la chance est au moins
  « probable » à la même échéance et pour le même filtre. Chaque ligne : le nom, « 6 min à pied · 0 à
  9 vélos » (vol d'oiseau × 1,3 à 80 m par minute, une minute au moins) et la chance dans sa couleur.
  Toucher une voisine montre sa fiche à la même échéance, avec un retour vers la station d'où l'on vient.

La fiche complète s'ouvre à sa pleine hauteur : à mi-hauteur le graphique serait coupé. Rien ne bouge
sous le doigt pendant que l'échéance change : les lignes du chiffre gardent leur place même vides.
L'échéance de la fiche part de celle de la carte mais ne déplace pas la barre d'heure. La fiche compacte
n'a que la bande des chances, les heures rondes et la période à risque, sans graphique ni réglage. Quand les stations sont relevées de nouveau (chaque minute), l'échéance choisie est gardée
et la prévision repart du nouveau relevé.

**La carte.** Une barre de verre fine, en bas, sur une seule ligne (`VelovForecastMapPanel`) : à
gauche l'heure que montrent les marqueurs, « Maintenant » ou « 19 h 45 » avec « aujourd'hui » ou
« demain » dessous ; au milieu la piste, remplie à l'accent jusqu'au pouce et marquée d'un trait toutes
les 6 h ; à droite une croix qui ramène à « Maintenant », effacée (mais à sa place, pour que rien ne
bouge) quand on y est déjà. Ni titre, ni phrase d'aide, ni légende. Une station touchée remplace la barre
par sa fiche compacte, et la barre revient quand la fiche se ferme. À l'échéance 0 les marqueurs sont
ceux de l'état réel, inchangés. Au-delà, chaque marqueur porte la fourchette de ce que compte le filtre,
la même que le chiffre de la fiche (déciles 10 et 90 arrondis, places déduites des vélos de la même
façon) écrite court : « 3–8 » (tiret demi-cadratin, sans espace ni unité), « 5 » quand les deux bornes
sont égales ; et la couleur de la chance d'en trouver au moins un (tableau ci-dessus), pour les quatre
filtres. Une station fermée ou inconnue du modèle n'a pas de marqueur tant que la barre n'est pas revenue
à « Maintenant » : l'application ne montre pas une estimation qu'elle n'a pas, et un marqueur gris sans
nombre dirait « fermée », ce qu'elle ne sait pas davantage pour demain. Toucher une station ouvre sa
fiche compacte sur l'échéance de la barre.

Pour que la barre suive le doigt sans attendre, les marqueurs des 96 échéances sont calculés d'avance,
en arrière-plan (`VelovForecastService.prepareMarkers`, appelé dès que la barre quitte « Maintenant »,
puis après chaque relevé des stations et à chaque changement de filtre tant qu'elle n'y est pas revenue),
en partant de celles qui entourent la dernière position du pouce. À « Maintenant », rien n'est calculé :
la carte montre l'état réel, et un retour sur l'onglet ou un relevé toutes les minutes ne coûte rien au
téléphone. Une échéance prête s'affiche aussitôt ; une autre passe avant les autres, et une
demande dépassée par une plus récente répond null (la carte garde alors ce qu'elle montre). Tout est
recalculé quand le relevé, l'heure ou le filtre change. Un marqueur lit les mêmes six modèles que la
fiche (les cinq déciles, reclassés, et la probabilité) : avec seulement les déciles 10 et 90, la
fourchette de la carte s'écarterait de celle de la fiche quand les déciles se croisent. Sur le modèle
de novembre 2026 et 458 stations, mesuré sur la JVM d'un ordinateur : une échéance en 30 à 47 ms, les
96 en 3 à 4,7 s selon le filtre, une échéance prête en moins de 0,1 ms, une échéance demandée pendant
le calcul d'avance en 40 à 70 ms.

## Trajet Vélo'v

« Où allez-vous ? », en haut de l'onglet Vélo'v, propose un trajet : la station où prendre un vélo, celle
où le rendre, et ce qu'on y trouvera, avec la prévision. Tout ce qui s'écrit et tout ce qui se choisit
vient du module partagé (`VelovTripDraft` pour l'état de la recherche, `VelovTripViewModel` pour le
trajet, `VelovTripPlanner` pour le choix des stations, `VelovTripTexts`, `VelovTripSearch`, testés par
`VelovTripTest` et `VelovPlaceTest`) ; les vues (`VelovTripViews.swift`, `ui/velov/VelovTripViews.kt`) ne
font que dessiner.

**La recherche.** Une feuille avec le départ et l'arrivée l'un sous l'autre, un bouton pour les
inverser. Le départ est « Ma position » quand elle est connue, et la recherche commence alors par
l'arrivée ; sinon par le départ, avec « Votre position n'est pas connue : choisissez d'où vous
partez. ». Dès trois lettres, la liste propose d'abord des « Lieux » (adresses, arrêts de transport,
lieux nommés) puis des « Stations Vélo'v » (quatre au plus), chacun avec son pictogramme et ce qui le
situe (« Lyon 3e · 2,7 km »). Les lieux viennent du service public de géocodage de l'IGN (Géoplateforme,
qui reprend la Base Adresse Nationale ; `PlaceSearchService`) : seul le texte tapé part, jamais la
position ni rien d'autre sur la personne, et les lieux à plus de 20 km de Lyon sont écartés. Si le
service ne répond pas, les stations restent proposées. Choisir un lieu remplit le bout en cours, puis la
recherche passe à celui qui manque ou se ferme. « Partir d'ici », sur la fiche compacte d'une station,
ouvre la recherche avec cette station comme départ.

**Le choix des stations.** Les stations possibles sont les stations ouvertes à moins de 600 m du départ
et de l'arrivée (le rayon de « Plus sûr à côté »). Au départ, chacune est jugée sur la chance d'y trouver
un vélo (du filtre de la carte, tous les vélos pour « Places ») à l'heure où l'on y arrive à pied ; à
l'arrivée, sur la chance d'y trouver une place à l'heure où l'on y arrive à vélo. Est retenue la plus
proche où cette chance est au moins « probable », sinon celle où elle est la meilleure. Sans prévision,
le compte du moment décide : trois vélos ou trois places au moins. On marche à 80 m par minute et on
roule à environ 15 km/h, à vol d'oiseau multiplié par 1,3 (`VelovDistances`). Quand l'arrivée est trop
proche pour que le vélo fasse gagner du temps, ou qu'aucune station n'est ouverte près d'un des deux
bouts, une phrase le dit à la place du trajet.

**La fiche du trajet** (demande de Solal du 1er décembre 2026 : planifier un trajet, voir d'un seul coup
d'œil le départ et l'arrivée), posée en bas de la carte comme la fiche compacte : l'arrivée en titre et
« Depuis votre position » (les toucher rouvre la recherche) ; « Heure de départ » et la barre d'heure de
la carte, posée à plat dans la fiche (`framed` faux : jamais de verre dans du verre), qui règle le départ
sur n'importe quel quart d'heure des prochaines 24 h quand une prévision existe (sans prévision, la barre
disparaît et le départ est immédiat) ; « Arrivée vers 10 h 05 · environ 12 min à vélo, 3,1 km » ; puis deux
vues, « Départ » et « Arrivée » (`VelovTripZone`). Chacune commence par une phrase qui fait le bilan de la
zone (« 3 des 5 stations à moins de 600 m de votre départ devraient avoir un vélo quand vous y arriverez à
pied. » ; sans prévision, « … ont au moins 3 vélos en ce moment. »), puis liste sur un aplat la station
retenue (« Prendre à … », « Rendre à … », cochée) et les deux plus proches, chacune avec son marqueur et
« 4 min à pied · 6 vélos en ce moment · probable » (au départ, plus tard : « 4 à 9 vélos vers 20 h 50 ») ou
« 5 min à pied de votre arrivée · 3 à 8 places vers 21 h · quasi sûr ». En toucher une la choisit. Quand
des stations plus proches ont été écartées, une phrase dit pourquoi (« Bellecour, plus proche, risque
d'être vide à votre arrivée. »). Pas de « Y aller à pied » ni de liste à part : on planifie, on ne se fait
pas guider. La croix « Fermer le trajet », ou le geste retour d'Android, rend la carte des stations. Un
nouveau relevé, un autre filtre ou une autre heure de départ recalculent le trajet en gardant les stations
choisies à la main ; une nouvelle recherche repart de la vue « Départ ».

**Sur la carte**, un trajet remplace les stations, la recherche et les filtres : un repère au départ
(sauf pour la position, déjà marquée par le point bleu, et pour une station, qui a son marqueur) et une
épingle à l'arrivée, la marche en pointillés, un trait droit entre les deux stations retenues (aucun
itinéraire à vélo n'est dessiné : l'application ne sait pas par où passer). La zone de la vue choisie
montre toutes ses stations avec leur marqueur à l'heure où l'on y sera (au départ, le compte du moment
pour un départ immédiat, sinon la fourchette prévue ; à l'arrivée, la fourchette des places), qu'un
toucher choisit ; la station retenue y est cerclée d'accent avec « Départ » ou « Arrivée » à côté. De
l'autre zone, seule la station retenue reste. La carte se cadre sur la zone choisie (le lieu et toutes ses
stations) dans ce que la fiche laisse visible, à chaque changement de vue, pas quand une station est
choisie ni à chaque relevé.

## Widgets iOS

Six widgets, tous construits sur le même dessin : une première ligne avec un pictogramme à l'accent et
le nom de ce qu'on regarde, un grand chiffre arrondi au centre (minutes, places, vélos, chantiers),
une dernière ligne avec l'heure des données (orange avec « Données de 14:05 » quand le réseau a manqué
et que le dernier chargement sert encore). Les couleurs sont celles de `AppColors`, publiées par
l'application dans le conteneur partagé ; les lignes gardent leur badge officiel (coins à 20 %). Chaque
widget a trois états écrits en phrases : prêt, pas encore réglé (« Choisissez un arrêt », avec la marche
à suivre), données indisponibles (« Le réseau n'a pas répondu. Le widget réessaie tout seul »).

« Prochains passages » (petit, moyen, écran verrouillé) montre un arrêt, une ligne, un sens : le
premier passage en grand, les deux suivants en « puis 12 min · 25 min », un point vert quand le passage
est suivi en direct. Quand le direct n'annonce plus rien (fin de service, nuit), les passages suivants viennent des fiches horaires théoriques, jusqu'à ceux du lendemain : « demain 05:12 » et la mention « horaires prévus » dans la dernière ligne ; un widget ne dit jamais « aucun passage » tant qu'une fiche en connaît un dans les trois jours. « Tableau de départs » (moyen, grand) aligne jusqu'à huit arrêts enregistrés, un
par ligne. « Trafic sur mes lignes » (petit, moyen, écran verrouillé) suit les lignes abonnées : vert
« Vos lignes circulent normalement », orange ou rouge avec les lignes touchées et le titre de l'alerte.
« Places de parking » (petit, moyen, écran verrouillé) se règle sur n'importe quel parking ou parc
relais par son nom. « Station Vélo'v » (petit, moyen, écran verrouillé) suit la station la plus proche
par défaut, ou une station fixée. « Travaux autour de moi » (petit, moyen, grand) montre la carte du
système autour de la position avec les chantiers dessinés comme dans l'application, et la liste des
plus proches ; sans position, le centre de Lyon. Toucher un widget ouvre la fiche correspondante dans
l'application, et une ligne perturbée de « Trafic sur mes lignes » sa page, à la place de ce qui y était resté ouvert.

Dans l'application, la galerie « Widgets » (onglet Info, question « Comment ajouter un widget ? ») montre chaque
widget rendu avec des données d'exemple, ses tailles, et la façon de le régler ; la feuille « Ajouter au
widget » d'une fiche d'arrêt permet de cocher plusieurs sens à la fois et se termine par « Voir les
widgets ».

## Dessins des véhicules

Un véhicule est représenté partout par le même dessin en 3D, fait d'après celui qui roule à Lyon : métro
de la ligne B, funiculaire de Fourvière, trambus et trolleybus Hess, bus Iveco, bus articulé, Navigône ;
le tramway est la mascotte de l'application. `VehicleModel` (module partagé, testé) choisit le modèle : le
numéro de parc d'un véhicule suivi en direct dit sa série, donc un C13 articulé et un C13 à perches n'ont pas
le même dessin ; une ligne sans véhicule connu prend le modèle de son mode dans l'index des fiches horaires.

Quatre images par modèle, chacune en deux versions, de jour et avec les fenêtres allumées pour le thème
sombre : petite, grande, l'air embêté, et de profil. De trois quarts, les huit modèles sont à la même échelle et posés sur
la même ligne de sol (`VehicleDrawing`, module partagé, qui fixe aussi la place réservée à chaque endroit).
L'ombre et les perches débordent de cette place : la carte qui accueille le dessin ne les rogne pas.

| Endroit | Dessin |
|---|---|
| Bandeau du véhicule touché | petit, à gauche, le badge de la ligne en dessous |
| Fiche du véhicule | grand, posé sur sa ligne, entre l'arrêt derrière lui et le prochain |
| Prochains passages d'un arrêt | de profil, sur la voie qui mène à l'arrêt |
| Filtres de la carte | petit, un par type présent |
| « Toutes les lignes » | petit, devant le titre de chaque famille |
| Page d'une ligne | grand, à côté de ce qui s'y passe : content quand elle circule, l'air embêté quand elle est perturbée ou coupée |

Un dessin ne remplace jamais un mot : le nom du modèle, de la ligne ou de la famille est toujours écrit à côté, et le lecteur
d'écran ne l'annonce pas. Il ne se colore pas, ne se retourne pas et ne se recadre pas. Jamais de véhicule souriant à côté
d'une coupure, d'une perturbation ou d'une panne : c'est à cela que sert l'air embêté. iOS : `VehicleIllustration` et
`VehicleProfile` (`Views/Components/VehicleIllustration.swift`, images dans `Assets.xcassets/Vehicules`) ; Android : les mêmes
noms (`ui/components/VehicleIllustration.kt`, images `vehicule_*` dans `drawable-nodpi` et `drawable-night-nodpi`).

### En 3D

Un véhicule ne bouge en 3D qu'à deux endroits : sa fiche et, quand on le suit, la carte Transport (« Sur la carte »). Sur sa
fiche (« Fiche d'un véhicule »), le dessin paraît d'abord, puis le même véhicule en 3D prend exactement sa place. Il salue, respire un moment, puis se
repose : il ne fait plus alors que cligner des yeux, et le téléphone ne repeint rien entre deux. Il tourne sous le doigt qui
glisse sur le côté, continue un peu sur son élan et réagit quand on le touche. Une destination trop longue pour sa girouette y
défile une fois, puis laisse le numéro seul ; elle repasse quand on le touche. Le doigt qui part vers le haut ou vers le bas
fait défiler la fiche. Avec « Réduire les animations », il ne bouge que sous le doigt. Si le téléphone ne peut pas le dessiner,
ou pas assez vite, le dessin reste. Ailleurs, ce qui bouge est une vidéo (« Mascotte ») ou une image déplacée (« Accueil »), qui
ne demandent presque rien au téléphone.

### Sur la carte

Les marqueurs de la carte Transport ne changent pas (« Couleurs »). Un seul véhicule s'y montre en 3D : celui qu'on suit, donc
celui qu'on a touché (demande de Solal du 26 décembre 2026 ; tous en miniature à la fois, on ne lisait vite plus rien et la carte
saccadait). Dès que sa première image est prête, sa miniature prend la place de son marqueur, vue de haut et tournée vers où il
va, dans un cercle à la couleur de sa ligne posé sur la chaussée, le numéro de sa ligne dans une capsule à ses pieds. Elle reste
là à toutes les hauteurs et grandit avec le zoom, moins vite que les rues. La toucher la fait réagir, comme sur sa fiche. TCL ne
dit pas vers où sont tournés le Navigône et les bus d'une quinzaine de lignes : ils le sont dans le sens où ils ont avancé et, tant
qu'on ne les a pas vus bouger, vers leur prochain arrêt (`Headings`). Un véhicule dont le cap reste inconnu garde son marqueur : on ne
saurait pas comment tourner sa miniature. Le métro et le funiculaire n'ont pas de position en direct, ils n'y sont donc pas.

Quand la carte s'incline ou tourne, la miniature la suit comme un objet posé sur la chaussée (`MiniatureCamera`, module partagé,
testé) : au fond elle est plus petite et se voit de plus bas, devant elle est plus grande et se voit de plus haut, et elle reste
dans l'alignement de sa rue. Le numéro de sa ligne, lui, se lit d'aussi loin. En thème sombre, fenêtres et phares sont allumés ;
sur la vue satellite, il fait toujours jour.

Au niveau des rues (`MapStyle.ZOOM_STREETS`), et à toutes les hauteurs pour celui qu'on suit, un véhicule va d'une position
connue à la suivante par les rues de sa ligne (`StreetRoutes`, module partagé, testé) au lieu de couper à travers les immeubles,
et s'arrête toujours à la dernière position reçue : la carte ne devine jamais où est un véhicule. Quand TCL le donne soudain dans
l'autre sens, à un terminus par exemple, il se retourne en moins d'une seconde.

Son modèle est allégé pour cette taille (`MapMiniature.file`) : deux fois et demie moins de triangles que sur la fiche pour le
tram, cinq fois moins pour les autres, sans différence visible. Une image n'est peinte que si ce qu'on doit voir change. Sur
iPhone, sa toile suit la carte à chaque image d'écran (`MiniatureStage`) ; Android donne ses images à MapLibre, trente fois par
seconde au plus (`FollowedVehicle`).

### Mascotte

Le tram de l'icône est la mascotte de l'application. En dehors de l'accueil et de la page « À propos », il joue de petites
scènes sur fond transparent (`Film`, module partagé), des vidéos qui partent d'une image fixe et y reviennent, avec leur
version de nuit :

| Écran | Ce qu'il fait |
|---|---|
| « Parkings voiture » (« Autour de moi ») | il se gare en marche arrière et frôle le panneau, qui fait un tour sur lui-même |
| « Arceaux vélos » | le vélo se cabre, il veut faire pareil et retombe lourdement |
| « Places deux-roues motorisés » | le scooter démarre, il lui répond, et ils prennent les virages ensemble |
| « Travaux » | le cône saute, et son casque reste en l'air avant de retomber de travers |
| « Mes lignes » quand on n'en suit aucune | il pousse la cloche de l'épaule, et elle sonne |
| Une recherche qui ne donne rien (lignes et arrêts, adresses, arrêts d'une ligne) | il cherche, d'un côté puis de l'autre |
| Une carte dont les données n'arrivent pas | l'antenne tombée, il essaie de la relever |
| La même carte la nuit, quand Grand Lyon coupe ses serveurs | il dort |

Dans « Autour de moi », les scènes passent l'une après l'autre : une seule bouge à la fois, et rien ne bouge hors de l'écran ni
avec « Réduire les animations ». Le texte dit toujours tout ce qu'il faut savoir ; avec un très grand texte, la scène passe
au-dessus et lui laisse la largeur (`PictureAndText`), et une carte en panne s'en passe. Jamais à côté d'une heure, d'un nombre
de vélos ou d'une perturbation, jamais dans une liste. Vues : `FilmView` et `NothingFound` sur les deux plateformes ; ce
qu'écrit une carte en panne vient de `DataOutage` (module partagé, testé), comme la pastille de la carte Transport et la feuille
qu'elle ouvre. Un téléphone sans réseau le dit, même la nuit : ce ne sont pas les serveurs qui se reposent. Cette feuille se
ferme d'elle-même quand tout est revenu.

## Badge de ligne

Une seule forme : un carré aux coins arrondis à 20 % de sa taille, fond et texte de la palette
officielle, texte en graisse maximale, et une bordure discrète quand le fond est clair
(`LineColors.needsBorder`). Trois tailles d'usage : petite (28 à 32 pt, listes et bandeaux), moyenne
(44 à 56 pt, fiches), grande (72 pt, feuille d'options). La taille du texte se déduit de la taille
du badge et de la longueur du nom, puis suit la taille de texte choisie dans les réglages du
téléphone (jusqu'au double sur iOS). Le numéro n'est jamais coupé, sur les deux plateformes : un nom
long (C20EX, BRMB) ou une très grande taille de texte élargit le badge ; si la place manque vraiment
(grille, pictogramme de taille fixe), le texte rapetisse juste assez pour tenir. Le badge passe avant
le texte voisin, qui se raccourcit le premier. iOS : `LineSquareBadge` et la capsule `LineBadge`
(police commune `lineBadgeFont`) ; Android : `LineBadge` et `LineNumberText`
(`ui/components/LineBadge.kt`), et `LineSquareBadge` (`ui/lines/`) qui y pose le signe d'une ligne touchée. Les badges des widgets iOS gardent leur taille fixe.

## Feuilles

Toute feuille commence par le même en-tête : un titre, un sous-titre facultatif, éventuellement un
badge ou une icône à gauche, et un bouton « Fermer » à droite. Android : `SheetHeader`
(`ui/components/SheetHeader.kt`) ; iOS : barre de navigation avec le titre et un bouton « Fermer »
ou « Annuler », sauf les fiches d'un véhicule et d'un arrêt, dont le titre est plus grand et tient sur deux lignes au besoin, avec la croix ronde
(`CloseButton`) qui ferme aussi ce qui est posé sur une carte. Sur Android, toute feuille est une `BottomSheet` (`ui/components/BottomSheet.kt`), qui
s'arrête sous la barre d'état et se déploie quand le clavier s'ouvre ; son titre commence juste sous la poignée. Sur les deux plateformes, la
croix est grise, jamais à l'accent. Les feuilles à choix (options de
notification, filtres) s'ouvrent à leur pleine hauteur ; les fiches (véhicule, arrêt, parking, chantier)
s'ouvrent à mi-hauteur et se déploient, sauf la fiche d'une station Vélo'v qui a une prévision
(« Prévision Vélo'v »).
Aucune feuille ne porte de bandeau décoratif (dégradé, halo) : la couleur d'un mode ne sert qu'à
l'icône ou au libellé du mode, jamais de fond.

## Boutons et textes

Un bouton dit ce qui va se passer : « Suivre », « Enregistrer », « Ne plus suivre »,
« Voir ces bus sur la carte », « Tout afficher », « Réessayer ». Le bouton principal d'un écran est
plein, à l'accent ; une action destructrice (ne plus suivre) est à la couleur d'erreur. Les titres
nomment ce qu'on fait sur l'écran (« Horaires », « Notifications »), pas ce qu'on va
ressentir. Le vocabulaire est celui du voyageur : ligne, arrêt, sens, passage, perturbation.

## États génériques

Chaque écran qui charge des données a trois états et un message pour chacun :

- chargement : un indicateur et « Chargement… » (ou un texte plus précis, « Chargement des horaires… ») ; au centre d'une
  carte, seulement si les données se font attendre plus d'une seconde (`MapLoadingOverlay`, `MapLoadingCard`) ;
- vide : une phrase qui dit ce qui manque et, si possible, l'action pour y remédier ; quand c'est une recherche qui ne
  donne rien, la mascotte au-dessus (« Mascotte ») ; sinon une icône
  (« Mes lignes » vide dit comment suivre une ligne avec la cloche de sa page, que la mascotte fait sonner) ;
- erreur : la phrase traduite du module partagé (`ApiError`), jamais un message technique brut,
  et un bouton « Réessayer ».

## Alertes et notifications

Les trois types d'alertes portent partout les mêmes libellés et descriptions
(`AlertSeverity.displayName` et `.description`) : « Perturbation majeure » (interruptions totales
de service), « Perturbation » (retards et déviations importantes), « Information » (informations et
travaux prévus). Suivre une ligne (la cloche de sa page) est un abonnement (`LineSubscriptions`) :
la ligne entre dans « Mes lignes » et ses alertes deviennent des notifications, avec le choix des types
d'alertes dans la feuille « Notifications ». Les lignes favorites (l'étoile) ne servent qu'aux filtres
de la carte. Toucher une notification ouvre la page de sa ligne, à la place de ce qui était resté ouvert. Les dates des alertes s'écrivent par
`AlertDates` (« Il y a 12 min », « 14:30 », « 15 sept. », « Jusqu'au 16 sept. à 06:00 »).

## Coupures du réseau

La carte Transport montre ce qui ne circule pas en ce moment : une ligne arrêtée, un tronçon fermé, un
arrêt non desservi ; la page de la ligne dit aussi à quels moments. TCL ne l'écrit que dans le texte de ses alertes : la lecture tourne sur
GitHub toutes les 5 minutes (`coupures/README.md`) et l'application ne fait que lire le résultat
(`NetworkCutsService`), puis tout ce qu'elle montre vient de `NetworkCuts` (module partagé, testé). Un
fichier lu il y a plus de 6 heures ne montre rien : mieux vaut rien qu'une coupure peut-être levée.

La carte ne dessine qu'une coupure en cours, placée sur le réseau et à des heures connues (demande de
Solal du 26 décembre 2026, à la place des repères et du pointillé gris) : là où la ligne ne roule pas, son
tracé devient un simple pointillé à sa propre couleur, de la même épaisseur, sans liseré ni repère. Une
ligne coupée en entier l'est d'un bout à l'autre ; un tronçon fermé l'est seulement entre ses deux bornes
(`NetworkCuts.drawnLine`, module partagé, découpe le tracé de la ligne là où il suit le tronçon). Là où
l'aller et le retour se superposent, un seul porte les points : deux suites décalées feraient des tirets. Le
pointillé passe sous les tracés pleins : sur un tronc commun, on voit la ligne qui roule. Toucher une ligne
en pointillés ouvre sa page. Aucun texte sur la carte, et rien d'autre ne change : la carte se relit
chaque minute, une coupure prévue à 20 h passe en pointillés à 20 h et redevient pleine à sa fin.

Ne sont pas dessinées sur la carte, et restent dans la page de la ligne (et, pour les jours suivants, dans
« Coupures annoncées ») : une coupure qui commence plus tard dans la journée ou un autre jour, une coupure
dont TCL ne donne pas les heures, une alerte que la lecture n'a pas su placer, un tronçon coupé dans un
seul sens (les deux sens se confondent sur la carte, et griser l'un ferait croire l'autre coupé). Un bus ne
se voit en pointillés que si ses tracés sont affichés ou sa ligne choisie dans les filtres, comme ses
tracés. De près, un arrêt porte un petit sens interdit rouge si une de ses lignes n'y passe plus, et
devient un cercle gris barré si plus aucune n'y passe ; des arrêts seuls fermés ne changent rien d'autre.
Les déviations ne sont jamais dessinées (décision de Solal du 20 novembre 2026).

La page d'une ligne porte un bloc par coupure : son état (« Ne circule pas », « En partie coupé »,
« Perturbé » ou « Coupure annoncée », avec son signe plutôt que la gravité de TCL qui ne le dit presque
jamais : rond rouge barré quand elle ne circule pas, rond orange à l'horloge quand elle sera coupée plus
tard dans la journée, rond orange « ! » quand TCL la dit perturbée sans dire où ou à quelles heures, le
même que sur son badge dans « Lignes et horaires »), ce qui ne circule pas, jusqu'à quand, un petit schéma
de la ligne (tronçon coupé en pointillés à sa couleur comme sur la carte, arrêts barrés quand c'est
maintenant), l'écart signalé quand le titre de TCL cite
d'autres jours que ses dates officielles, qui font foi, et le message de TCL replié sur trois lignes. Une
coupure à venir y a « Voir sur la carte » : la carte la montre comme elle sera, sans les véhicules, sous un
bandeau « Coupure annoncée par TCL » et « Revenir au direct ».

À un arrêt, les horaires prévus pendant une coupure sont retirés : une course partie de son terminus
avant le début de la coupure reste, ce qui fait du dernier horaire affiché le dernier vrai passage. La
carte du sens touché le dit en une phrase. Ce que TCL a publié pour les jours suivants est dans
« Coupures annoncées » (« Lignes et horaires ») ; ce qui est coupé maintenant n'y est pas, c'est sur la
carte. Une alerte « ne circule pas » que la lecture n'a pas su placer n'est que dans la page de sa ligne,
avec le signe « ! ».

## Ascenseurs et escaliers mécaniques

Pour qui se déplace en fauteuil, avec une poussette ou une valise. Tout vient de ce que TCL publie (`StationNews`, module partagé).

Les prochains passages restent la première chose que donne une fiche. Un ascenseur ferme une station à un fauteuil, un escalier mécanique
non : l'un s'annonce en haut et se lit déplié, l'autre reste replié en bas.

- Fiche d'un arrêt, sous son nom : « Ascenseur hors service », à la place du pictogramme du fauteuil, qui dirait le contraire. Le toucher
  mène à la carte des équipements.
- Sous les passages, cette carte : chaque ascenseur (« Ascenseur en panne »), ce qu'il relie, « Retour annoncé demain à 14 h 30 » en gris,
  puis comment s'en passer, un trajet à la fois (« Pour accéder au quai », « Pour sortir ») ; un conseil que TCL écrit autrement reste entier,
  sous « Message de TCL ». Les escaliers mécaniques suivent, dans une seule rangée qui se déplie : « 2 escaliers mécaniques hors service ».
- Dans une station de métro ou de funiculaire accessible, quand aucun ascenseur n'est en cause : « Aucune panne d'ascenseur signalée par
  TCL », en gris sous les passages. Rien si TCL n'a pas tenu sa liste à jour depuis trois heures, ni sans réseau.
- Page d'une ligne, après les horaires : « Ascenseurs hors service », une rangée par station avec le retour annoncé ; la toucher dit ce que
  l'ascenseur relie et comment s'en passer. La section est absente quand tous marchent, et les escaliers mécaniques n'y sont pas.

Une seule couleur, l'orange du pictogramme. Un retour annoncé dont l'heure est passée ne s'écrit pas.

## Lignes et horaires

Le trafic, les horaires et les coupures annoncées n'ont qu'une entrée, sans onglets : la capsule « Lignes
et horaires » en bas à gauche de la carte Transport, en verre, avec jusqu'à trois lignes suivies touchées
(leur badge et le signe de leur coupure) puis « +N » ; le titre s'efface quand la place manque. Elle ouvre une
feuille à mi-hauteur, qui se déploie dès qu'on cherche ou qu'on ouvre une page ; chaque page garde le
retour et « Fermer ». Revenir en arrière, ici comme dans les horaires, rend la page telle qu'on l'avait laissée : l'endroit où on
lisait, la recherche et le jour choisi (`StackedPage` sur Android). Tout ce qui s'y écrit vient de `LinesHub` et `NetworkCuts` (module partagé, testés) ;
iOS : `LinesHubViews.swift` et `LinePageView.swift`, Android : `ui/lines/`.

- Recherche « Ligne, arrêt ou terminus », sans tenir compte des accents : les arrêts, un par lieu, avec
  toutes leurs lignes, puis les lignes dont le nom commence par la saisie ou dont un terminus la contient.
  Deux arrêts de même nom à moins de 500 mètres sont le même lieu, même sur deux communes. Toucher un
  arrêt referme la feuille et ouvre sur la carte la fiche du lieu entier : toutes les lignes annoncées par
  la recherche y sont.
- « Mes lignes » : les lignes suivies, en peu de place (`LinesHub.myLinesSummary`, demande de Solal du 26
  décembre 2026). Chaque ligne qui a quelque chose à dire (coupée, perturbée, coupée plus tard dans la
  journée) a sa rangée, les plus touchées d'abord : son badge et une phrase qui dit comment elle circule
  (« Ne circule pas sur toute la ligne, jusqu'au 30 mars inclus. », « Circule normalement. Ce soir, dès
  21 h 20, ne circulera pas entre X et Y. », « D'après TCL : … » pour une alerte que la lecture des coupures
  n'a pas su placer), sans son nom, que le badge dit déjà. Toutes celles qui circulent normalement tiennent
  dans une seule rangée : une coche, « Toutes vos lignes circulent normalement. » (« Les autres lignes… »
  quand d'autres sont touchées), puis leurs badges, chacun ouvrant la page de sa ligne. Tant que les alertes de
  TCL ne sont pas arrivées, ou quand elles datent de plus d'une heure (`TrafficNews`), un point d'interrogation
  gris et « Trafic inconnu pour l'instant » remplacent la coche, ici comme sur la page d'une ligne : l'application
  ne dit jamais qu'une ligne circule sans le savoir. « Modifier » repasse
  à une rangée par ligne, avec son nom, pour en retirer. Vide, elle dit comment suivre une ligne.
- « Coupures annoncées », quand TCL a publié quelque chose pour plus tard : une puce par jour (« Ce
  soir », « Demain », « Jeudi 3 », un point quand une ligne suivie est touchée), puis des cartes qui
  regroupent les lignes d'un même évènement (même cause, même heure), les lignes suivies d'abord.
- « Toutes les lignes », par familles (métro et funiculaire, tram, trambus, lignes C, bus, navette), en
  badges avec leur signe, chaque titre avec le dessin du véhicule de la famille ; les lignes scolaires
  n'y sont pas.

La page d'une ligne dit en haut comment elle circule maintenant, ou porte les blocs de ses coupures (« Coupures du réseau »),
avec le véhicule de la ligne à droite du texte (« Dessins des véhicules »), puis les alertes de TCL qui ne sont pas déjà dans
un bloc, « Horaires » (un sens par rangée, qui ouvre la liste de ses arrêts, puis les passages de la journée) et « À venir ».
La cloche, en haut à droite, suit la ligne ; suivie, elle propose de choisir les notifications ou de ne plus la suivre.

## Parcours de référence

Les captures des parcours servent de référence de parité : `captures-tests/fiches-horaires/{ios,android}`
pour les fiches horaires et le filtre d'arrêt, `captures-tests/alertes/{ios,android}` pour les
abonnements et les options de notification, `captures-tests/ou-est-mon-bus-velov/{ios,android}` pour
« où est mon bus » et les stations Vélo'v. Elles se produisent avec les modes démo
décrits dans le README ; tout changement d'interface se vérifie en les refaisant sur les deux plateformes.
