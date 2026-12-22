# Carte du code — Thousand Admin

Appli du vendeur : crée les codes d'activation, suit les clients, les statistiques et les relances.
Une seule page (`index.html`) sert au site et à l'APK.

## Où trouver quoi (`index.html`, chercher le repère avec `grep -n`)

| Sujet | Repère |
|---|---|
| Couleurs, thèmes, mise en page | `:root{` , `data-theme=clair`, `data-space=games` |
| Applis vendues (nom, couleur, format d'identifiant, QR) | `const APPS=` et `ID_PREFIX` |
| Clés publiques installées dans les applis | `const PUB =` |
| Lecture d'un message client | `function findIds`, `function parseMsg`, `function feed` |
| Coffre, signature des codes, offre Examens, accès découverte (`type:'dec'`) | `/* ---------- crypto` |
| Transfert de licence | `function parseXfer`, `xfer:async` |
| Icônes au trait | `const ICONS=` |
| Mode d'emploi et nouveautés | `const GUIDE=`, `const NEWS=`, `const VERSION=` |
| Applis suivies, durée d'essai | `const SAPP=` (`h` = heures d'essai) |
| Lecture du script Google | `async function statsLoad` |
| Calculs par appareil | `function devs()`, `function kpis` |
| Onglet Site (lignes `site`, envoyées par `mesure.js` du dépôt ThousandLabs.github.io) | `function stSite`, `function siteK` |
| Graphiques en barres (dessin, puis découpage de la période) | `function bars`, `function histo`, `function relBars` |
| Relances et leurs messages | `function relances`, `function relMsg` |
| Écrans | `viewAccueil`, `viewCodes`, `viewClients`, `viewStats`, `viewReglages` |
| Fiches (client, appareil) | `clientSheet`, `devSheet` |
| Message WhatsApp du code | `function waText` |
| Sauvegarde et reprise | `function backupText`, `function mergeData` |
| Formulaires / boutons | `const FORMS=` / `const ACT=` (attribut `data-act`) |
| Lien avec Android | `window.taNative`, objet `NAT` |

Android (`android/app/src/main/java/com/thousandlabs/admin/`) : `MainActivity` (page, partage, caméra, fichiers), `Pont` (fonctions appelées par la page), `Empreinte`, `Veille` (notifications, toutes les heures), `MiseAJour`, `Reglages`.
Script Google : `stats/apps-script.gs` (version 3, universel : ne range et ne renvoie que des lignes).

## À chaque changement visible

1. `VERSION` et `NEWS`, et `GUIDE` si une fonction change.
2. `README.md`.
3. `CACHE` dans `sw.js` (nouvelle version du cache hors ligne).

Nouvelle appli vendue : `APPS`, `ID_PREFIX`, `PUB`, `SAPP`, et `NOMS` dans `Veille.kt`. Le script Google n'a pas à changer.

## Pièges connus

- Clés de stockage `tla_*` et `ta_*` : ne jamais les renommer, les données du vendeur y sont.
- Le site partage sa mémoire avec les autres applis Thousand Labs (même domaine) : les lignes de statistiques vont dans IndexedDB, pas dans localStorage.
- Les jours sont en heure GMT (celle de Dakar) côté script et côté page.
- `softRender` ne redessine jamais pendant une saisie : l'utiliser pour les actualisations automatiques.
- L'APK et le navigateur ne partagent pas leurs données : le passage se fait par « Tout sauvegarder ».
- Pas de verrouillage automatique : choix du vendeur.
- Interface en vouvoiement ; messages clients ScoreUp en tutoiement.

## Compilation et publication

- `main` : site par GitHub Pages ; APK par `.github/workflows/apk.yml`, publié dans Releases.
- Signature : secret GitHub `CLE_APK` (`motdepasse:fichier p12 en base64`). Sans lui, rien n'est publié. Ne jamais mettre la clé dans le dépôt. La perdre oblige à désinstaller puis réinstaller l'appli.
- `test/...` : compile et passe `EssaiTest` sur un téléphone virtuel, sans publier.
- `.github/verifier.mjs` contrôle la page à chaque envoi.
