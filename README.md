# Modem Pixel

Application Android **ultra-minimaliste** et **zéro consommation** pour optimiser le modem cellulaire des **Google Pixel 6, 7 et 8** (modems Exynos 5123 / 5300).

## Principes d'architecture

- **100 % événementiel (0 % polling)** : aucune boucle active, aucun `AlarmManager`, aucun accès GPS/localisation.
- **Actif en arrière-plan en temps réel** via `ModemGuardService` (notification `IMPORTANCE_MIN` silencieuse) qui réagit uniquement aux événements système :
  - Connexion / perte du **Wi-Fi** (`ConnectivityManager.NetworkCallback`)
  - **Écran éteint / allumé** (`ACTION_SCREEN_OFF` / `ACTION_SCREEN_ON`, avec anti-rebond de **45 s** pour éviter le *flapping* du modem)
  - **Batterie faible / OK** (`ACTION_BATTERY_LOW` / `ACTION_BATTERY_OKAY`)
- **UI AMOLED pure (`#000000`)** en vues XML natives ultra-légères (sans Jetpack Compose ni dépendances lourdes).
- **Double moteur de privilèges** :
  1. **Root** (`su -c`) si disponible (détection automatique).
  2. **Shizuku** (`UserService` AIDL officiel) pour fonctionner sur Pixel stock **sans root**.

## Ce que l'app optimise réellement

1. `settings put global mobile_data_always_on 0` — empêche le modem de rester actif en parallèle du Wi-Fi.
2. `svc data disable` / `enable` — coupe les données mobiles sous Wi-Fi et les réactive immédiatement à la déconnexion.
3. `cmd phone set-allowed-network-types-for-users -s 0 <bitmask>` — force **4G/LTE (sans 5G NR)** en veille, sous 20 % de batterie ou en mode permanent (avec fallback `preferred_network_mode`).
4. **Tuile rapide (Quick Settings Tile)** pour activer/désactiver sans ouvrir l'app.
5. **Démarrage automatique** après redémarrage (`BootReceiver`).

## Compiler et installer

1. Ouvrir ce dossier dans **Android Studio** (JDK 17, Android SDK 35).
2. Compiler en `Debug` ou `Release` (`minifyEnabled = true` pour un APK minuscule).
3. Installer sur le Pixel (`minSdk 31`, Android 12 à 15+).
4. **Sans root** : installer et démarrer **Shizuku**, puis toucher **Autoriser Shizuku** dans Modem Pixel.
5. Dans les paramètres Android de **Modem Pixel** → Batterie → choisir **Non restreinte** pour que le système ne coupe pas les événements écran/Wi-Fi.
