<p align="center">
  <img src="docs/banner.png" alt="TVSausage" width="640">
</p>

<p align="center">
  <b>Lecteur IPTV pour Android TV et téléphone Android.</b><br>
  Chaînes en direct avec guide des programmes, films et séries, dans une interface « Tropical Noir ».
</p>

<p align="center">
  <a href="https://github.com/BuBBleTAK/TVSausage/releases/latest/download/TVSausage.apk"><b>⬇ Télécharger la dernière version stable</b></a>
  &nbsp;·&nbsp;
  <a href="https://github.com/BuBBleTAK/TVSausage/releases/latest">Notes de version</a>
</p>

---

## Le projet

TVSausage lit **tes propres sources IPTV** : une playlist **M3U** (avec son guide XMLTV) ou
un compte **Xtream Codes**. L'application ne fournit aucun contenu, aucune chaîne, aucun
abonnement : elle se contente de lire ce que tu lui donnes, à toi d'utiliser des sources légales.

Un seul APK pour tous les appareils : au lancement, l'app détecte si elle tourne sur une **TV**
(interface pensée pour la télécommande, testée sur NVIDIA Shield) ou sur un **téléphone**
(interface tactile, testée au format Pixel 8 Pro).

**Ce qu'elle sait faire**

- **TV en direct** : chaînes rangées par groupes, programme en cours et suivant avec résumé
  (guide XMLTV ou EPG Xtream), aperçu vidéo dans la liste, zapping rapide, favoris.
- **Films et séries** : affiches, notes, résumés, casting, saisons et épisodes, reprise de
  lecture là où tu t'étais arrêté, épisode suivant enchaîné automatiquement, favoris.
- **Recherche** par titre dans les films et les séries (accents et majuscules ignorés).
- **Pistes audio et sous-titres** au choix, dans tous les lecteurs.
- **Actualisation automatique** des playlists (toutes les 24 h) et du guide (toutes les 12 h).
- **Plusieurs playlists**, interface en **français** ou en **anglais**.

## Télécharger

La dernière version stable se trouve dans les
[Releases](https://github.com/BuBBleTAK/TVSausage/releases/latest) du dépôt.
Lien direct, qui pointe toujours sur la dernière version :

```text
https://github.com/BuBBleTAK/TVSausage/releases/latest/download/TVSausage.apk
```

Chaque mise à jour s'installe par-dessus la précédente, sans rien perdre : playlists,
favoris et reprises de lecture sont conservés.

## Installer

### Sur Android TV / NVIDIA Shield

L'app n'est pas sur le Play Store : elle s'installe « à la main » (sideload).

**Avec l'app Downloader** (le plus simple, tout se fait à la télécommande)

1. Installe **Downloader** (by AFTVnews) depuis le Play Store de la TV.
2. Autorise-la à installer des applications :
   *Paramètres → Préférences de l'appareil → Sécurité et restrictions → Sources inconnues →
   Downloader*.
3. Dans Downloader, saisis le lien direct ci-dessus, télécharge, puis choisis **Installer**.

**Depuis un ordinateur, avec adb**

1. Sur la TV, active le débogage réseau :
   *Préférences de l'appareil → À propos → appuie 7 fois sur « Build »*, puis
   *Options pour les développeurs → Débogage réseau*.
2. Sur l'ordinateur, connecte-toi à la TV (son adresse IP est dans les paramètres réseau) :

   ```bash
   adb connect <ip-de-la-tv>:5555
   ```

3. Installe l'APK téléchargé :

   ```bash
   adb install -r TVSausage.apk
   ```

TVSausage apparaît ensuite dans la rangée des applications de l'écran d'accueil.

### Sur téléphone Android

1. Ouvre le lien direct ci-dessus dans le navigateur du téléphone.
2. Ouvre le fichier téléchargé. La première fois, Android demande d'autoriser l'installation
   d'applications inconnues pour le navigateur (ou l'app Fichiers) : accepte, puis **Installer**.

Android 7.0 minimum.

## Premiers pas

Au premier lancement, ajoute une source :

- **Playlist M3U** : l'adresse de la playlist et, si besoin, celle du guide XMLTV
  (souvent déjà indiquée dans la playlist).
- **Xtream Codes** : l'adresse du serveur, ton identifiant et ton mot de passe.

Pour essayer sans abonnement, l'écran d'accueil propose une **playlist de démonstration**
(chaînes publiques françaises d'[iptv-org](https://github.com/iptv-org/iptv)).

## Utilisation

### À la télécommande (TV)

| Où | Touche | Action |
|---|---|---|
| Menu de gauche | OK sur TV, Films ou Séries | ouvre la section, sélection sur le premier élément |
| Listes | ◀ | ouvre les groupes, puis le menu |
| Chaînes | OK | lance l'aperçu ; OK à nouveau ou ▶ : plein écran |
| Chaînes, affiches | OK maintenu | ajoute / retire des favoris |
| Films / Séries | ▲ sur la première rangée | recherche |
| Lecteur TV | ▲▼ (ou CH+ / CH−) | chaîne précédente / suivante |
| Lecteur TV | ◀ | liste des chaînes avec le programme en cours et son résumé |
| Lecteur TV | OK, ▶ ou Menu | commandes : pause, chaînes, audio, sous-titres, favori |
| Lecteur films | OK | pause / lecture |
| Lecteur films | ◀ ▶ | recule / avance de 10 s |
| Lecteur films | ▲ / ▼ | barre de progression / commandes |
| Partout | Retour | ferme ce qui est ouvert, sinon revient en arrière |

### Au doigt (téléphone)

- Onglets en bas : **TV**, **Films**, **Séries**, **Réglages** ; recherche et actualisation en haut.
- Un appui ouvre une chaîne ou une fiche ; un **appui long** ajoute ou retire des favoris.
- Les lecteurs passent en plein écran paysage :
  - un appui affiche ou masque les commandes ;
  - **lecteur TV** : glisser vers le haut ou le bas pour changer de chaîne ;
  - **lecteur films** : double appui à gauche ou à droite pour reculer ou avancer de 10 s, barre
    de progression à faire glisser.

## Développement

- Kotlin, Jetpack Compose (Compose for TV et Material 3), Media3 / ExoPlayer, Room, OkHttp, Coil.
- `minSdk 24`, `targetSdk 35`.
- Tests unitaires, d'intégration (faux serveur Xtream) et captures d'écran Robolectric, au
  format TV 1080p et Pixel 8 Pro.

```bash
./gradlew testDebugUnitTest lintDebug assembleRelease
```

L'APK est produit dans `app/build/outputs/apk/release/`. La CI GitHub Actions construit et teste
chaque commit (l'APK est disponible en artefact du run) ; un tag `v*` publie une release.

Tous les APK sont signés avec la même clé, réservée au sideload
(`keystore/tvsausage-sideload.jks`) : c'est ce qui permet d'installer chaque version par-dessus
la précédente.

Polices embarquées : Anton et Inter, sous licence SIL Open Font License
(voir [THIRD_PARTY_FONTS.md](THIRD_PARTY_FONTS.md)).
