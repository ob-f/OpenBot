# Application de Contrôleur Flutter

<p align="center">
  <a href="README.md">English</a> |
  <a href="README.zh-CN.md">简体中文</a> |
  <a href="README.de-DE.md">Deutsch</a> |
  <span>Français</span> |
  <a href="README.es-ES.md">Español</a> |
  <a href="README.ko-KR.md">한국어</a>
</p>

Cette application de contrôleur sert de `télécommande` pour le véhicule [OpenBot](https://www.openbot.org), similaire à une manette BT (par exemple, PS3/4 ou Xbox). Elle fonctionne sur un autre appareil Android/iOS et prend en charge la diffusion en direct de vidéo/audio en plus du contrôle.

## Installer l'application

Sur Android, téléchargez `Controller-<version>.apk` depuis les assets de la dernière [release](https://github.com/ob-f/OpenBot/releases) et [installez-le](https://www.lifewire.com/install-apk-on-android-4177185) sur votre téléphone.

> **Remarque pour les utilisateurs existants :** Cette application remplace l'ancienne application de contrôle Android comme APK de contrôle publié avec chaque release. Les deux applications utilisant des identifiants de package différents (`org.openbot.app.controller` et `org.openbot.controller`), l'installation de cet APK ne met pas à jour l'ancienne application : elle est installée à côté, comme une application distincte. Vous pouvez désinstaller l'ancien contrôleur une fois la transition effectuée.

## Pour Commencer
Commencez par installer [Flutter](https://flutter.dev/) sur votre système. Choisissez le téléchargement approprié pour votre système d'exploitation, qui inclut des options pour Windows, macOS, Linux et ChromeOS. Suivez le guide d'installation officiel de Flutter pour des instructions détaillées : [Guide d'Installation Flutter](https://docs.flutter.dev/get-started/install)

### Utilisation du Terminal
- Une fois Flutter installé avec succès, ouvrez votre **terminal** ou **invite de commande**.
- Changez votre répertoire actuel à l'emplacement où le projet OpenBot est stocké, puis naviguez vers `OpenBot/controller/flutter`.
- Utilisez les commandes suivantes pour exécuter l'application Flutter depuis le terminal.

  #### Installer les Dépendances :
    ```bash
     flutter pub get 
    ```
    Exécuter le projet :
    ```bash
     flutter run
    ```
    Si vous rencontrez des problèmes, exécutez la commande suivante :
    ```bash
     flutter doctor
    ```
### Utilisation de l'Éditeur
- Suivez le guide officiel de Flutter pour configurer un éditeur : [Configurer un éditeur](https://docs.flutter.dev/tools/android-studio)
- Assurez-vous que votre éditeur est configuré pour le développement Flutter. Installez tous les plugins ou extensions nécessaires, en suivant les instructions spécifiques à l'éditeur dans la documentation Flutter pour une meilleure expérience de développement.

- Une fois que vous ouvrez votre projet dans l'éditeur après la configuration, il apparaîtra comme montré dans l'image suivante.

  <p float="left">
    <img src="../../docs/images/android_editor.jpg" width="50%" />
  </p>

- Veuillez suivre les instructions similaires à celles mentionnées ci-dessus pour exécuter Flutter dans le terminal et exécuter directement en utilisant le bouton ``run`` pour les répétitions futures.

  <p float="left">
    <img src="../../docs/images/run_editor.jpg" width="50%" />
  </p>

## Compiler une version signée (Android)
Les compilations de publication (`flutter build apk --release` / `flutter build appbundle --release`) sont signées avec un keystore indiqué dans `android/key.properties`. Ce fichier est **dans .gitignore** et n'est jamais commité : chaque développeur doit créer sa propre copie locale. Les compilations de débogage (`flutter build apk --debug`, `flutter run`) n'en ont pas besoin.

### 1. Générer un keystore (une fois)
```bash
keytool -genkey -v -keystore ~/release.keystore -alias upload -keyalg RSA -keysize 2048 -validity 10000
```
Conservez le fichier `.keystore`/`.jks` généré et ses mots de passe en lieu sûr, hors du dépôt : si vous le perdez, vous ne pourrez plus publier de mises à jour avec la même signature d'application.

### 2. Créer `android/key.properties`
`android/app/build.gradle` lit ce fichier dans `controller/flutter/android/key.properties`, créez-le donc à cet endroit avec :
```properties
storePassword=<your keystore password>
keyPassword=<your key password>
keyAlias=upload
storeFile=/absolute/path/to/release.keystore
```
`storeFile` doit être un chemin absolu (ou un chemin résoluble depuis `controller/flutter/android/app/`) vers le keystore généré à l'étape 1.

### 3. Compiler
```bash
cd controller/flutter
flutter build appbundle --release   # pour l'envoi sur le Play Store (.aab)
# ou
flutter build apk --release         # pour un APK signé et installable
```
`app/build.gradle` charge automatiquement `key.properties` s'il existe et l'utilise pour la signature `release` ; si le fichier manque, la configuration de publication n'a pas de valeurs de signature et la signature échoue (les compilations de débogage ne sont pas concernées).

## Connexion

Le téléphone du contrôleur et celui du robot doivent être sur le même réseau Wi-Fi, ou l'un d'eux doit être connecté au point d'accès de l'autre. Aucun accès à Internet n'est nécessaire.

Lorsque l'application de contrôleur est démarrée, elle essaie immédiatement de se connecter au robot et affiche l'écran suivant :

<p float="left">
  <img src="../../docs/images/flutter_controller_home.jpg" width="50%" />
</p>

Pour connecter le contrôleur au robot, réglez le mode de contrôle du robot sur **Téléphone**.
Par exemple, dans le `FreeRoamFragment`, le mode téléphone est activé comme ceci :

<p float="left">
  <img src="../../docs/images/phone_selection.gif" width="50%" />
</p>

Une fois connecté, l'application de contrôleur ressemblera à ceci :

<p float="left">
  <img src="../../docs/images/flutter_controller_connected.jpg" width="50%" />
</p>

Ici, vous pouvez choisir de conduire le robot en inclinant le téléphone ou en utilisant les commandes à l'écran.

***Remarque :*** Cela devrait suffire pour se connecter, mais si la connexion ne peut pas être établie après 30 secondes, basculez
le paramètre `Control` sur l'application du robot à `Gamepad` puis à `Phone` à nouveau pour réinitialiser la connexion. Si cela
échoue, quittez l'application de contrôleur et redémarrez-la. Basculez à nouveau le mode de contrôle sur l'application du robot.

## Fonctionnement

### Commandes à l'écran

Ce mode permet à l'utilisateur de contrôler la voiture robot via deux curseurs en mode `Dual Drive`. Vous pouvez tourner à gauche/droite en
déplaçant le curseur vers le haut et vers le bas de chaque côté. Les roues de chaque côté tournent vers l'avant/l'arrière lorsque vous déplacez le curseur
au-dessus/en dessous du centre du curseur.

<p float="left">
  <img src="../../docs/images/flutter_controller_dual_drive_mode.jpg" width="50%" />
</p>

- ``Indicateurs`` : Vous pouvez également régler les indicateurs de virage gauche/droite <img src="../../docs/images/keyboard_arrow_left-24px.svg" height="24"/> <img src="../../docs/images/keyboard_arrow_right-24px.svg" height="24"/> en cliquant sur les flèches en haut à gauche de l'écran.

- ``Changer de caméra`` : basculer entre les modes caméra avant et arrière.
- ``Muet`` : activer/désactiver la transmission audio.
- ``Vue miroir`` : inverser le flux vidéo.

### Incliner pour conduire

Le contrôleur peut également utiliser son capteur de mouvement accéléromètre pour conduire le robot. Si vous sélectionnez cette option, le
contrôleur entrera en mode plein écran (Zen) avec uniquement la vidéo affichée et les pédales de `frein` et `accélérateur`. Pour
quitter ce mode, double-cliquez sur l'écran.

Voici une image de l'écran en `mode inclinaison` :

<p float="left">
  <img src="../../docs/images/flutter_controller_tilt_mode.jpg" width="50%" />
</p>

Utilisez les boutons `accélérateur` et `frein` pour avancer/reculer.

- Appuyer sur l'`accélérateur` accélérera le robot à pleine vitesse en 2 secondes. Lorsque vous relâchez le bouton, le
  robot ralentira jusqu'à s'arrêter (vitesse d'arrêt réglée à 0% de la vitesse maximale, peut être ajustée).
- Appuyer sur le bouton `frein` arrêtera immédiatement le robot. Si nous maintenons le frein pendant une autre seconde, le robot commencera
  à reculer jusqu'à atteindre la vitesse maximale en marche arrière en une seconde. Lorsque nous relâchons le frein, le
  robot s'arrêtera.
- Le robot est dirigé en inclinant le téléphone contrôleur à gauche ou à droite.

### Commande vocale

Vous pouvez piloter le robot à la voix. L'application envoie votre voix directement à l'API Gemini Live de Google, aucun serveur n'est donc nécessaire.

1. Obtenez une clé API gratuite sur [aistudio.google.com/apikey](https://aistudio.google.com/apikey).
2. Appuyez sur le bouton micro en haut à droite de l'écran. La première fois, le menu des paramètres s'ouvre : appuyez sur `Add API key`, collez la clé et appuyez sur `Save`. Pour la changer plus tard, ouvrez le menu des paramètres et appuyez sur `Change API key`.
3. Utilisez le bouton micro :
   - Appuyez pour activer ou désactiver l'écoute.
   - Maintenez pour parler, puis relâchez quand vous avez fini.

Essayez des commandes comme "go forward slowly for 2 seconds", "turn on the lights", "left indicator for 5 seconds", "zigzag" ou "draw the letter L". Dites "stop" pour arrêter le robot à tout moment.

La clé est enregistrée uniquement sur ce téléphone. L'utilisation de Gemini est facturée au compte Google de la clé.

### Paramètres du contrôleur

Voici une image de l'écran `Controller Settings` :

- Choix du contrôleur : passez d'un type de contrôleur à l'autre (par ex. mobile, joystick) avec les icônes.
 
- Serveur : affiche l'état actuel du serveur, avec une liste déroulante pour choisir ou changer de serveur.
 
- Bruit : activez ou désactivez la simulation de bruit avec l'interrupteur.

- Voix : ajoutez ou changez la clé API Gemini utilisée pour la [commande vocale](#commande-vocale).

<p float="left">
  <img src="../../docs/images/flutter_controller_setting.jpg" width="50%" />
</p>

Voici une [Vue d'ensemble technique](../../docs/technical/OpenBotController.pdf) de l'application de contrôleur.
