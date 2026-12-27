# Lyon Pocket — Site web

Site vitrine single-page pour l'app Lyon Pocket.

## Contenu

- `index.html` — Landing page marketing (toutes les fonctionnalités + carrousel)
- `support.html` — Page d'assistance (FAQ + contact)
- `privacy.html` — Politique de confidentialité
- `style.css` — Styles (design glassmorphism, animations, responsive)
- `script.js` — Carrousel + reveal on scroll
- `assets/` — Illustrations et icône de l'app

## Aperçu local

```bash
cd website
python3 -m http.server 8000
# puis ouvrir http://localhost:8000
```

## URLs à renseigner dans App Store Connect

| Champ App Store Connect | Valeur |
| --- | --- |
| **URL marketing** | `https://lyon-pocket.netlify.app/` |
| **URL d'assistance** | `https://lyon-pocket.netlify.app/support.html` |
| **URL de politique de confidentialité** | `https://lyon-pocket.netlify.app/privacy.html` |
| **Copyright** | `2026 Solal Gendrin` |

## Mise en ligne

Netlify publie ce dossier sur <https://lyon-pocket.netlify.app> à chaque changement qui arrive sur `main` (`netlify.toml`, à la racine).
Une proposition de modification qui touche `website/` reçoit d'abord son aperçu, à une adresse à part.

## Aucune dépendance

Vanilla HTML/CSS/JS. Une seule police Google Fonts (Inter). Tout le reste est local.
