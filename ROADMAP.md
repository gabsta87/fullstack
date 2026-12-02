# Roadmap Venus

Source unique des tâches (remplace les anciens `front/TODO` et `serv/TODO`). Conventions : voir `CLAUDE.md`.
Cocher `[x]` quand c'est mergé dans `master`.

---

> Modèle économique : le site loue aux annonceurs la mise en ligne de leur annonce. Il ne gère jamais les rendez-vous ni les échanges entre visiteurs et annonceurs.

## 1. Prêt — petites corrections (commits isolés)

Branche suggérée : `fix/batch-1` (un commit par ligne, merge groupé).

Branche du onzième lot : `fix/batch-11`.

- [x] front : en supprimant le message concernant la limite des 18 ans, les admins ont une chance de détecter les annonces illégales : le message qui prévenait l'annonceur est désactivé — *plus aucun message sous la date de naissance d'un mineur (le profil reste invisible sans explication ; la raison « mineur » n'est visible que des admins)*
- [x] front : profil mineur mieux visible pour les admins, et filtre des profils — *ligne en fond rouge et date de naissance en rouge gras ; nouvelle liste « Filtrer par état » à côté du filtre de rôle : moins de 18 ans, signalés (signalements en attente), bannis, bloqués, masqués, profil incomplet, certification à traiter, certification refusée ; le badge rouge des mineurs sur l'onglet Utilisateurs applique le filtre « moins de 18 ans »*
- [x] front : la colonne certification du admin-dashboard propose un lien pour ouvrir la certification, et les certifications refusées se vérifient — *bouton bouclier (orange quand une action est requise) dès qu'une photo existe : une demande en attente s'ouvre en modération (verrouillée comme dans l'onglet Certifications) ; une demande certifiée ou refusée s'ouvre en lecture seule (photo, code attendu, autres photos, état, date et motif du refus) ; aucun nouvel endpoint, le profil privé admin contient déjà la demande*

Branche du dixième lot : `fix/batch-10`.

- [x] serv : **trouvé en testant l'annuaire** — Hibernate crée les champs enum en colonnes `ENUM` MySQL et `ddl-auto: update` n'y ajoute jamais les nouvelles valeurs (enregistrer une valeur ajoutée côté Java donnait une erreur 500) — *toutes les colonnes enum (17 : réglages, statuts, langues, apparence, abonnement…) passent en VARCHAR (`@JdbcTypeCode(SqlTypes.VARCHAR)`) ; Hibernate convertit les colonnes existantes au démarrage, vérifié sur MySQL : données et nullabilité conservées*
- [x] front : bug graphique du bord rouge pour marquer une région non-validée sur profile-management — *le cadre entourait toute la colonne (décalé, autour des deux champs) : seul le champ Région est maintenant bordé de rouge, comme les autres champs*
- [x] front+serv : bug avec le champ date de naissance — *la date partait au serveur à chaque frappe (une année en cours de saisie, « 0002 », était refusée et le champ réinitialisé) : elle n'est plus envoyée qu'à la sortie du champ, après vérification (date complète, passée, moins de 120 ans), et un message explique une date invalide ; saisie au clavier possible. Le calendrier est limité aux dates d'une personne majeure (plus de dates futures). Une date de moins de 18 ans ne verrouille ni ne bannit plus le compte (d'où le 401) : le profil reste invisible, un message invite à corriger, un événement `SECURITY` est journalisé et les admins voient le nombre de mineurs (badge rouge sur l'onglet Utilisateurs et dans le badge du Dashboard, jusqu'à correction ou bannissement)*

Branche du neuvième lot : `fix/batch-9`.

- [x] front : admin dashboard — sur l'onglet Signalements, le badge rouge répétait le nombre de l'onglet — *un seul nombre, en rouge tant que des signalements attendent (comme Certifications et Messages)*
- [x] serv+front : empêcher la création de zones qui existent déjà — *refusé (409, message dans les 9 langues) si une région du même nom existe sous le même parent, sans tenir compte des majuscules ni des espaces autour ; aussi au renommage et au déplacement. Le même nom reste possible sous deux parents différents (« Centre » dans deux villes)*
- [x] serv+front : empêcher la création de services qui existent déjà — *le refus existait mais dépendait de la base (MySQL ignore les majuscules, pas les tests) : comparaison sans tenir compte des majuscules, à la création et au renommage ; message clair au lieu de « impossible de créer »*

Branche du huitième lot : `fix/batch-8`.

- [x] serv+front : bug sur les signalements (ils n'apparaissent plus chez les admins) — *un visiteur dont le signalement avait été classé ne pouvait plus jamais signaler ce profil : le serveur refusait (409) et la page cachait l'erreur, donc rien n'arrivait chez les admins. Un nouveau signalement rouvre maintenant l'ancien (nouveau motif, « à traiter », nouvelle date ; le texte classé reste dans le journal) ; les admins sont prévenus en direct ; la page affiche une erreur si l'envoi échoue, et annuler ne dit plus « motif obligatoire »*
- [x] front : sur la page Profile, afficher bien visible si le profil est certifié — *pastille verte « Profil certifié » sous le nom (bulle explicative au survol), seulement tant que la certification est valide ; le profil public n'envoyait pas cette information (corrigé côté serveur, testé avec les certifications valides et expirées)*
- [x] front : profile management (sur mobile), inverser photo de profil et zone de dépôt — *sur téléphone : zone de dépôt d'abord, puis la photo de profil en ligne compacte juste au-dessus de la liste des photos*
- [x] front : modale du texte légal d'accueil, drapeaux pour lire le texte dans sa langue — *un drapeau change aussi la langue du site (titre et boutons suivent) ; l'acceptation est enregistrée pour le texte affiché*
- [x] docker : **trouvé en vérifiant** — après un déploiement, le navigateur pouvait garder l'ancienne version du site (aucune règle de cache sur `index.html`). nginx : `index.html` et les fichiers comme les traductions toujours revalidés, fichiers JS/CSS (nom avec empreinte) gardés un an

Branche du septième lot : `fix/batch-7`.

- [x] front : si photos et vidéos sont mélangés sur Profile, il faut mettre le titre à média — *le titre suit le contenu : « Photos », « Vidéos », ou « Médias » quand les deux sont présents (9 langues)*

Branche du sixième lot : `fix/batch-6`.

- [x] front : admin dashboard : on devrait réutiliser le code couleurs des toolbars de account et profile-management, au lieu de tout avoir en blanc avec un sous-lignage. — *les onglets reprennent le style de Compte et Gestion du profil (pastilles sur fond teinté), en gardant le texte sans majuscules et les nombres*
- [x] front : admin dashboard : dans les logs, ce serait mieux de voir l'email du compte ciblé. d'autre part, si la cible est un annonceur, on pourrait directement mettre le lien vers le profil. Ceci dit, l'information est en double. car on a déjà ça dans cible. En tout cas il faut un lien vers la cible. — *la cible est un lien : une annonceuse ouvre son profil (avec le bloc de modération), un autre compte ouvre la table utilisateurs filtrée sur son e-mail ; l'e-mail est affiché sous le nom*
- [x] front : admin dashboard : quand un signalement est classé, dans le journal admin on ne voit pas le texte du signalement qui a été classé. Si ces signalements ne sont pas effacés, et gardés en base, on pourrait peut-être ajouter un onglet de tri dans signalements pour pouvoir consulter ces signalements classés. Et du coup depuis le journal on devrait pouvoir cliquer sur l'objet pour aller dans l'onglet des signalements avec le tri nécessaire pour le voir. Ou alors cliquer sur le signalement classé devrait permettre d'en voir le texte. Par contre l'onglet signalements regroupe par annonceur. Il faudrait soit un 2ème tableau pour voir tous les signalements sans les regrouper, soit un dropdown menu pour choisir quel tableau afficher. Le titre pourrait faire office de Sélecteur. Annonceurs signalés / Tous les signalements (et dans le 2ème cas, on peut filtrer ceux classés, ceux en cours...) — *les signalements classés restent en base : le titre de l'onglet est un sélecteur « Annonceurs signalés » / « Tous les signalements » ; la 2e vue liste chaque signalement (date, annonceur, auteur, statut, motif), filtrable par statut et par texte, triable. Le journal garde le texte et le n° du signalement classé, avec un lien « Voir le signalement #n » qui ouvre cette vue sur lui. Les profils dont tous les signalements sont classés disparaissaient du résumé : corrigé*
- [x] front : j'ai installé ffmpg pour un autre usage avec la commande brew install yt-dlp ffmpeg donc on peut intégrer la compression vidéo en mode dev maintenant j'imagine. — *ffmpeg 9.1 de Homebrew est utilisé en dev : `application-dev.properties` (local) passe à `media.video.engine=ffmpeg` avec les chemins absolus (un IDE ne voit pas toujours le PATH de Homebrew). Les 3 tests ffmpeg tournent maintenant aussi sur le Mac. Le mode passthrough reste disponible, documenté dans `application-example.properties`*
- [x] front : Lors d'une demande de certification, le code ne s'affiche pas dans la fenêtre. — *deux causes : à la première demande, le serveur ne sauvegardait pas la demande (donc aucun code renvoyé dans la demande), et la fenêtre s'ouvrait avec le profil d'avant la demande. Corrigé des deux côtés ; en plus, un renouvellement donne maintenant le nouveau code aux admins (ils comparaient la photo avec l'ancien)*
- [x] serv : erreur chaque nuit à 3 h sur le staging (logs du NAS) — *la purge des liens de réinitialisation de mot de passe expirés passait une date du mauvais type : elle échouait depuis toujours, les liens expirés s'accumulaient. Corrigé et testé*

Branche du cinquième lot : `fix/batch-5`.

- [x] front : sur la page profile, il faudrait que chaque avis apparaisse comme indépendant, en marquant une petite séparation — *chaque avis est une petite carte*
- [x] front : admin dashboard — *fait :*
  - [x] laissons tomber d'afficher l'action sous forme de badge, ça ne sert à rien — *texte simple*
  - [x] la fin de la date chevauche le début de l'adresse email du modérateur — *colonne date plus large ; les cellules n'avaient aucune marge (pas de thème PrimeNG), ajoutée pour toutes les tables admin*
  - [x] il faudrait pouvoir cliquer sur les colonnes pour trier — *date, modérateur, action, cible*
  - [x] dans la userlist, la date et le role sont collés l'un à l'autre — *même cause, corrigé*
  - [x] dans la userlist, en-têtes cliquables comme des boutons — *les en-têtes triables sont des boutons, les autres restent du texte ; l'icône ↑↓ a disparu, une flèche n'apparaît que sur la colonne triée*
- [x] front : les visiteurs doivent pouvoir modifier leur pseudo sous l'onglet compte — *sans mot de passe ; vide = nouveau pseudo automatique. **Ajouté** : un visiteur ne peut pas prendre le nom d'un autre compte (majuscules ignorées), sinon il pourrait signer des avis au nom d'un autre visiteur ou d'une annonceuse*
- [x] le changement d'ordre des photos dans profile-management ne le change pas sur profile — *le profil public recevait les photos dans l'ordre de la base : elles sont maintenant toujours triées par l'ordre choisi (vidéos aussi). Le décalage « en colonne » venait de l'emplacement fantôme pendant le glisser, qui prenait toute la ligne : il a maintenant la taille d'une photo. Aucune requête n'est envoyée avant de relâcher la photo (c'était déjà le cas)*
  - [x] traitement vidéo en local — *ffmpeg reste dans l'image Docker (la stack locale traite donc les vidéos comme sur le NAS). Pour un backend lancé directement sur le Mac (`bootRun`, profil dev), `media.video.engine=passthrough` (déjà mis dans ton `application-dev.properties`, non versionné) publie la vidéo telle quelle avec une miniature unie : tout le cycle se teste sans installer ffmpeg. Refusé au démarrage sous le profil `prod`*
- [x] on constate sur profile-management qu'il y a des warnings — *corrigés : NG0956 (boucles suivies par objet au lieu de l'id : tout le DOM était recréé à chaque rafraîchissement ; corrigé partout dans l'application) et « non-passive touchstart » (gestionnaire inutile sur le bouton supprimer)*
- [x] ci : le test de certification échouait sur Linux (horloge en nanosecondes, base en microsecondes) — *le push précédent n'a donc pas été déployé ; corrigé, et toute la suite passe dans un conteneur Linux avec ffmpeg comme la CI*

Branche du quatrième lot : `fix/batch-4`.

- [x] front : sur la page Account, le titre Mes commentaires doit disparaitre, puisqu'il fait doublon avec l'onglet. on peut centrer les commentaires au milieu de la page — *fait (`fix/batch-4`)*
- [x] front : dans profile-management et profile, les langues maitrisées  doivent être triées en commençant par les mieux maitrisées par l'annonceur — *fait (`fix/batch-4`) ; à niveau égal, l'ordre d'ajout est gardé*
- [x] global : du coup la limite de 50 Mo ne s'applique que pour les photos, correct ? je pensais faire une limite globale par compte, pour que les annonceurs gèrent eux-même la répartition entre photos et vidéos. 
  - RÉPONSE : non, c'était déjà une limite globale par compte : photos et vidéos partagent le même quota (fichiers réellement sur le disque, vidéos ré-encodées comprises). Elle est maintenant réglable par les admins (`STORAGE_LIMIT_MB`, onglet Administration, `feat/admin-settings`)
- [x] front : profile-management : y a-t-il moyen de changer l'ordre des photos simplement en les faisant glisser pour changer l'ordre, sans devoir utiliser le bouton déplacer ? quitte à utiliser une librairie graphique importée. On pourrait ainsi avoir un slot marqué comme avatar, et il suffirait de glisser une des photos de la gallerie (qui resterait dans la gallerie) et qui remplacerait ainsi l'avatar courant. il ne resterait ainsi plus que le bouton delete pour chaque photo. On pourrait également afficher le poids de chaque photo, pour faciliter le choix des photos par l'annonceur. — *fait (`feat/photo-management-ui`) : glisser-déposer à la souris et au doigt (Angular CDK, déjà installé avec Angular), emplacement « Photo de profil » à gauche (la photo glissée reste dans la galerie), seul le bouton supprimer reste, poids de chaque photo et vidéo*
- [x] front : profile-management : la zone de dépot est grande, mais j'aimerais que quand j'arrive en glissant une photo, que ce soit n'importe où sur la page, ce soit détecté et capté par la zone. il me semble avoir vu cela sur d'autres sites déjà. et j'aimerais que la couleur de la zone change (en vert par exemple) pour qu'on voit mieux le changement d'état quand on est sur le point de glisser une photo dedans. La zone de dépot pourrait n'occuper que les 3/4 droits de la ligne, vu que toute la page détecte l'arrivée de fichiers, et sur le quart gauche, on pourrait avoir l'emplacement pour glisser et afficher la photo d'avatar — *fait (`feat/photo-management-ui`) : un fichier glissé n'importe où sur la page passe sur l'onglet Médias, la zone devient verte (« Relâchez pour ajouter vos fichiers ») et le reçoit où qu'il soit lâché ; les fichiers non pris en charge sont nommés*
- [x] front : admin-dashboard — *fait (`fix/batch-4`) : onglets sans majuscules ni espacement, le nombre en pastille toujours visible (le texte se raccourcit d'abord), « Logs » ; journal en tableau (date, admin, action, cible, détails ; cartes sur téléphone) ; listes déroulantes avec fond (réglé pour toute l'application) ; zones groupées par zone parente et repliées, triées par nom ; tables services et zones à la largeur du contenu, actions à gauche, descriptions sur plusieurs lignes. La réduction des onglets ne touche que le dashboard*
  - les onglets dont le nom est trop long n'affichent pas le chiffre. je pense qu'il faudrait donner la priorité au chiffre (du nombre d'entrées), et peut-être utiliser l'Ellipse pour le texte. On peut gagner de la place en remplaçant "Journal d'audit" avec Logs déjà. et on peut peut-être changer le texte des onglets pour enlever cet espacement énorme et ces lettres en capitales (quitte à le faire disparaitre pour toutes les toolbars dans l'application. Si c'est plus joli comme ça, on ne fait cette réduction que pour le admin-dashboard)
  - les entrées sont moches. elles sont compressées sur la gauche de la ligne, et le reste de la ligne est vide. il faut des colonnes pour répartir l'information et réduire la hauteur de la ligne, tout en la remplissant. la date est minuscule
  - le style du drop-down est pas mal, mais les options n'ont pas de background. du coup le texte semble perdu dans le vide
  - Concernant les zones, on pourrait avoir des menus dépliants pour chaque zone parente. car une fois des zones réelles remplies, ça deviendra vite illisible. D'autre part, les lignes sont inutilement longues. tout est vide. il faut aller chercher les boutons très loin. donc soit on réduit la taille du tableau pour qu'il corresponde à la ligne la plus longue affichée, soit on met les actions/icones sur la gauche.
  - services : le titre prend beaucoup trop de place. ce sont les descriptions qui auront besoin de plus de place. De nouveau, on ne veut pas des lignes vides. on va faire un tableau qui prend la largeur du texte le plus long. la description peut se mettre sur plusieurs lignes. 
- [x] front : un administrateur qui visite un profil doit pouvoir administrer (bloquer/bannir, supprimer les commentaires) le profil depuis la page sans devoir revenir au panneau admin. Donc soit on crée un composant spécifique aux admins, soit on met des NGIFs pour les admins. — *fait (`feat/admin-profile-actions`) : bloc « Administration » sur le profil (statuts, bannir / lever, verrouiller / déverrouiller) et suppression de chaque commentaire, avec les mêmes règles et endpoints que le dashboard ; la page se met à jour en direct quand l'annonceur ou un autre admin modifie le profil*


Branche du troisième lot : `fix/batch-3`.

- [x] admins : statut en ligne / hors ligne, en vert / rouge pour tous — *pas stocké dans `isAvailable` : un jeton de 30 jours ne dit pas si quelqu'un est là, et fermer l'onglet ne déconnecte pas. Un admin est « en ligne » tant que son flux temps réel est ouvert (site ouvert), ce que le serveur sait exactement ; les autres admins le voient changer en direct. Colonne « Statut » : disponible / indisponible pour les annonceurs, en ligne / hors ligne pour les admins, rien pour les visiteurs*
- [x] profile-management : langues plus compactes — *une seule ligne qui passe à la ligne si besoin : les langues ajoutées, puis le petit formulaire (langue, niveau, bouton « + » carré) aligné à droite ; sur mobile les deux listes se partagent la largeur*
- [x] profile-management : services remontés au-dessus des critères physiques et des langues
- [x] journal d'audit — *toutes les actions admin y sont (seuls les verrous de revue de certification, simple « je m'en occupe » temporaire, n'y sont pas). Chaque entrée indique l'admin (nom, sinon e-mail), l'action, la cible (type et nom) ou, pour un élément supprimé, son instantané (ids, nom, extrait du commentaire). Filtres : admin, action, recherche sur la cible / id / détails (retrouve aussi les actions sur des commentaires supprimés d'un annonceur). Plus récentes en premier*
- [x] admin-dashboard : barre de filtres lisible — *recherche de largeur raisonnable avec icône (la police PrimeIcons n'était pas chargée), listes avec fond et bordure, alignées à côté ; même barre pour le journal*
- [x] super-admins et autres super-admins — *décision ouverte → déplacée en §6*
- [x] corrigés en vérifiant : une erreur réseau ou serveur pendant la vérification de session supprimait le jeton (déconnexion) ; seul un jeton refusé (401/403) déconnecte maintenant

Branche du deuxième lot : `fix/batch-2`.

- [x] message à propos des cookies — *il ne vient pas du site : Venus ne pose aucun cookie (la session est gardée dans le `localStorage` du navigateur, pas dans un cookie), et le code ne contient aucun bandeau ni texte « rester connecté ». Le message « rester connecté sur tous les navigateurs / appareils » est très probablement celui de Chrome (gestionnaire de mots de passe Google, icône de clé dans la barre d'adresse) ou d'une extension. Si tu le revois sur le site, une capture d'écran permettra de trancher. La suggestion `visitor-1234` est reprise pour les commentaires (ligne suivante)*
- [x] front : un visiteur ne peut pas laisser de commentaire s'il n'a pas défini un nom — *chaque visiteur reçoit un pseudonyme `visitor-1234` à l'inscription (jamais tiré de l'e-mail) ; les anciens comptes sans nom en reçoivent un au premier commentaire ; effacer son nom redonne un pseudonyme*
- [x] serv : deux routes de suppression de commentaire par un admin — *elles existaient bien : `DELETE /admin/comments/{id}` et `DELETE /admin/comment/{id}` (singulier). Seule la première est gardée ; pas de PATCH pour supprimer (en REST, PATCH modifie, DELETE supprime). Le front n'a encore aucun écran de modération (`feat/comment-moderation`)*
- [x] avertissement Vite (`The above dynamic import cannot be analyzed`) — *sans danger, uniquement en développement : il vient du chargeur paresseux d'Ionic, embarqué parce que 9 composants importent encore `@ionic/angular` (ancien `IonicModule`) alors que l'appli démarre en mode standalone. Mélanger les deux est déconseillé par Ionic ; la vraie correction est une migration → déplacée en §3 (`chore/ionic-standalone`)*
- [x] front : le formatage du numéro de téléphone avec les espaces est aussi utilisé sur profile-management — *affiché groupé, reformaté en quittant le champ, enregistré sans espaces*
- [x] notification de retour (profil indisponible → disponible) — *vérifié : elle n'existe pas (le bouton « Me notifier son retour » ne fait que changer d'icône, aucun code côté serveur). C'est une fonctionnalité à part entière → déplacée en §2 (`feat/back-online-alert`)*
- [x] front : supprimer la largeur max — *profil, gestion du profil et compte utilisent toute la largeur (la galerie l'utilisait déjà) ; seuls les blocs de texte (description, formulaire de compte, liste de commentaires) gardent une largeur lisible, comme le veut l'usage*
- [x] front : admin-dashboard : les admins ne peuvent pas supprimer un admin / super_admin — *le backend le refusait déjà ; les boutons bannir, verrouiller et supprimer ne sont plus proposés sur ces comptes ni sur son propre compte (règle testée, identique au backend)*
- [x] onglet admin des textes légaux (sélecteur de langue, vue de toutes les langues côte à côte) — *écran complet → fusionné avec `feat/legal-texts-admin` en §2*
- [x] limite globale de stockage modifiable par les admins — *nécessite une table de réglages, un endpoint et un onglet, et touche aux paliers d'abonnement (la limite dépend aujourd'hui du palier, codée en dur) → déplacée en §2 (`feat/admin-settings`)*
- [x] front : spinner pendant le chargement de la liste des utilisateurs (admin)
- [x] front : boutons du formulaire d'avis traduits (« Publier » / « Mettre à jour » restaient en anglais)
- [x] phpmyadmin de mon NAS doit être accessible depuis mon réseau local, pas uniquement depuis le NAS, comme c'était le cas avant les modifications que tu as faites. *Port 8082 ouvert sur le réseau local ; ne jamais le rediriger sur la box. Sur un serveur public : `PHPMYADMIN_BIND=127.0.0.1`.*
- [x] front : afficher l'espace utilisé en Mo et % sur la page profile-management pour les images/vidéos — *barre sous le bouton d'ajout, `GET /account/worker/storage`*
- [x] front : le guard profil bloque l'accès à un profil banni (sauf admins) — *un profil non public (404) renvoie à la galerie*
- [x] front : les admins voient quels champs sont manquants pour qu'un profil soit valide — *affichés sous le nom dans la table utilisateurs (`profileIssues` : champs manquants, mineur, expiré) ; la page d'administration d'un profil reste possible plus tard*
- [x] front : les profils favoris sont marqués comme favoris sur la homepage
- [x] serv : sécuriser la demande de certification côté backend (refuser si déjà certifié / en cours de revue) — `chore/tests`
- [x] front+serv : debug — le worker ne voit pas la mise à jour de certification en live (SSE) — *vérifié sur la stack locale : l'annonceur reçoit `CERTIFIED` dès l'approbation*
- [x] test : les admins voient-ils en live les modifications des autres admins (SSE) ? — *non : les événements partaient avant le commit, et le flux n'était pas rouvert après une reconnexion. Corrigé et vérifié (tables utilisateurs et journal mis à jour en direct)*
- [x] front : supprimer la clé `account.favorites.title` de `data.json`
- [x] front : onglets cassés (admin, profile-management) — balises Ionic jamais enregistrées ; corrigé par `ionic-elements.ts` (vérifié en test et en CI)
- [x] front : simplifier les textes afin de gagner de la place (Région, Localisation, Certification — dans les 9 langues)
- [x] serv : nettoyer les noms de tables — *`TableNames` (renommée) couvre toutes les tables ; schéma généré identique, vérifié par `TableNamesTest`*
- [x] front : affichage des espaces pour rendre les numéros de téléphone plus lisibles — *« +41 79 123 45 67 » (libphonenumber-js) ; lien WhatsApp corrigé au passage*
- [x] front : profile management : ajout d'une langue : choix du niveau de maitrise pas encore traduits selon la langue choisie
- [x] front : le bouton escape quand on est dans le champ de recherche par nom doit vider le champ
- [x] front : lors de la première visite du site, un message doit s'afficher pour préciser que le site est réservé à un public adulte (texte légal en DB, plusieurs langues, quitter ou accepter) — *table `legal_text` versionnée par langue, texte initial dans `serv/src/main/resources/legal/`. **Le texte est une proposition : à faire valider (juridiquement) par le propriétaire.** L'acceptation est mémorisée dans le navigateur (version acceptée) ; la modifier passe par `POST /admin/legal` en attendant l'écran admin (`feat/legal-texts-admin`)*
- [x] ajouter la documentation (en anglais) pour tout le projet, concise — *`README.md`, `serv/README.md`, `front/README.md`*
- [x] s'assurer du fonctionnement des SSEStream (admins notifiés des actions des autres admins ; annonceurs notifiés des modifs des admins) — *bannissement → déconnexion immédiate de l'annonceur ; verrouillage, certification → profil mis à jour en direct*
- [x] corrigés en vérifiant : session non restaurée quand on ouvrait directement une page publique (profil affiché comme visiteur) ; photos invisibles sur profile-management en production (`/api/media` → 404)

### Notes laissées pour plus tard

- [x] serv : deux endpoints de suppression de commentaire par un admin font la même chose (`DELETE /admin/comments/{id}` et `/admin/comment/{id}`) : n'en garder qu'un — *fait dans `fix/batch-2`*
- [x] serv : la colonne `legal_text.content` (varchar 255) n'est plus utilisée (remplacée par `body`) : à supprimer à la main (`ALTER TABLE legal_text DROP COLUMN content`) ou avec un outil de migration (Flyway) le jour où il y aura de vraies données
- [ ] admins : les modifications faites par un annonceur sur son propre profil ne rafraîchissent pas la table admin en direct (seulement les actions admin) — à faire si utile, la table étant déjà lourde (`feat/admin-users-table`)
  - REPONSE : PAS BESOIN - par contre, le rafraichissement devra se faire sur la page du profil pour l'administrateur (quand elle sera créée)
  - *fait pour la page profil (`feat/admin-profile-actions`) : après chaque modification par l'annonceur, les admins reçoivent seulement l'id du profil ; la table du dashboard l'ignore*
- [ ] e-mails : envoyés dans la langue du site au moment de la demande ; un e-mail déclenché plus tard (alerte de ville) devra stocker la langue préférée de l'utilisateur

## 2. Prêt — fonctionnalités (une branche chacune)

| Branche | Sujet | Notes |
|---|---|---|
| ~~`feat/video-upload`~~ | ✅ Upload vidéo : compression, stockage, miniature | *fait : la vidéo envoyée (100 Mo max) reste dans le dossier privé, puis est traitée en arrière-plan, une à la fois (CPU du NAS) : vérification que c'est bien une vidéo, 2 minutes max, ré-encodage MP4 H.264/AAC 720p 30 i/s (≈ 2,5× plus léger sur le test), **métadonnées supprimées (position GPS des téléphones)**, miniature JPEG. L'annonceur voit « traitement… », puis la vidéo, ou la raison du refus ; les visiteurs ne voient que les vidéos prêtes. Une vidéo en cours au redémarrage est reprise. ffmpeg installé dans l'image backend et dans la CI. **À décider** : durée max (2 min) et taille max (100 Mo) sont des choix par défaut* |
| ~~`feat/account-credentials`~~ | ✅ Changer mot de passe / email, protégé par l'ancien mot de passe et par e-mail | *le changement existait déjà (mot de passe actuel exigé, autres sessions déconnectées) pour visiteurs et annonceurs. Ajouté : e-mail d'avertissement au compte quand son mot de passe change (avec lien « réinitialiser »), et à l'**ancienne** adresse quand l'e-mail change (avec l'adresse du support, `app.support-email`) — si quelqu'un d'autre a fait le changement, le propriétaire le sait. Envoyés après l'enregistrement, dans la langue du site. Les admins n'ont pas encore d'écran compte (cf. §6)* |
| `feat/legal-texts-admin` | Onglet admin des textes légaux : modifier ou ajouter une version, historique horodaté (preuve légale) | sélecteur de langue plutôt qu'une ligne par langue ; vue de toutes les langues côte à côte (modale ou page) ; l'API existe déjà (`POST /admin/legal`, versions par langue) |
| ~~`feat/admin-settings`~~ | ✅ Onglet « Administration » : réglages modifiables sans redéploiement | *fait : table `app_settings`, `GET/PUT /admin/settings` (tous les admins), tout ou rien, chaque modification dans le journal avec l'ancienne et la nouvelle valeur, mise à jour en direct chez les autres admins. Réglages : validité d'une certification (8 mois), ouverture du renouvellement (2 mois avant la fin), stockage par compte gratuit (50 Mo, photos et vidéos ensemble ; le réduire ne supprime rien, seuls les nouveaux envois sont bloqués). Les paliers payants gardent leurs limites codées en dur (jamais sous la limite gratuite) jusqu'à la tarification. Le bouton du menu s'appelle « Dashboard », l'onglet « Administration » regroupe réglages et équipe* |
| ~~`feat/back-online-alert`~~ | ✅ « Me notifier son retour » | *fait : bouton visible pour un visiteur connecté sur un profil indisponible ; un seul e-mail au prochain retour (profil disponible **et** public), dans la langue du site au moment de l'abonnement, envoyé en arrière-plan après l'enregistrement ; l'alerte se termine alors (pas de lien de désabonnement nécessaire : on se désabonne avec le même bouton en attendant). Alertes supprimées avec le compte du visiteur ou de l'annonceur ; 200 alertes max par visiteur* |
| ~~`feat/support-messages`~~ | ✅ Messagerie du site : visiteurs et annonceurs écrivent aux admins | *fait : « Nous contacter » ouvre la page Messages (au lieu d'un e-mail). Une demande = une discussion (sujet + messages) ; elle est « à traiter » tant que l'utilisateur a écrit en dernier, jusqu'à une réponse d'un admin ou « Marquer comme traité » ; réécrire la rouvre. L'utilisateur voit « Équipe Venus », les admins voient quel admin a répondu (et le dernier qui l'a traitée). Onglet admin « Messages » : du plus ancien au plus récent (dernier message), filtres À traiter / Traités / Tous, recherche par nom, e-mail, id, n° de demande (#12) ou sujet ; les demandes d'un même utilisateur sont regroupées (nombre sur chaque ligne, « Autres demandes » dans la discussion, « Toutes ses demandes »). Badges rouges : bouton Dashboard (total, détail au survol) et onglets Messages / Certifications / Signalements ; pastille sur « Nous contacter » quand une réponse n'est pas lue. Tout en direct (SSE). Réponses, clôtures et réouvertures dans le journal admin. Limites : 5 demandes en attente par compte, 200 messages par discussion, 20 messages par heure. Discussions supprimées avec le compte. **Pas d'e-mail** quand un admin répond (l'utilisateur le voit en revenant sur le site) : à décider* |
| `feat/phone-directory` | Annuaire téléphonique annoté pour la sécurité des annonceurs (service séparé, hébergé dans un autre pays) | voir le détail sous le tableau ; **décisions et avis juridique en attente** |
| `feat/comment-moderation` | Signalement de commentaires par les annonceurs + modération admin | |
| `feat/age-certification` | Certification de l'âge par les admins | voir aussi §6 (mineurs) |
| ~~`feat/certification-validity`~~ | ✅ Validité des certifications (anciennement `feat/certification-expiration`) | *rien à expirer, aucune tâche planifiée : la validité se calcule à chaque lecture. À l'approbation, le serveur fixe la date de fin et celle d'ouverture du renouvellement d'après les réglages ; modifier les réglages ensuite ne change pas les certifications en cours (comme une date d'expiration sur un document). **Bug corrigé** : « Renouveler » était proposé à partir de 6 mois mais le serveur refusait (409) tant que la certification était valide ; le renouvellement est maintenant possible pendant sa période, et le badge reste jusqu'à la validation (un refus laisse la certification en cours). Les admins voient « Expirée » et la date de fin, et ne peuvent plus révoquer une certification expirée. Les certifications existantes ont reçu la règle des 8 mois au démarrage. Pas d'e-mail de rappel (décision du propriétaire)* |
| `feat/city-alert-email` | Alerte email quand un profil arrive dans la ville souhaitée | nécessite un service d'envoi d'email |
| `feat/gallery-cache` | Cache pour réduire les requêtes de la galerie | après les tests, idéalement |
| ~~`feat/photo-management-ui`~~ | ✅ Gestion des photos plus jolie et moderne | *fait : voir §1 (glisser-déposer, photo de profil, poids, zone de dépôt sur toute la page)* |
| `feat/admin-users-table` | Alléger la table utilisateurs de l'admin-dashboard (lente à charger) sans perdre le filtrage sur l'ensemble des utilisateurs | piste : pagination + filtrage côté serveur (endpoint paginé `GET /admin/users?page&size&q&role&status`), DTO de liste allégé (détails chargés à l'ouverture d'une ligne), index SQL sur les colonnes filtrées |
| ~~`feat/clear-filters`~~ | ✅ Croix / touche Échap pour annuler le filtrage courant | *fait : galerie — Échap vide le nom (déjà en place), croix dans le champ nom, bouton « Effacer » (icône croix) qui remet tous les filtres à zéro, région comprise ; admin — table utilisateurs et journal : Échap vide la recherche, bouton « Effacer » dès qu'un filtre est actif. Les autres tables admin n'ont pas de filtre* |
| `feat/availability-calendar` | Les annonceurs affichent leurs jours de disponibilité à venir dans un calendrier, visible par les clients sur leur profil | affichage seul : les RDV ne sont jamais gérés par le site, visiteur et annonceur s'arrangent entre eux |
| `feat/admin-mobile` | Dashboard admin utilisable sur mobile : swipes latéraux entre les onglets | surtout traiter les demandes de certification, les signalements et les messages (éventuellement consulter les logs). Gros chantier (tables PrimeNG à remplacer par des cartes sur petit écran) : déplacé depuis la rubrique 1 |
| `feat/admin-rights` | Les super-admins gèrent les droits des admins | droits de base, puis droits séparés : textes légaux, gestion des autres admins, réglages du site (stockage par annonceur, annuaire…). Soit des cases à cocher sur les lignes admin de la table utilisateurs (visibles par les admins, modifiables par les super-admins seulement), soit un onglet réservé aux super-admins. Plus tard : salaires des admins visibles par les super-admins. Aujourd'hui aucun super-admin n'existe en local : il faudra un moyen d'en désigner un (l'adresse de l'annuaire leur est déjà réservée). Déplacé depuis la rubrique 1 |

### Annuaire téléphonique (`feat/phone-directory`)

**Demande (propriétaire).** Pour la sécurité des annonceuses/eurs, un annuaire hébergé sur un serveur dans un autre pays répertorie les numéros de téléphone connus des annonceurs. Un annonceur peut noter un numéro (de 1 à 5) avec un commentaire optionnel, et demander si un numéro y figure : il reçoit alors l'ensemble des avis le concernant. Un admin modère les messages enregistrés. Pour inciter à alimenter l'annuaire, l'accès au contenu demande de publier régulièrement : durée d'accès initiale réglable dans le dashboard admin (en jours), puis l'accès nécessite de publier. Nouvel onglet dans profile-management. L'adresse de cet annuaire pourrait être configurable par les admins dans leur onglet administration

Catégories proposées (plusieurs possibles par avis) : hygiène · négociation / radinerie · comportement bizarre / mythomanie · dangerosité · drogue / alcoolémie · voleur · violence · non-respect des prestations / viol · harcèlement · autre (commentaire obligatoire).

**Décidé**
- **Service séparé** : application Spring Boot dans le dossier `directory/` du même dépôt, avec son Dockerfile et son workflow (déclenché seulement par `directory/`). *(fait, étape 1)*
- **Jamais appelé par les navigateurs** : seul le backend Venus l'interroge, avec une clé serveur à serveur ; c'est Venus qui applique comptes, droits d'accès et limites. *(fait côté annuaire)*
- **Aucun numéro en clair** : le navigateur normalise le numéro (format international) et envoie seulement son empreinte (SHA-256) ; Venus ne reçoit donc jamais le numéro. L'annuaire ne stocke qu'un HMAC de cette empreinte avec sa clé secrète : on peut vérifier un numéro donné, pas lister ni extraire les numéros, même avec une copie de la base. *(fait côté annuaire)*
- **Auteurs** : l'annuaire ne connaît qu'un pseudonyme par compte, et les avis montrés aux annonceurs ne sont jamais signés. **Les admins voient l'identité de l'auteur** de chaque avis et peuvent afficher **tous les avis d'un auteur** (Venus fait le lien pseudonyme → compte).
- **Un avis par annonceur et par numéro**, modifiable et retirable. Raisons (catégories, plusieurs possibles) seulement pour les notes ≤ 3, « autre » avec un commentaire obligatoire. *(fait côté annuaire)*
- **Contre les fausses accusations** : les avis négatifs d'un numéro ne sont affichés qu'à partir de **deux avis négatifs** (d'annonceurs différents) ; en dessous, rien de négatif n'est montré ni compté. *(fait côté annuaire)*
- Le **rapport avis positifs / négatifs** est affiché, pour que chacun/e décide de travailler ou non avec ce visiteur. *(fait côté annuaire)*
- **Modération** dans le dashboard admin : masquer (avec motif), réafficher, supprimer ; chaque action dans le journal admin. Recherches limitées par jour et journalisées (anti-aspiration). *(fait côté annuaire : 100 recherches par jour et par auteur)*
- **Accès** : durée d'accès initiale réglable par les admins (en jours) ; ensuite un annonceur ne peut noter qu'une fois toutes les 45 minutes, et une publication donne accès pour 5 jours (non cumulable).
- **Adresse de l'annuaire** réglable par les admins dans l'onglet Administration.

**Avancement (`feat/phone-directory`)**
- [x] Étape 1 — service `directory/` : stockage d'un HMAC seulement (ni numéro ni empreinte du navigateur), auteurs en pseudonymes, un avis par auteur et par numéro (modifiable, retirable), raisons seulement pour les notes ≤ 3 (« autre » avec commentaire), négatifs visibles à partir de deux auteurs différents (seuil « négatif » : note ≤ 2, réglable), avis jamais signés, 100 recherches par jour et par auteur, modération (liste par auteur / par numéro / masqués, masquer avec motif, réafficher, supprimer), clé serveur à serveur. Image Docker (non root), `docker-compose.yml` propre au serveur de l'annuaire, tests (23) et CI. Voir `directory/README.md`
- [x] Étape 2 — backend Venus : client de l'annuaire (clé serveur, délais courts, jamais de redirection suivie), pseudonyme des auteurs (HMAC de l'id du compte avec une clé propre à Venus, gardé dans `directory_access` pour que les admins retrouvent l'auteur), règles d'accès (durée initiale à partir de la première visite, une note toutes les 45 minutes, nouvelle ou modifiée, un **nouvel** avis ouvre 5 jours comptés depuis lui, non cumulables ; retirer son avis reste toujours possible), compte verrouillé refusé. Réglages dans l'onglet Administration : durée initiale (7 jours par défaut), jours ouverts par avis (5), attente entre deux notes (45 min). Endpoints annonceur (`/account/worker/directory/…`) et admin (`/admin/directory/…` : avis avec l'identité de l'auteur, tous les avis d'un annonceur, masquer / réafficher / supprimer dans le journal admin). **Adresse de l'annuaire réglable par les super-admins seulement**, en https, sans identifiants ni paramètres : la clé serveur part vers cette adresse, un admin qui la changerait pourrait la récupérer et lire tout l'annuaire sans limite. Clés dans les variables `DIRECTORY_API_KEY` et `DIRECTORY_AUTHOR_KEY` (vides = annuaire indisponible). Testé de bout en bout sur la stack locale
- [x] Étape 3 — front : onglet « Annuaire » dans profile-management (saisie du numéro au format international, empreinte calculée dans le navigateur, résultat avec le rapport positifs / négatifs), onglet de modération dans le dashboard (identité des auteurs, tous les avis d'un auteur), 9 langues — *numéro normalisé au format E.164 (+41…, Suisse par défaut sans indicatif) puis haché en SHA-256 dans le navigateur : seule l'empreinte part. L'annonceur voit son accès (date de fin, attente avant le prochain avis), vérifie un numéro (positifs / neutres / négatifs, moyenne, raisons, avis non signés) et note, modifie ou retire son avis ; noter reste possible sans accès (un nouvel avis le rouvre). Onglet « Annuaire » du dashboard : avis avec l'auteur, filtres masqués / visibles, tous les avis d'un auteur ou d'un numéro, masquer avec motif, réafficher, supprimer, lien vers le compte. Onglet Administration : libellés des 3 réglages, adresse de l'annuaire (lecture seule sauf super-admins), état des clés et de la connexion. Testé de bout en bout avec un annuaire local*
- [ ] Étape 4 — déploiement sur le serveur de l'annuaire (pays et hébergeur à choisir)

**À décider**
- **Avis juridique avant la mise en ligne** : données personnelles de tiers non consentants et accusations de délits ; l'hébergement à l'étranger ne supprime pas les obligations (nLPD suisse, RGPD) ; durée de conservation des avis, demande de retrait d'un numéro.
- Pays et hébergeur de l'annuaire.
- Qui consulte : tous les annonceurs, ou seulement les certifiés (limite les faux comptes créés pour lire l'annuaire) ?
- Seuil « négatif » : note ≤ 2 (choisi par défaut, réglable sur le serveur de l'annuaire) — à confirmer
- Durée d'accès initiale par défaut : 7 jours (réglable), comptée depuis la première visite de l'onglet. À confirmer.
- Suppression d'un compte annonceur : ses avis restent dans l'annuaire, mais plus rien ne les relie au compte (les admins voient « compte supprimé »). Alternative : les supprimer avec le compte.
- Il n'y a aujourd'hui aucun super-admin en local (et peut-être sur le staging) : il en faut un pour régler l'adresse de l'annuaire (voir aussi « droits des admins »).

## 3. Chantiers transverses (branches `chore/…`)

À faire tôt : ils facilitent tout le reste.

- [x] `chore/tests` — mise en place des tests : non-régression, bugs existants, cas non standards / sécurité
  - [x] serv : infrastructure d'intégration (H2, vrais JWT), matrice d'autorisation, auth/jetons, uploads, validation, IDOR, droits admin, photos de certification privées — 334 tests
  - [x] front : tests Angular (`ng test`) — intercepteur JWT, AuthService (SSE inclus), guards, formulaire de connexion, utilitaires, photo de certification — 51 tests
  - [x] CI : tests backend + front sur GitHub avant tout déploiement (et sur chaque pull request)
- [x] `chore/english-docs` — commentaires et noms de tests en anglais (~450 commentaires, code inchangé vérifié automatiquement)
  - [x] textes encore en français codés en dur : messages de l'API et journal admin en anglais ; e-mails traduits dans les 9 langues (`messages*.properties`, langue du site envoyée par le front) ; messages du front (`alert`, `confirm`, erreurs) dans `data.json` (section `messages`)
- [x] `chore/logging` — logs SLF4J avec id de requête, événements `SECURITY` / `ADMIN` sans données personnelles, rotation des logs Docker, plus de `console.log` côté front
- [x] `chore/warnings` — zéro warning au démarrage Spring, à la compilation Java (`-Xlint:all` activé en permanence), au build Angular et dans les tests
- [x] `chore/refactoring` — code mort supprimé (composant Stripe, services et resolver inutilisés), Angular Material retiré, CSS globaux chargés une seule fois (plus de Sass `@import`), build Angular moderne (esbuild, 844 → 491 paquets npm) ; rendu vérifié par 30 captures comparées pixel par pixel. Le SCSS des composants n'avait presque pas de duplication : pas de factorisation forcée
- [x] `chore/deps-upgrade` — Spring Boot 3.3 → 4.1.3, Gradle 8.14, Angular 18 → 22, PrimeNG 18 → 22, TypeScript 6, Node 24, MySQL 8.0 → 9.7 LTS ; dépendances inutiles retirées (serveur d'autorisation OAuth2, Thymeleaf, Spring Session, paquets Stripe/Express du front)
  - [x] MySQL 9.7 LTS sur un volume neuf (`db-data-mysql97`) : les données de test repartent de zéro. L'ancien volume peut être supprimé sur le NAS : `docker volume rm venus_db-data`. **Le jour où il y aura de vraies données (Infomaniak)** : sauvegarder avant toute montée MySQL, une LTS à la fois.
  - [x] `chore/ionic-standalone` : 9 composants importent encore `@ionic/angular` (`IonicModule`, contrôleurs) alors que l'appli démarre en standalone. Migrer vers `@ionic/angular/standalone` (import des composants utilisés), ce qui supprime l'avertissement Vite du chargeur paresseux et, à terme, `ionic-elements.ts`. Comparaison visuelle nécessaire ; à faire avant Ionic 9
  - [x] Ionic 8 → 9 (majeure, changements visuels possibles) : branche dédiée avec comparaison visuelle — *`chore/ionic-9` : imports depuis `@ionic/angular` (le chemin `/standalone` n'existe plus), seule régression visuelle corrigée = hauteur minimale du textarea de description (72 px en md)*
  - [x] `chore/java-25` — Java 21 → 25 LTS et Gradle 8.14 → 9.9.3 (serv et annuaire) : toolchain, images Docker, CI ; JDK 25 téléchargé automatiquement par Gradle s'il manque
  - [x] `@angular/material` retiré (dans `chore/refactoring`)

## 4. Sécurité — suites de l'audit (`chore/tests`)

- [x] visiteurs anonymes bloqués (401 partout, y compris la connexion) quand le navigateur gardait un jeton de l'ancien déploiement : sur les routes publiques un jeton invalide est désormais ignoré (`PublicAccessTest`)
- [x] connexion refusée (403 CORS) quand le site est servi sur un port non standard : nginx transmet l'hôte, le port et le protocole publics

- [x] **Déploiement** : créer le secret GitHub `JWT_SECRET` (≥ 32 caractères, ex. `openssl rand -base64 48`) avant de merger — sinon le déploiement s'arrête
- [x] infra : phpMyAdmin configurable (`PHPMYADMIN_BIND`) : réseau local sur le NAS de staging, `127.0.0.1` + tunnel SSH sur un serveur public
- [x] infra : photos de certification stockées hors de `/media` (volume `private-media`), servies uniquement aux admins par l'API ; migration automatique des anciennes photos au démarrage
- [ ] infra : limitation de débit par IP dans nginx (`limit_req`) pour inscription / login / reset, une fois la vraie IP client connue derrière le reverse proxy Synology
- [x] infra : en-têtes de sécurité nginx (nosniff, X-Frame-Options, Referrer-Policy, CSP sandbox sur `/media`) et `client_max_body_size 110m` — *syntaxe à valider au premier démarrage (`nginx -t`)*
- [ ] infra : CSP sur l'application Angular et HSTS (au niveau du reverse proxy Synology, qui termine le HTTPS) — à tester page par page, Ionic et Stripe utilisant des styles inline
- [x] front : l'intercepteur enregistre le jeton renvoyé dans `X-Auth-Token` et n'envoie plus le jeton qu'à notre API
- [x] décidé : un compte `locked` est un blocage temporaire, il peut se connecter pour y remédier (≠ banni). Vérification d'email avant usage du compte : variable `EMAIL_VERIFICATION_REQUIRED` (false en staging, à mettre à true en production)
- [x] décidé : jetons longs (30 jours, révocables), réglables par `JWT_EXPIRATION` (ex. `P90D`)

## 5. Mise en ligne

- [ ] `chore/deploy-infomaniak` — hébergement Infomaniak
- [ ] `feat/seo` — référencement Google (meta, sitemap, robots.txt, SSR/prerender ?)

---

## 6. À réfléchir (ne pas implémenter)

- **Tri de la galerie** : certifiés d'abord, puis par date de refresh. *La partie sans paiement (certifiés → date) pourrait être faite tout de suite ; refresh payant / cooldown à décider.*
- **Mineurs** : notification quand un utilisateur s'inscrit avec une date de naissance < 18 ans → message aux autorités locales ? Ou impossibilité de créer le compte ? ou bannissement de compte ? Qui, comment, selon quel pays ? (lié à la sécurité des annonceurs mineurs selon les pays) — *décidé (lot 10) : pas de blocage automatique (une faute de frappe doit rester corrigeable) ; profil invisible et notification des admins, qui peuvent bannir. Reste ouvert : alerte aux autorités (jamais implémentée, l'ancien code ne faisait qu'un log)*
- **Favoris** les admins et annonceurs ont-ils les droits des visiteurs ? peuvent-ils avoir des favoris ?
- **Admin** Les admins ont-ils besoin de l'onglet compte ? 
- **Certification** : une fois certifié, les photos doivent-elles rester figées ? (seule la suppression est autorisée pour l'instant) pour éviter la fraude ? Peut-être laisse un certain nombre de slots photos libres de changements après certification, genre 2 ou 3.
- **Serveur stateless / montée en charge** : pouvoir lancer plusieurs instances du backend. État actuellement gardé en mémoire à déplacer (DB ou Redis) : flux SSE (`SseStreamService`), limitation des connexions (`AbuseProtectionService`), tâches planifiées (`@Scheduled`, à exécuter sur une seule instance), future file de tarification. Les médias sont sur disque local → stockage partagé (cf. Azure Blob en §7).
- **Super Admin** (sans la partie paiement) : tous les droits admin, ajout/suppression d'admins
- **Super-admins entre eux** : un super-admin peut bannir / supprimer un admin (sauf lui-même) ; peut-il le faire sur un autre super-admin ? Aujourd'hui non (refusé par le serveur). Il faudra une façon de retirer un super-admin (au moins par un accès direct à la base, ou une règle « deux super-admins doivent valider »)
- **Statistiques** : nombre de consultations par profil (et par heure)

## 7. Plus tard (site gratuit pour l'instant)

- Système de paiement (Stripe — comment tester avant la mise en prod ?) — *`/payment/**` est fermé (`denyAll`) tant que le site est gratuit ; à rouvrir avec des tests (webhook public mais signé, montant/worker vérifiés côté serveur)*
- Tarification workers : file d'événements persistée en DB pour la consommation de temps (voir détail dans l'ancien `serv/TODO`)
- Abonnements workers (annuel, mensuel…), refresh payant, auto-refresh programmé
- Super Admin : voir les paiements, modifier les tarifications
- Workers : voir leurs paiements et tarifications
- Système de paiement en liquide via employé (quittance, photo, calcul du dû)
- Publicité : suppression des pubs payante (clients / workers, 2 CHF/mois)
- Migration du stockage vers Azure Blob (containers privés, SAS, CDN)
