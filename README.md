# TVSausage

Lecteur IPTV pour Android TV (pensé pour la NVIDIA Shield), piloté entièrement à la télécommande.
L'application ne fournit aucun contenu : elle lit les playlists **M3U** et les comptes
**Xtream Codes** que tu lui donnes.

## Installer sur la Shield

1. Récupère l'APK :
   - onglet **Actions** du dépôt → dernier run « Build APK » → artefact `TVSausage-apk` ;
   - ou onglet **Releases** pour les versions taguées `v*`.
2. Sur la Shield : *Paramètres → Préférences de l'appareil → Sécurité et restrictions →
   Sources inconnues*, et autorise l'app qui servira à installer (ex. « Downloader » ou
   « Send Files to TV »).
3. Ou depuis un PC, avec le débogage réseau activé sur la Shield
   (*Préférences de l'appareil → Options pour les développeurs → Débogage réseau*) :

   ```bash
   adb connect <ip-de-la-shield>:5555
   ```

   ```bash
   adb install -r TVSausage-0.1.X.apk
   ```

Tous les APK sont signés avec la même clé (`keystore/tvsausage-sideload.jks`, réservée au
sideload) : une nouvelle version s'installe par-dessus l'ancienne sans perdre les réglages.

## Utilisation

| Où | Touche | Action |
|---|---|---|
| Liste des chaînes | ▲▼ sur les groupes | change de groupe |
| Liste des chaînes | ▲▼ sur les chaînes | aperçu vidéo + programme en cours, résumé et suite |
| Liste des chaînes | OK | plein écran (sans relancer le flux) |
| Liste des chaînes | appui long OK | ajoute / retire des favoris |
| Lecteur | ▲▼ (ou CH+/CH−) | zapping |
| Lecteur | ◀ | liste des chaînes |
| Lecteur | ▶ | format d'image, piste audio, sous-titres |
| Lecteur | OK | bandeau d'infos |
| Lecteur | Retour | ferme le panneau, puis revient à la liste |
| Films / Séries | ▲▼◀▶ sur les affiches | résumé, année, note et genre en haut |
| Films / Séries | OK | fiche détaillée (résumé, casting, saisons, épisodes) |
| Lecteur films | OK / ◀▶ | contrôles, avance / retour ; l'épisode suivant s'enchaîne |

Une playlist de démo (chaînes publiques françaises d'[iptv-org](https://github.com/iptv-org/iptv))
peut être ajoutée depuis l'écran d'accueil pour tester.

## Développement

- Kotlin, Jetpack Compose for TV, Media3/ExoPlayer, Room, OkHttp.
- `minSdk 24`, `targetSdk 35`. Langues : français et anglais (choix dans *Paramètres*).

```bash
./gradlew testDebugUnitTest lintDebug assembleRelease
```

L'APK est produit dans `app/build/outputs/apk/release/`.

## Feuille de route

- [x] **Phase 0** : projet, CI, APK signé
- [x] **Phase 1** : playlists M3U / Xtream, groupes, favoris, lecteur avec zapping rapide
- [x] **Phase 2a** : EPG (XMLTV, et EPG courte Xtream en repli), en cours / ensuite, aperçu vidéo dans la liste
- [ ] **Phase 2b** : grille TV complète, catch-up / replay
- [x] **Phase 3** : films et séries (Xtream et M3U), affiches, résumés, saisons, reprise de lecture
- [ ] **Phase 3b** : recherche globale, résumés TMDB pour les playlists M3U
- [ ] **Phase 4** : contrôle parental, réglages du lecteur (user-agent, tampon), sauvegarde
- [ ] **Phase 5** : profils de démarrage, mesures de fluidité sur Shield
