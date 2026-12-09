# Lumio TV

Lumio TV est un **fork de [NuvioTV](https://github.com/NuvioMedia/NuvioTV)** (© les auteurs de NuvioTV), distribué sous la même licence **GNU GPL v3** (voir `LICENSE`).

Base : NuvioMedia/NuvioTV, commit `17f410a` (15 octobre 2026), mise à jour le 7 novembre 2026 avec la branche `dev` de NuvioTV (commit `fe5c314`, 6 novembre 2026) : passer l'intro par chapitres et Anime-Skip / AniSkip, mode nuit audio, synchronisation automatique des sous-titres, pastilles du lecteur, « Marquer comme vu » dans Reprendre, réglages HDR, mises à jour silencieuses et nombreuses corrections.

## Modifications apportées par Lumio
- Fiche : « Lire » pour Jellyfin, « Demander » sur un titre absent, et pour l'admin un bouton « Streaming » avec le choix de la qualité (cache TorBox / AllDebrid puis Wawacity, par le serveur Lumio). Bouton « Noter » (notes de la famille) retiré. Le streaming affiche son origine (Wawacity, TorBox, AllDebrid), propose 1080p ou 720p (plus de 4K) et porte une pastille verte / rouge selon l'état des services. Bouton « DL » (admin, affiché tout le temps) : choix 4K ou 1080p, puis d'un fichier Wawacity téléchargé par le serveur Lumio (Lumio Secour). « Streaming » seulement sur un titre absent du serveur. Menu « Streaming » : sources disponibles par qualité (TorBox, AllDebrid ou Wawacity par le serveur).
- Ancien : bouton « Lire » seul sur une fiche absente du serveur (à la place de « Demander » et de l'état du téléchargement) : le serveur Lumio cherche le titre dans le cache TorBox et renvoie un lien de lecture ; rien ne se télécharge tout seul, une demande est envoyée à l'admin qui la valide dans Lumio Auto. La position est envoyée au serveur Lumio et reprise depuis un autre appareil (ajout dans l'enregistrement de la progression du lecteur). Le bouton « Movix » (choix du fichier) est retiré : le serveur choisit tout seul.
- Épisodes (admin) : la fenêtre du streaming propose d'abord « Lire » quand l'épisode est sur le serveur (Jellyfin), puis 1080p / 4K ; les fiches d'animés sans identifiant TMDB envoient leur IMDb (Jellyfin) ou leur titre et leur année au serveur Lumio pour retrouver le titre.
- Confort à la télécommande : épisode suivant lancé tout seul et « Tu es toujours là ? » après un épisode entier sans toucher la télécommande (arrêt au bout d'une minute) ; dans le lecteur, haut = sous-titres, bas = épisodes (séries) ; touche micro / recherche de la télécommande → recherche à la voix ; fenêtre « Streaming » qui retient la dernière qualité choisie.
- « Regarder sur la TV » : un titre envoyé depuis l'appli Lumio du téléphone (même compte) par le serveur Lumio se lance tout seul sur la TV, à la même minute (vérifié toutes les 4 s quand l'appli est ouverte).
- Design Lumio : fenêtres (Streaming, Télécharger / Demander, options d'une chaîne) refaites en liste sobre sur fond assombri ; boutons de la fiche et menu latéral : focus blanc + texte noir, agrandissement léger ; « Streaming » aussi sur les séries ; « À demander » retiré des affiches des plateformes.
- TV en direct façon appli de chaîne : programme en cours de la chaîne sélectionnée en grand (image, horaire, progression, à suivre) et vignettes 16:9 avec l'image du programme, le logo et le temps restant (guide du serveur Lumio).
- Animation d'ouverture « L » (Lumio) avant chaque lecture, directe ou en streaming ; la vidéo attend la fin de l'animation.
- Onglet Twitch (compte admin) : lives des chaînes suivies, rediffusions enregistrées sur le serveur et rediffusions par chaîne (serveur Lumio). Menu latéral : le contenu se floute et s'assombrit progressivement à l'ouverture.
- Réglages : l'écran de paramètres de Nuvio est remplacé par celui de Lumio — pour l'admin, les onglets de Lumio Auto (Performance, Demandes, Seed, qBittorrent, Disques, Serveur, Lecture, Lumio Auto) ; pour tous, Application (mise à jour, affiches, accueil, état des serveurs).
- Accueil : en haut à droite, le nom du compte et l'écusson de rang sont remplacés par une icône « serveur » avec un point vert (en ligne) ou rouge (injoignable).
- Mise à jour NuvioTV de novembre 2026 : les choix de Lumio sont gardés (qualité d'origine sans bouton Sources, nom et textes Lumio) ; la « Watch party » de Nuvio reste inactive, ses services en ligne n'étant pas configurés.
- Nom, icônes, bannières et logos remplacés (Lumio TV). Les marques et logos Nuvio ne sont pas utilisés.
- Identifiant d'application `lol.wawanono.lumio.tv`, mises à jour depuis les Releases de `nono7444/lumio-tv`.
- Services en ligne de Nuvio (compte, soutiens, rapports) non configurés.
- Ajout des demandes de films et séries via le serveur Lumio (façon Seerr), avec le compte Jellyfin.
- Notes de la famille (1 à 10 étoiles) sur les fiches, partagées avec l'appli Lumio du téléphone.
- Relance de la recherche d'une demande en cours depuis la fiche.
- Bibliothèque : uniquement les bibliothèques du serveur Jellyfin.
- Lecture sur l'adresse locale de Jellyfin quand la TV est sur le réseau de la maison.
- Paramètres réduits à l'état des serveurs, la mise à jour, le thème et la personnalisation de l'accueil.
- Recherche et fiches via TMDB (clé fournie par le serveur Lumio), affiches TMDB (ou Better Posters au choix dans Paramètres → Lumio), notes de la famille sur les affiches.
- Addons Nuvio / Stremio : seulement leurs catalogues (rangées de l'accueil) ; la lecture vient uniquement de Jellyfin.
- Lecture toujours en qualité d'origine (pas de choix de qualité : la conversion prenait trop de processeur sur le serveur), bibliothèque en tuiles avec les sagas de Lumio, Live TV, connexion par QR code, décorations de saison, fond de l'accueil (Halloween, Noël), pas d'écran de démarrage, nom « lumio » dans le style de Nuvio (lettres reprises du logo Nuvio), profils de la famille (un compte Jellyfin chacun), passer l'intro via les segments Jellyfin, état des disques, liste « À voir », accueil épuré (Reprendre + Nouveautés par bibliothèque) et rangée de saison « Halloween » / « Noël ».
- Recherche simplifiée : une seule rangée d'affiches (films et séries TMDB mélangés), sans « Découvrir » ni catalogues ; la fiche propose Lire ou Demander.
- Sous-titres coupés au début de chaque lecture (on les active soi-même dans le lecteur).
- « Mon rang » : nom du compte et écusson du rang (dessiné pour Lumio) en haut de l'accueil ; on l'ouvre depuis cet écusson (plus d'onglet dans le menu), écran du classement avec points et progression.
- Fiche et demandes (admin) : bouton « DL » pour télécharger avec Lumio Secour (aussi sur une demande bloquée ou en échec) ; progression « Lumio Secour » dans les demandes quand Radarr / Sonarr ne répondent pas ou restent bloqués.
- « Plateformes » en rangée sur l'accueil (Netflix, Disney+, Prime Video, Apple TV+, Max, Canal+) : vignettes comme sur l'appli iPhone (carte sombre teintée de la couleur de la marque, icône officielle en couleur et nom), sorties mélangées (sur le serveur ou à demander) par date de sortie, la plus récente ou la plus ancienne d'abord.
- Pas de marque « vu » sur les affiches (elle reste dans la liste des épisodes).
- Optimisations pour les box TV : images du serveur à la taille de l'écran, pas d'agrandissement du fond au focus par défaut, décorations fixes (accueil seulement), notes chargées une seule fois.
- Décorations de saison et rangée de saison qui suivent le thème choisi (Aucun, Selon la saison, Halloween, Noël).
- Accueil sans rond de chargement ni animation d'apparition, affiché dès la première rangée prête (sans attendre les catalogues lents) ; fond décodé hors du fil principal, notes et rang chargés après l'accueil ; « À voir » en affiches plus petites.
- Icône et bannière de l'appli redessinées pour Lumio, en verre translucide façon iOS 26 (« Lumio TV »), bords arrondis (les logos de saison automatiques ont été retirés : ils faisaient disparaître l'appli de certains lanceurs, dont celui de la box Freebox).

- Thème : celui de NuvioTV de base (plus de choix de thème, de police ni de fond ; plus de décorations, fond ni rangée de saison).
- Plus d'onglet « Demandes » dans le menu : on demande depuis la fiche, et le serveur Lumio (Lumio Auto) cherche et télécharge en arrière-plan ; la fiche montre la recherche puis le téléchargement. Rien d'administration sur la TV (plus de bouton « DL »).
- Après « Demander », la fiche suit le téléchargement en direct (pourcentage toutes les 5 s, puis « Ajout dans la bibliothèque… ») et le bouton « Lire » remplace la barre dès que le titre est dans Jellyfin (le cache des recherches de serveur est vidé à ce moment-là).
- « Plateformes » (Netflix, Disney+…) juste sous « Reprendre » sur l'accueil.

Le code source complet est disponible dans ce dépôt, conformément à la GPL v3.
- « Reprendre » synchronisé avec le téléphone : la TV relit les lectures en cours de Jellyfin (toutes les minutes et au changement de profil, `LumioResumeSync`) et reprend au même endroit ; un titre terminé ou remis à zéro sur un autre appareil sort de « Reprendre » ; l'import de la position et des « vu » de Jellyfin est toujours actif.
- Bibliothèques Jellyfin relues au démarrage puis toutes les 30 minutes : une nouvelle bibliothèque (par exemple « 4K ») apparaît sans réglage.
- Fréquence d'image calée sur le film (24 i/s, 25, 50…) activée par défaut au début de la lecture, pour éviter les micro-saccades (surtout en 4K).
- Adaptation de la résolution activée par défaut, uniquement vers le haut : un film 4K fait passer la TV en 4K même si la box est réglée en 1080p (`FrameRateUtils`, `PlayerSettingsDataStore`).
- Streaming : LooStream (intégré au serveur Lumio) en priorité, puis les caches ; sources cherchées dès l'affichage de la fiche pour un menu et une lecture immédiats ; origine affichée (« LooStream · site »).
- « Streaming » aussi sur un titre déjà sur le serveur ; le streaming n'envoie plus de demande (c'est le rôle de « Demander »). Recherche tolérante aux fautes d'orthographe (faite par le serveur Lumio).
- « Streaming » sur toutes les fiches, y compris celles ouvertes depuis la bibliothèque Jellyfin.
- Menu « Streaming » d'une série : choix de la saison et de l'épisode.
- Titre absent : un seul bouton « Lire » (streaming par le cache TorBox / AllDebrid, et le titre est demandé en même temps) ; plus de bouton Streaming sur un titre déjà sur le serveur.
- Nouvel onglet « Calendrier » : radar des sorties VOD d'amtVOD (disponible, sortie confirmée, au cinéma), lu par le serveur Lumio.
- Fréquence d'images : pas de changement de mode qui ferait passer un film 4K en 1080p (box qui n'annonce que ses modes 1080p) ni de mode « à peu près » (50 Hz pour du 23,976 i/s).
- Titre absent : retour du bouton « Demander » ; pour un film, il cherche d'abord un streaming prêt (cache) et le lance, la demande partant avec ; sinon la demande comme avant.
- « Demander » sur un film absent : si un streaming est prêt, choix entre « Regarder maintenant » (la demande part avec) et « Seulement demander » ; plus de lecture imposée pour faire une demande (fichier LumioRequestButton.kt).
- Plus de streaming : sur un titre absent du serveur, « Télécharger » s'il est déjà sorti, sinon « Demander » avec la date de sortie (cinéma ou numérique) sous le bouton, d'après le calendrier puis TMDB (route /api/release du serveur Lumio) ; « Lire » quand le titre est sur le serveur (fichiers LumioRequestButton.kt, LumioClient.kt, HeroSection.kt).
- Fluidité : bandes-annonces automatiques coupées par défaut sur les fiches (réactivables dans les réglages), synchro « Reprendre » toutes les 3 min au lieu de chaque minute, pastille serveur toutes les 5 min, images des tuiles de bibliothèque plus légères (fichiers TrailerSettingsDataStore.kt, LumioResumeSync.kt, LumioRank.kt, LumioLibraryTiles.kt).
- Séries en cours : les épisodes annoncés sur TMDB mais pas encore sur le serveur s'affichent grisés après le dernier épisode (et la saison qui démarre), avec « Sortie le … » à la place de « Indisponible » ; ils ne se lancent pas (fichiers MetaDetailsViewModel.kt, EpisodesSection.kt).
- Fiche : bouton « DL » (téléchargement direct Lumio Secour) retiré ; il reste « Lire », « Télécharger » ou « Demander » (fichier HeroSection.kt).
- Icône, bannière et logo de démarrage : ceux de NuvioTV d'origine, avec « NUVIO TV » (toutes les variantes de couleur et de saison) (dossiers res/mipmap-*, res/drawable-nodpi).
- Accueil instantané : une copie des rangées de l'accueil est gardée sur la box (fichier LumioHomeSnapshot.kt, propre à Lumio) et affichée dès le lancement, puis chaque rangée est remplacée par la version fraîche de Jellyfin (branché dans HomeViewModelCatalogPipeline.kt).
- Fluidité : défilement vertical (monter / descendre d'une rangée) bien plus rapide, ressort plus ferme en mode Lumio (NuvioScrollDefaults.kt).
- Logo et bannière : triangle Nuvio avec « lumio TV » (res/drawable-nodpi/app_logo_wordmark*.png, res/mipmap-xhdpi/banner*.png).
- Live TV : un message d'erreur n'affiche plus jamais l'adresse de la liste (elle contient les identifiants IPTV) (LumioLiveScreen.kt).
- Live TV : sources et chaînes gardées sur la box et affichées tout de suite, mises à jour en arrière-plan ; catégories du serveur Lumio dans son ordre (LumioLiveScreen.kt).
- Live TV : la liste du serveur Lumio (avec la catégorie « Matchs du jour ») est rafraîchie toutes les 30 min en arrière-plan (LumioLiveScreen.kt).
- Live TV : animation de mise en réserve (spinner façon Google + progression en quatre couleurs) avant d'ouvrir une chaîne du serveur Lumio (LumioGoogleSpinner.kt, LumioLiveScreen.kt) — code original Lumio.
- Live TV : « Matchs du jour » affiché en liste lisible (heure ou score en direct, équipes avec logos, compétition, chaînes à choisir) au lieu de vignettes (LumioMatchList.kt, LumioLiveScreen.kt, LumioClient.kt) — code original Lumio.
- Live TV façon IPTV Deck : les versions d'une chaîne (4K, FHD, HD) réunies en une seule tuile (OK = Full HD), appui long pour choisir la qualité ou gérer les favoris ; plus de catégorie « Matchs du jour » (fichiers LumioLiveScreen.kt, LumioWarm.kt).
- Nouvel onglet « Matchs » dans le menu : tous les sports du jour (foot, rugby, tennis, F1, basket, UFC…), en direct puis par compétition, équipes favorites choisies sur la TV et mises en tête (fichiers LumioMatchList.kt, Screen.kt, NuvioNavHost.kt, MainActivity.kt, LumioClient.kt).
- Menu allégé : « Matchs » n'est plus un onglet du menu, il est dans « Live TV » (boutons Chaînes / Matchs en haut) (fichiers LumioLiveScreen.kt, LumioMatchList.kt, MainActivity.kt).
- Séries absentes de Jellyfin : flux « Lumio · streaming » demandé au serveur Lumio (TorBox, AllDebrid, WAStream), sans téléchargement, avec reprise de la position (fichiers StreamRepositoryImpl.kt, LumioClient.kt).
- Fiche d'une série absente de Jellyfin : « Lire » en streaming par défaut, « Télécharger la série » en bouton secondaire (fichiers HeroSection.kt, LumioRequestButton.kt).
- Fiche d'une série en streaming : l'épisode à lire est préparé sur le serveur Lumio dès l'ouverture, pour un démarrage quasi immédiat (fichiers HeroSection.kt, LumioClient.kt).
- Séries jamais demandées sur le disque : toujours lues en streaming par le serveur Lumio, même si Jellyfin garde une trace d'anciens fichiers (nouveau fichier LumioStreamFirst.kt ; fichiers StreamRepositoryImpl.kt, HeroSection.kt, LumioRequestButton.kt).
- Streaming retiré (3 déc. 2026) : séries lues depuis Jellyfin seulement, sinon « Télécharger » / « Demander » (LumioRequestButton.kt, StreamRepositoryImpl.kt, PlaybackAvailability.kt).
- Streaming (compte admin) : sources « Lumio · streaming 1080p » et « 4K » pour films et séries, même si le titre est sur Jellyfin (nouveau LumioStreamAccess.kt ; StreamRepositoryImpl.kt, LumioStreamSession).
- Fiche (compte admin) : bouton « Streaming » toujours visible, qui ouvre les sources Lumio 1080p / 4K (HeroSection.kt, LumioStreamAccess.kt).
- Streaming (compte admin) : fenêtre « Streaming » → choix 1080p / 4K → liste des sources (TorBox, AllDebrid, WAStream) à choisir ; pour les séries, depuis chaque épisode. Sources auto retirées (LumioStreamPicker.kt, LumioClient.kt, HeroSection.kt, MetaDetailsScreen.kt, NuvioNavHost.kt, StreamRepositoryImpl.kt).
- À voir : filtres « Animés » et « Dessins animés » (genre donné par le serveur Lumio 3.190.0). Fenêtre Streaming épurée : chaque lien = qualité, langue, TorBox ou AllDebrid (LumioWatchlistScreen.kt, LumioStreamPicker.kt, LumioClient.kt).
- Watch Party Lumio (8 déc. 2026) : la salle « Regarder ensemble » passe par le serveur Lumio (3.192.0) au lieu de Supabase et des comptes Nuvio ; lecture synchronisée des titres Jellyfin entre TV, aucun lien de flux ni jeton partagé. Entrée « Regarder ensemble » dans le menu (PartyApi.kt, PartyChannel.kt, PartyRepository.kt, LumioClient.kt, MainActivity.kt).
- Live TV (8 déc. 2026) : garde-fou anti-image figée — si la lecture ou l'image ne bouge plus (sans pause), la chaîne est rouverte toute seule (PlayerRuntimeControllerLumioLive.kt, PlayerRuntimeController.kt).
- Menu de gauche (8 déc. 2026) : Accueil, Recherche, Bibliothèque, À voir, puis sous-menu « Plus » (Live TV, Twitch, Calendrier, Réglages) ; liste en haut et défilable (plus de chevauchement avec le logo) ; panneau sombre uni et flou logiciel du contenu sous Android 11 et moins. Watch Party retirée du menu : « Rejoindre avec un code » dans le panneau Watch Party du lecteur (MainActivity.kt, ModernSidebarBlurPanel.kt, LumioSoftBlur.kt, PartyPanel.kt, PlayerScreen.kt, NuvioNavHost.kt).
- Menu de gauche classique (celui par défaut) : même sous-menu « Plus » qui s'ouvre sur place, liste sous le logo, fond sombre et flou progressif du contenu — ces changements n'avaient été faits que sur le menu « moderne » (MainActivity.kt).
- Plateformes (9 déc. 2026) : page refaite — en-tête aux couleurs de la marque (icône, nom, compte, tri Récents/Anciens), petites icônes pour changer de plateforme, rangées « Sur ton serveur » et « À demander », focus sur la première affiche. « Animés » devient « Séries anime » (LumioPlatformsScreen.kt, LumioWatchlistScreen.kt).
- Réglages (9 déc. 2026) : rubrique « Propositions » (admin) — dernières sorties des plateformes pas encore sur le serveur, en affiches ; « Voir la fiche » ou « Pas intéressé » (LumioSettingsScreen.kt, NuvioNavHost.kt).
- Fréquence d'image (9 déc. 2026) : désactivée par défaut (le changement de mode coupait l'image 1 à 2 s au lancement) ; interrupteur « Adapter la fréquence d'image au film » dans Réglages → Application (PlayerSettingsDataStore.kt, LumioSettingsContent.kt, LumioClient.kt).
- Live TV (9 déc. 2026) : à la maison, la chaîne est lue directement sur le serveur (adresse locale donnée par le serveur 3.196.0) au lieu de passer par internet (LumioLan.kt, LumioWarm.kt).
- Streaming (9 déc. 2026) : le catalogue à la demande de l'abonnement IPTV (serveur 3.201.0) passe en premier ; trouvé dans la qualité demandée → lecture directe, sinon TorBox / AllDebrid comme avant (LumioStreamPicker.kt, LumioClient.kt).
- Choix des sources (9 déc. 2026) : plantage sur « Autre qualité » corrigé (liste figée pendant le changement) ; le sous-titre dit ce qu'a donné l'abonnement IPTV (LumioStreamPicker.kt, LumioClient.kt).
- Streaming (9 déc. 2026) : à la maison, les lectures par le serveur (abonnement IPTV, AllDebrid relayé) passent par son adresse locale (LumioLan.kt, LumioStreamPicker.kt).
