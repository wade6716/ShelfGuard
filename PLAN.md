# Role & Project Objective (AI Agent Execution Specification)

You are an Expert Android Architect and Systems Engineer. Your task is to build a production-ready, Offline-First Android application named **ShelfGuard (超市效期极速管家)** from scratch (`0 to 1`).

## 1. Core Constraints & Guardrails (CRITICAL RULES)
1. **Target Platform**: Pure Android Smartphone ONLY (Min SDK 26 / Android 8.0, Target SDK 34). **DO NOT** write any PDA hardware scanner broadcast listeners or iOS cross-platform code.
2. **Offline-First Architecture**: SQLite (Room) is the **Single Source of Truth (SSOT)**. All reads, writes, barcode lookups, and expiry calculations MUST execute locally in `< 5ms` with zero network dependency. Cloud sync (Supabase REST + Local Offline Mutation Queue) runs strictly in the background via `WorkManager`.
3. **Zero-Typing Streamlined UX**: 
   - NEVER use native Android `DatePickerDialog` or calendar wheels.
   - NEVER require clicking a "Save" or "Confirm" button during normal item entry.
   - Use a single-screen 4-state loop (`IDLE_WAIT_BARCODE` -> `QUICK_ARCHIVE` -> `WAIT_PROD_DATE` -> `VERIFY_AND_COMMIT` -> `IDLE_WAIT_BARCODE`).
4. **Vision Pipeline Performance**:
   - Use `CameraX` (`Preview` + `ImageAnalysis` with `STRATEGY_KEEP_ONLY_LATEST`).
   - State `IDLE_WAIT_BARCODE`: Run **Google ML Kit Barcode Scanning** on full frame.
   - State `WAIT_PROD_DATE`: Disable barcode scanner. Crop the center ROI (Region of Interest: 60% width, 12% height of frame) and pass ONLY the cropped `Bitmap` to the **PaddleOCR (PP-OCRv4 Mobile)** engine, followed by Regex extraction and 2-frame voting.

---

## 2. Tech Stack & Dependencies (`gradle/libs.versions.toml`)

Configure the project using Kotlin 1.9.22+, Jetpack Compose (Material 3), Coroutines/Flow, Hilt (DI), Room, WorkManager, Retrofit/OkHttp, CameraX, ML Kit Barcode, and PaddleOCR4Android.

```toml
[versions]
agp = "8.3.0"
kotlin = "1.9.22"
coreKtx = "1.12.0"
lifecycleRuntimeKtx = "2.7.0"
activityCompose = "1.8.2"
composeBom = "2024.02.01"
room = "2.6.1"
hilt = "2.50"
camerax = "1.3.2"
mlkitBarcode = "17.2.0"
work = "2.9.0"
retrofit = "2.9.0"
okhttp = "4.12.0"
coroutines = "1.8.0"

[libraries]
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
androidx-lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycleRuntimeKtx" }
androidx-lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycleRuntimeKtx" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-material3 = { group = "androidx.compose.material3", name = "material3" }
androidx-material-icons-extended = { group = "androidx.compose.material", name = "material-icons-extended" }

# Room (Local SSOT)
androidx-room-runtime = { group = "androidx.room", name = "room-runtime", version.ref = "room" }
androidx-room-ktx = { group = "androidx.room", name = "room-ktx", version.ref = "room" }
androidx-room-compiler = { group = "androidx.room", name = "room-compiler", version.ref = "room" }

# Hilt
hilt-android = { group = "com.google.dagger", name = "hilt-android", version.ref = "hilt" }
hilt-compiler = { group = "com.google.dagger", name = "hilt-android-compiler", version.ref = "hilt" }
androidx-hilt-work = { group = "androidx.hilt", name = "hilt-work", version = "1.2.0" }
androidx-hilt-navigation-compose = { group = "androidx.hilt", name = "hilt-navigation-compose", version = "1.2.0" }

# CameraX & Vision
androidx-camera-core = { group = "androidx.camera", name = "camera-core", version.ref = "camerax" }
androidx-camera-camera2 = { group = "androidx.camera", name = "camera-camera2", version.ref = "camerax" }
androidx-camera-lifecycle = { group = "androidx.camera", name = "camera-lifecycle", version.ref = "camerax" }
androidx-camera-view = { group = "androidx.camera", name = "camera-view", version.ref = "camerax" }
mlkit-barcode-scanning = { group = "com.google.mlkit", name = "barcode-scanning", version.ref = "mlkitBarcode" }

# Background Sync & Network
androidx-work-runtime-ktx = { group = "androidx.work", name = "work-runtime-ktx", version.ref = "work" }
retrofit = { group = "com.squareup.retrofit2", name = "retrofit", version.ref = "retrofit" }
retrofit-converter-gson = { group = "com.squareup.retrofit2", name = "converter-gson", version.ref = "retrofit" }
okhttp-logging = { group = "com.squareup.okhttp3", name = "logging-interceptor", version.ref = "okhttp" }
```

