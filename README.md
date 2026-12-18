# OpenTransit

Fast, self-hostable public transit routing, live GPS tracking, carriage floorplans, and cross-border trip planning — built by **OpenBlue** ([open-blue.eu](https://open-blue.eu)).

## Architecture

- **`src/OpenTransit.Core`** — Custom Connection Scan Algorithm (CSA) routing engine, transfer graph, regional tariff calculators (PID, IREDO, IDOL, IDS JMK, ČD, RegioJet), and timetable models.
- **`src/OpenTransit.Compiler`** — Offline GTFS feed downloader and binary timetable compiler (Czechia, Netherlands, and cross-border corridors).
- **`src/OpenTransit.Api`** — Self-contained ASP.NET Core API + Web frontend (`wwwroot/`), live delay/GTFS-RT feeds, train & Prague Metro compositions, custom bus/double-decker layout editor (`/edit-layout`), and shareable multi-leg trips.
- **`android/`** — Native Jetpack Compose Android app with live GPS stop tracking (including tunnel/GPS dropout recovery), full-trip transfer notifications, App Links, and in-app updates.

## Quick Start (Self-Hosting)

1. Compile timetable data:
   ```bash
   dotnet run --project src/OpenTransit.Compiler
   ```
2. Run the API & Web UI:
   ```bash
   dotnet run --project src/OpenTransit.Api
   ```

## Android Release Build

Create `android/keystore.properties` (excluded from Git) with your signing config:
```properties
storeFile=keystore/opentransit-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```
Then build:
```bash
cd android && ./gradlew assembleRelease
```
