# MintLedger

A simple Android ledger and expense-tracking app with automated APK builds via GitHub Actions.

## Features
* Track income, expenses, and balances in one place.
* Google Sign-In authentication support.
* Automated Android `.apk` releases built through GitHub Actions (`mintledger-v1.apk` style releases).

## Download & Install
1. Open the **Releases** tab in this repository.
2. Download the latest `.apk` file (for example, `mintledger-v1.apk`).
3. Open the file on your Android device and allow installation from unknown sources if prompted.

## Build from Source
* Open the project in Android Studio or build via Gradle:
  ```bash
  ./gradlew assembleDebug