*Note on OCR Dependency*: Add JitPack repository in `settings.gradle.kts` (`maven { url = uri("https://jitpack.io") }`) and include `implementation("com.github.equationl.paddleocr4android:paddleocr4android:v1.1.1")` (or create a clean `OcrEngine` interface with ML Kit Text Recognition v2 fallback so compilation always succeeds before downloading `.nb` model assets).

---

## 3. Directory & Package Structure

Generate the project using the following clean package layout under `com.shelfguard.app`:

```text
com.shelfguard.app/
├── ShelfGuardApp.kt                  # @HiltAndroidApp + WorkManager Configuration
├── MainActivity.kt                   # Permission handling + Single Activity Host
├── core/
│   ├── feedback/
│   │   └── FeedbackManager.kt        # SoundPool (Beep/Error), Vibrator (Short/Long), Offline TTS
│   └── util/
│       ├── ProductionDateParser.kt   # OCR string cleaning, Regex extraction, date validation
│       ├── BlindKeypadParser.kt      # 4-digit (MMDD) & 6-digit (YYMMDD) parser
│       ├── DateOcrVoter.kt           # Sliding window multi-frame voter (2-of-4 consistency)
│       └── ExpiryCalculator.kt       # Shelf-life math & auto-tier warning day calculation
├── data/
│   ├── local/
│   │   ├── AppDatabase.kt            # Room Database (WAL mode enabled)
│   │   ├── entity/
│   │   │   ├── ProductEntity.kt      # SKU master data
│   │   │   ├── BatchEntity.kt        # In-shelf expiry batch record
│   │   │   └── SyncMutationEntity.kt # Offline outbox queue for cloud sync
│   │   └── dao/
│   │       ├── ProductDao.kt
│   │       ├── BatchDao.kt
│   │       └── SyncMutationDao.kt
│   ├── remote/
│   │   ├── BarcodeLookupApi.kt       # RollToolsApi & OpenFoodFacts fallback API
│   │   └── CloudSyncApi.kt           # Supabase / REST batch upsert & pull endpoints
│   ├── repository/
│   │   └── ShelfRepository.kt        # Offline-First coordinator (Room + Outbox enqueue)
│   └── sync/
│       ├── CloudSyncWorker.kt        # CoroutineWorker pushing SyncMutationEntity & pulling deltas
│       └── DailyExpiryCheckWorker.kt # Daily 07:30 AM local notification generator
├── di/
│   ├── DatabaseModule.kt
│   └── NetworkModule.kt
├── vision/
│   ├── RoiBitmapCropper.kt           # Fast YUV_420_888 to cropped ARGB Bitmap converter
│   ├── OcrEngine.kt                  # Wrapper for PaddleOCR4Android (PP-OCRv4 mobile)
│   └── DualModeFrameAnalyzer.kt      # CameraX ImageAnalysis.Analyzer switching Barcode / OCR
└── ui/
    ├── navigation/
    │   └── AppNavigation.kt          # Bottom Navigation: [极速理货, 临期巡检, 商品字典, 同步设置]
    ├── scanner/
    │   ├── ScannerViewModel.kt       # 4-State Machine & business logic
    │   └── ScannerScreen.kt          # Split screen: Top 35% Camera+ROI, Mid 20% Card, Bottom 45% Keypad
    ├── dashboard/
    │   ├── ExpiryDashboardViewModel.kt
    │   └── ExpiryDashboardScreen.kt  # Red/Orange/Yellow tabs, grouped by shelf zone, swipe actions
    └── catalog/
        ├── CatalogViewModel.kt
        └── CatalogScreen.kt          # CSV importer, search, manual edit
```

