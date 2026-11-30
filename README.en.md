<div align="center">

# 🛡️ ShelfGuard (鲜盾)

**An Offline-First, Ultra-Fast Retail Expiry Management App Built for Frontline Supermarket Merchandisers**

[简体中文](./README.md) | **English**

[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9%2B-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20M3-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Supabase](https://img.shields.io/badge/Cloud-Supabase-3ECF8E?logo=supabase&logoColor=white)](https://supabase.com)
[![CI/CD](https://img.shields.io/badge/CI%2FCD-GitHub%20Actions-2088FF?logo=githubactions&logoColor=white)](./.github/workflows/release.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](./LICENSE)

</div>

---

## 📖 Overview

**ShelfGuard** is a native Android expiry tracking and shelf inspection system tailored for supermarkets, convenience stores, and fresh-food retail teams. Designed around the real-world pain points of frontline merchandisers—slow calendar pickers, basement dead zones with zero cell signal, and costly food-safety penalties—ShelfGuard combines a **Room SQLite (WAL) Offline-First Single Source of Truth**, **CameraX + ML Kit millisecond scanning**, and a **single-hand blind-typing keypad** to compress per-item entry down to **1–2 seconds**, while providing multi-store catalog sharing and automated expiry inspection workflows.

---

## ✨ Key Features

### 1. ⚡ Ultra-Fast Merchandising (Single-Hand Workflow)
- **Dual-Mode Vision Pipeline**: Powered by CameraX & Google ML Kit for instant barcode scanning and central ROI dot-matrix production date OCR (with 4-frame sliding-window voting).
- **Large-Key Blind-Typing Keypad**: Eliminates clunky date pickers. Supports 4-digit (`MMDD` with smart year rollover), 6-digit (`YYMMDD`), and 8-digit (`YYYYMMDD`) input with 350ms debounced live expiry preview, plus one-tap shortcuts (`Same as Last`, `Today`, `Yesterday`, and `MFG | EXP` segmented toggle).
- **Continuous Same-SKU Batch Mode**: Toggle "Continuous Mode" to enter multiple production dates for the same product in a single barcode scan.
- **Damaged Barcode Fallback & Recent History**: The idle thumb zone features **[ Manual Barcode / Product Search ]** (supports last 4 digits or name lookup) alongside **Today's Entry Counter + Recent 5 Entries**, making it effortless to resume after customer interruptions.
- **Shelf Zone Lock & Thumb-Zone Ergonomics**: Torch toggle, quick zoom (`1.0x/1.5x/2.0x`), and the **Active Shelf Zone Lock** pill sit at the bottom edge of the camera preview for effortless one-handed operation on dark bottom shelves.
- **Auto Product Photo Capture**: Automatically captures and compresses a WebP product reference photo upon successful scan, with fullscreen zoom viewer and dedicated shutter retake mode.
- **Quick Archiving & Safety Guards**: One-tap shelf-life presets (`7d`, `14d`, `21d`, `30d`, `45d`, `3m`–`36m`, `EXP Only`) plus arbitrary **Custom Shelf Life**; TTS voice feedback, haptic confirmation, 4-second undo bar, and mandatory modal interception for expired items.

### 2. 📋 Batch Ledger (Dual-Perspective Query)
- **Two View Modes**: Switch seamlessly between **🕒 Chronological Timeline** (newest entries first) and **📦 Grouped by Product** (expandable batch history per SKU).
- **Direct Correction & Status Flow**: Edit mis-entered production/expiry dates with automatic trigger recalculation, update status (`Active`, `Discounted`, `Removed`, `Sold Out`), or delete erroneous entries.

### 3. 🛡️ 3-Tier Expiry Inspection Dashboard
- **Color-Coded Priority Board**: Sticky shelf-zone headers grouping `🔴 Remove Now`, `🟠 Expiry Warning`, and `🟡 Promo Discount`, backed by a live red badge count on the bottom navigation bar.
- **Food-Safety Compliance & Undo**: Automatically hides the "Discounted" action on expired (`RED`) items to prevent compliance violations; every disposal action shows a 4-second Undo Snackbar.
- **One-Click Daily Report Copy**: Generates a cleanly formatted plain-text inspection summary grouped by urgency and shelf zone—ready to paste directly into store manager chat groups.
- **Scheduled + Manual Inspection**: Runs automated daily 07:30 morning alerts via WorkManager, plus an on-demand **Manual Inspect** button for instant shelf audits and system notifications.

### 4. ⚙️ Flexible Tiered Threshold Rules
- **6 Configurable Shelf-Life Brackets**: Customizable warning and discount lead times across `1 Year+`, `6–12 Months`, `3–6 Months`, `1–3 Months`, `<1 Month`, and `EXP Only`. Products with shelf life **≥ 6 months default to 60 days warning and 90 days discount**.
- **One-Click Batch Recalculation**: Updating global brackets or per-product custom thresholds automatically recalculates trigger dates for all active batches on the shelf.

### 5. 🏪 Multi-Store Collaboration & Data Safety
- **SMS-Free Multi-Tenant Accounts**: Uses `Store Code + Username/Staff ID + Password` with server-side pgcrypto bcrypt hashing and session tokens—zero SMS costs, persistent offline sessions, and an instant Guest/Standalone mode.
- **Granular Data Isolation**:
  - **Product Catalog**: Scoped by `store_id` and **shared across all staff in the same store** (one person archives, everyone benefits), with fallback to the cloud barcode seed catalog;
  - **Active Batches**: **Strictly isolated per user/device** to avoid cross-clerk shelf confusion;
  - **Product Photos**: Stored privately on-device.
- **Lossless Full Backup & OTA Auto-Updates**: Export/restore full ZIP archives (Room DB + WebP images); integrated GitHub Actions CI/CD + GitHub Releases ABI-split distribution and architecture-aware in-app updates.

---

## 🏗️ System Architecture

```mermaid
flowchart LR
    A["CameraX Preview / ML Kit Scan"] --> B["Local Room SQLite (WAL SSOT)"]
    B -->|Known SKU| C["Blind Keypad / Continuous Mode / ROI OCR"]
    B -->|New SKU| D["Cloud Barcode Lookup / Quick Archive"]
    D --> C
    C -->|Tier Engine + Expiry Guard| E["Local Commit + Voice/Haptics + 4s Undo"]
    E --> F["3-Tier Inspection / Batch Ledger / Daily Report"]
    B -->|Product Outbox| G["WorkManager Background Sync"]
    G <-->|Scoped by store_id| H["Supabase Cloud"]
```

---

## 🛠️ Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Language & UI** | Kotlin, Jetpack Compose, Material Design 3 |
| **Architecture** | MVVM + Offline-First SSOT + Hilt DI |
| **Local Storage** | Room (WAL Mode), SharedPreferences |
| **Vision & Scanning** | CameraX, Camera2Interop, Google ML Kit (Barcode & Text Recognition) |
| **Imaging** | Coil Compose, Local WebP Compression |
| **Background Jobs** | AndroidX WorkManager (Periodic Sync & Daily 07:30 Expiry Check) |
| **Cloud & Distribution** | Supabase (PostgreSQL PostgREST / RPC), GitHub Releases, OkHttp, Gson |
| **CI/CD** | GitHub Actions, Zero-Dependency Python 3 Release Publisher |

---

## 🚀 Getting Started

### 1. Prerequisites
- Android Studio Hedgehog / Iguana or later
- JDK 17
- Android SDK API 34 (Minimum SDK: Android 8.0 / API 26)

### 2. Local Build & Unit Tests
```bash
# Clone the repository
git clone https://github.com/wade6716/ShelfGuard.git
cd ShelfGuard

# Run unit tests
./gradlew testDebugUnitTest

# Build Release APK
./gradlew assembleRelease
```

### 3. Cloud Database & Credentials Setup (Optional)
ShelfGuard builds and runs **100% offline out-of-the-box** with zero hardcoded production secrets or signing keys in source control. To enable multi-store catalog sync and OTA release metadata:
1. Run [`supabase_schema.sql`](./supabase_schema.sql) in your Supabase Dashboard **SQL Editor** to provision multi-tenant tables, `app_sessions`, and `SECURITY DEFINER` RPCs.
2. Copy [`local.properties.example`](./local.properties.example) to `local.properties` and supply your own `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` (`local.properties` is gitignored).

### 4. Automated CI/CD Release (GitHub Actions + GitHub Releases)
Release APKs are slimmed with **R8 + ABI splits (`arm64-v8a` / `armeabi-v7a`)** and hosted directly on **GitHub Releases** (avoiding Supabase's 50 MB file-size cap), while Supabase `app_releases` optionally stores lightweight version metadata pointing to the GitHub Release URL:
- Configure the following repository secrets in GitHub (`Settings -> Secrets and variables -> Actions`):
  - `ANDROID_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (falls back to debug signing if omitted)
  - `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`, `SUPABASE_SERVICE_ROLE_KEY` (optional for cloud sync & release metadata registration)
- Push a version tag (e.g., `v1.0.x`) to trigger [`.github/workflows/release.yml`](./.github/workflows/release.yml):
```bash
git tag -a v1.0.8 -m "Release v1.0.8"
git push origin v1.0.8
```

---

## 📄 License

This project is licensed under the [MIT License](./LICENSE).

---

## 📁 Project Structure

```text
ShelfGuard/
├── .github/workflows/
│   └── release.yml                # GitHub Actions CI/CD & GitHub Releases pipeline
├── app/src/main/java/com/shelfguard/app/
│   ├── core/                      # Auth hashing, threshold rules, voice feedback, image storage, updater
│   ├── data/                      # Room DB/DAO/Entities, repositories, backup, cloud sync & workers
│   ├── vision/                    # CameraX dual-mode frame analyzer, ROI cropper, OCR engine
│   └── ui/                        # Compose UI (Scanner, Batches, Dashboard, Catalog, Sync, Auth)
├── scripts/
│   ├── import_seeds_to_supabase.py    # Bulk barcode seed importer
│   └── publish_release_to_supabase.py # Release metadata registration helper script
├── supabase_schema.sql            # Full Supabase PostgreSQL DDL & Auth RPCs
├── USER_GUIDE.md                  # Frontline merchandiser user guide (Chinese)
└── PLAN.md                        # Initial architecture blueprint (Chinese)
```

---

## 📚 Documentation

- 📖 [User Guide (`USER_GUIDE.md`)](./USER_GUIDE.md)
- 🏛️ [Architecture Blueprint (`PLAN.md`)](./PLAN.md)
- 🗄️ [Supabase Database DDL (`supabase_schema.sql`)](./supabase_schema.sql)