---

## 4. Database Schema & Entities (Exact Specifications)

### 4.1 `ProductEntity.kt` (SKU Master Table)
```kotlin
package com.shelfguard.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ShelfLifeUnit { DAY, MONTH, YEAR, EXP_ONLY }

@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey
    @ColumnInfo(name = "barcode") val barcode: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "spec") val spec: String = "",
    @ColumnInfo(name = "category_zone") val categoryZone: String = "默认货架",
    @ColumnInfo(name = "shelf_life_value") val shelfLifeValue: Int, // e.g., 6 (Months) or 180 (Days)
    @ColumnInfo(name = "shelf_life_unit") val shelfLifeUnit: ShelfLifeUnit,
    @ColumnInfo(name = "warning_days_before") val warningDaysBefore: Int, // Red/Orange threshold
    @ColumnInfo(name = "discount_days_before") val discountDaysBefore: Int, // Yellow threshold
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "sync_status") val syncStatus: Int = 1 // 0 = Synced, 1 = Dirty/Pending
)
```

### 4.2 `BatchEntity.kt` (In-Shelf Expiry Ledger)
- **Constraint**: Do NOT track item quantity. Enforce a Unique Index on `(barcode, expiry_date)` where `status = 'ACTIVE'` so scanning two boxes of the same batch merges automatically.
```kotlin
package com.shelfguard.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class BatchStatus { ACTIVE, DISCOUNTED, REMOVED, SOLD_OUT }

@Entity(
    tableName = "inventory_batches",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["barcode"],
            childColumns = ["barcode"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["barcode", "expiry_date"], unique = true),
        Index(value = ["status", "warning_trigger_date", "expiry_date"])
    ]
)
data class BatchEntity(
    @PrimaryKey
    @ColumnInfo(name = "batch_id") val batchId: String, // UUID
    @ColumnInfo(name = "barcode") val barcode: String,
    @ColumnInfo(name = "production_date") val productionDate: String?, // ISO YYYY-MM-DD
    @ColumnInfo(name = "expiry_date") val expiryDate: String,          // ISO YYYY-MM-DD
    @ColumnInfo(name = "warning_trigger_date") val warningTriggerDate: String, // ISO YYYY-MM-DD
    @ColumnInfo(name = "discount_trigger_date") val discountTriggerDate: String, // ISO YYYY-MM-DD
    @ColumnInfo(name = "status") val status: BatchStatus = BatchStatus.ACTIVE,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "handled_at") val handledAt: Long? = null,
    @ColumnInfo(name = "sync_status") val syncStatus: Int = 1
)
```

### 4.3 `SyncMutationEntity.kt` (Offline Outbox Queue)
Every local insert/update writes a serialized JSON payload into `sync_mutations` inside the same Room `@Transaction`.
```kotlin
package com.shelfguard.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sync_mutations")
data class SyncMutationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entityType: String,   // "PRODUCT" or "BATCH"
    val entityId: String,     // barcode or batch_id
    val operation: String,    // "UPSERT" or "STATUS_CHANGE"
    val payloadJson: String,  // Serialized JSON
    val createdAt: Long = System.currentTimeMillis(),
    val retryCount: Int = 0
)
```

---

## 5. Core Domain Algorithms & Parsers

### 5.1 Auto-Tier Warning Days Calculator (`ExpiryCalculator.kt`)
When a user selects a shelf life for a new product, automatically compute `warningDaysBefore` and `discountDaysBefore`:
- Total Days $\ge 365$: `warning = 30`, `discount = 45`
- $180 \le \text{Total Days} < 365$: `warning = 20`, `discount = 30`
- $90 \le \text{Total Days} < 180$: `warning = 10`, `discount = 15`
- $30 \le \text{Total Days} < 90$: `warning = 5`, `discount = 7`
- Total Days $< 30$: `warning = 1`, `discount = 2`

Expiry Date Calculation:
- If `ShelfLifeUnit.MONTH`: Use `prodDate.plusMonths(value.toLong())` (accurate natural calendar month math).
- If `ShelfLifeUnit.DAY`: Use `prodDate.plusDays(value.toLong())`.
- If `ShelfLifeUnit.YEAR`: Use `prodDate.plusYears(value.toLong())`.
- If `ShelfLifeUnit.EXP_ONLY`: Input date IS the `expiryDate`.

### 5.2 OCR Regex & Character De-confusion (`ProductionDateParser.kt`)
Implement exact character normalization (`O/o/Q/D -> 0`, `I/l/| -> 1`, `Z/z -> 2`, `S/s -> 5`, `B -> 8`) and regex extraction:
- Regex pattern: `(?<!\d)(20[2-3]\d|[2-3]\d)[\s\.\-\/年]*(0[1-9]|1[0-2]|[1-9])[\s\.\-\/月]*(0[1-9]|[12]\d|3[01])[\s日]*(?!\d)`
- Filter out strings preceded by `"GB/T"`, `"SC1"`, or `"69"` (barcodes).
- Validate that parsed `LocalDate` is between `LocalDate.now().minusYears(5)` and `LocalDate.now().plusYears(3)`.

### 5.3 Blind Keypad 4/6-Digit Parser (`BlindKeypadParser.kt`)
- **4 digits (`MMDD`, e.g., `"1015"`)**: Parse with `currentYear`. If `!isExpMode` and `candidateDate.isAfter(LocalDate.now())`, automatically subtract 1 year (`candidateDate.minusYears(1)`) to handle cross-year December stock scanned in January.
- **6 digits (`YYMMDD`, e.g., `"251120"`)**: Parse year as `2000 + YY`.
- Auto-submit trigger: In `ScannerViewModel`, when digit buffer reaches length 4 and forms a valid `MMDD` (and prefix is not `"20"` or `"25"`/`"26"` waiting for 6 digits, or after a `450ms` debounce coroutine delay), automatically commit the date without requiring an Enter key press.

---

## 6. Step-by-Step Implementation Phases (Execution Order for AI Agent)

Execute the following phases sequentially. Ensure the project compiles cleanly after each phase.

### Phase 1: Project Scaffolding & Local Database Layer
1. Initialize Gradle scripts (`build.gradle.kts`, `libs.versions.toml`, `AndroidManifest.xml` with `CAMERA`, `VIBRATE`, `INTERNET` permissions).
2. Create `ProductEntity`, `BatchEntity`, `SyncMutationEntity`, and POJO `BatchWithProduct` (joining `inventory_batches` and `products`).
3. Implement `ProductDao`, `BatchDao`, and `SyncMutationDao`:
   - In `BatchDao`, write reactive `Flow<List<BatchWithProduct>>` queries for the 3-tier dashboard:
     - **RED (Expired / Today)**: `status = 'ACTIVE' AND expiry_date <= :todayIso`
     - **ORANGE (Removal Due)**: `status = 'ACTIVE' AND expiry_date > :todayIso AND warning_trigger_date <= :todayIso`
     - **YELLOW (Discount Due)**: `status = 'ACTIVE' AND warning_trigger_date > :todayIso AND discount_trigger_date <= :todayIso`
4. Implement `ShelfRepository` with `@Transaction` methods: `upsertProductWithOutbox()`, `recordBatchWithOutbox()`, and `updateBatchStatusWithOutbox()`.
5. Implement `CsvCatalogImporter` to allow bulk importing POS exported CSV files (`barcode,name,spec,category_zone,shelf_life_days`).

### Phase 2: Multimodal Feedback & Domain Utilities
1. Implement `FeedbackManager.kt` injected via Hilt:
   - Synthesize or load low-latency `ToneGenerator` / `SoundPool` tones:
     - `playBarcodeBeep()`: Short high-pitch beep (100ms).
     - `playSuccessCommit()`: Double pleasant chime + short haptic vibration (70ms).
     - `playExpiredAlert()`: Urgent alarm tone + heavy double vibration (`longArrayOf(0, 300, 100, 400)`).
   - Initialize Android `TextToSpeech` (Locale.CHINA) to speak short confirmations like `"10月15日，合格"` or `"警报，已过期"`.
2. Implement `ProductionDateParser.kt`, `BlindKeypadParser.kt`, `DateOcrVoter.kt`, and `ExpiryCalculator.kt`. Write unit tests in `src/test/` verifying edge cases (leap years, dot-matrix OCR typos like `2O26.1l.I6`, cross-year 4-digit entry).

### Phase 3: CameraX Dual-Track Vision Pipeline
1. Implement `RoiBitmapCropper.kt`:
   - Convert `ImageProxy` (`YUV_420_888`) to `Bitmap`, handling sensor rotation (`imageProxy.imageInfo.rotationDegrees`).
   - Crop strictly the center ROI rectangle: `left = width * 0.2f`, `top = height * 0.44f`, `right = width * 0.8f`, `bottom = height * 0.56f`.
2. Implement `OcrEngine.kt`:
   - Initialize `PaddleOCR4Android` with PP-OCRv4 mobile models placed in `assets/ocr_models/` (include a fallback to ML Kit Text Recognition if model files are absent so the app runs out-of-the-box).
3. Implement `DualModeFrameAnalyzer.kt`:
   - Expose `var currentMode: ScanMode` (`BARCODE_MODE` vs `DATE_OCR_MODE`).
   - In `BARCODE_MODE`: pass frame to `BarcodeScanning.getClient()`, emit barcode string.
   - In `DATE_OCR_MODE`: crop ROI bitmap -> run `OcrEngine` -> run `ProductionDateParser.extractValidDate()` -> feed into `DateOcrVoter.submitCandidate()`. When voter returns non-null `LocalDate`, invoke callback on Main thread.

### Phase 4: Streamlined Single-Handed Scanner UI (`ScannerScreen.kt`)
1. Build `ScannerViewModel.kt` managing `ScannerUiState`:
   ```kotlin
   sealed interface WorkflowStage {
       data object IdleWaitBarcode : WorkflowStage
       data class QuickArchiveNewSku(val barcode: String, val suggestedName: String) : WorkflowStage
       data class WaitProdDate(val product: ProductEntity, val existingActiveBatches: List<BatchEntity>) : WorkflowStage
       data class ExpiredInterceptAlert(val product: ProductEntity, val prodDate: LocalDate, val expiryDate: LocalDate, val daysRemaining: Long) : WorkflowStage
   }
   ```
2. Build `ScannerScreen.kt` split into 3 vertical fixed ratios for single-hand ergonomics:
   - **Top 35% (Camera Preview + Overlay)**:
     - Render `PreviewView` with initial optical zoom `cameraControl.setLinearZoom(0.2f)` (allows holding item 20cm away without macro blur).
     - Draw custom `Canvas` overlay: green laser line during `IdleWaitBarcode`; glowing yellow narrow rectangle box (`ROI`) during `WaitProdDate`.
     - Top-right floating button: **Torch Toggle (`常亮补光灯`)** that stays locked across scans.
   - **Middle 20% (Active SKU & Batch Card)**:
     - Shows current scanned product name, barcode, clickable `[保质期: X天 ✎]` chip, and existing active batches on the shelf.
     - Shows live big-font preview of typed keypad digits or OCR-detected date.
   - **Bottom 45% (Thumb Action Zone)**:
     - When in `QuickArchiveNewSku`: Display large one-tap shelf-life pills (`[7天]`, `[15天]`, `[30天]`, `[3个月]`, `[6个月]`, `[9个月]`, `[12个月]`, `[18个月]`, `[24个月]`, `[仅录到期日EXP]`).
     - When in `WaitProdDate`:
       - Top quick-bar: `[同上件日期]`, `[今天]`, `[昨天]`, and mode toggle `[录生产日期 / 录到期日]`.
       - Large 3x4 numeric keypad (`0-9`, `清空`, `退格`) with `64.dp` button height for zero-look thumb typing.
   - **Undo Snackbar**: After auto-commit, display a persistent bottom bar for 4 seconds showing `"已录入: 蒙牛纯牛奶 (到期: 2026-11-16) [撤销]"` while the camera is already scanning the next item.

### Phase 5: 3-Tier Expiry Inspection Dashboard (`ExpiryDashboardScreen.kt`)
1. Top Filter Tabs with badge counts:
   - `🔴 立即下架 (已过期/今日到期)`
   - `🟠 临期预警 (达下架期)`
   - `🟡 促销打折 (达促销期)`
2. Group items by `product.categoryZone` (Sticky Headers: e.g., `📍 A区-乳品冷柜 (4件)`).
3. Each batch card displays: Product Name, Barcode, **Production Date** (highlighted so the clerk can find the exact package on the shelf), **Expiry Date**, and **Remaining Days badge**.
4. Action buttons on each card (or Swipe-to-Dismiss):
   - `[已下架]` -> Updates status to `REMOVED`, enqueues sync mutation.
   - `[架上已售罄]` -> Updates status to `SOLD_OUT`, enqueues sync mutation.
   - `[已贴折价签]` -> Updates status to `DISCOUNTED`, enqueues sync mutation.

### Phase 6: Cloud Sync Engine & Background Workers
1. Implement `BarcodeLookupApi.kt`:
   - Primary endpoint: RollToolsApi (`https://www.mxnzp.com/api/barcode/goods/details?barcode={code}`)
   - Secondary fallback: OpenFoodFacts (`https://world.openfoodfacts.org/api/v2/product/{code}.json`)
   - When an unknown barcode is scanned in `IdleWaitBarcode`, query API with a `1200ms` timeout. If offline or timed out, default name to `"待命名商品 ($barcode)"` so the clerk's workflow is NEVER blocked.
2. Implement `CloudSyncWorker.kt` (`CoroutineWorker`):
   - Triggered via `WorkManager` with `NetworkType.CONNECTED` constraint whenever `ShelfRepository` writes to `sync_mutations`, plus a periodic 15-minute sync.
   - Step 1 (Push): Read pending rows from `sync_mutations` in batches of 50, POST to Supabase/Cloud REST endpoint (`/rest/v1/products` & `/rest/v1/inventory_batches` with `Prefer: resolution=merge-duplicates`), delete pushed mutations, and mark `sync_status = 0`.
   - Step 2 (Pull): Fetch cloud records where `updated_at > last_sync_timestamp` and upsert into local Room database.
3. Implement `DailyExpiryCheckWorker.kt`:
   - Scheduled daily at 07:30 AM local time. Queries `BatchDao` for count of RED and ORANGE items and fires a high-priority Android Notification (`"今日有 X 个批次商品需下架巡检"`).

---

## 7. Verification & Acceptance Criteria (Self-Check for AI Agent)

Before completing the task, verify the generated code against these criteria:
- [ ] **No Blocking Modals**: Confirm there are zero `DatePickerDialog` or blocking "Save" confirmation dialogs in the normal scanning flow.
- [ ] **Airplane Mode Resilience**: Ensure scanning, quick archiving, 4-digit keypad entry, OCR recognition, and dashboard status updates work with 100% functionality when network is disconnected.
- [ ] **Idempotent Batch Merging**: Confirm scanning the same barcode + entering the same production date twice updates the existing `ACTIVE` batch rather than creating duplicate rows.
- [ ] **Expired Stock Interception**: Confirm that entering a production date resulting in an already-expired or within-warning-threshold batch triggers `ExpiredInterceptAlert` (full red UI warning + alarm vibration) instead of silently committing.