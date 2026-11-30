<div align="center">

# 🛡️ 鲜盾 (ShelfGuard)

**专为商超、便利店一线理货员打造的离线优先（Offline-First）极速效期管理系统**

**简体中文** | [English](./README.en.md)

[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9%2B-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20M3-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Supabase](https://img.shields.io/badge/Cloud-Supabase-3ECF8E?logo=supabase&logoColor=white)](https://supabase.com)
[![CI/CD](https://img.shields.io/badge/CI%2FCD-GitHub%20Actions-2088FF?logo=githubactions&logoColor=white)](./.github/workflows/release.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](./LICENSE)

</div>

---

## 📖 项目简介

**鲜盾 (ShelfGuard)** 是一款面向商超、生鲜便利店与零售门店的 Android 原生商品效期管理应用。针对传统效期管理中“点选日历太慢、地下室没信号卡顿、临期商品漏检导致食安罚款”等核心痛点，鲜盾采用 **本地 Room SQLite (WAL) 单一事实来源（SSOT）+ CameraX 毫秒级视觉识别 + 单手大键位盲打** 架构，将单品效期录入压缩至 **1~2 秒/件**，并支持多门店商品字典云端共享与自动化巡检预警闭环。

---

## ✨ 核心功能亮点

### 1. ⚡ 极速理货（单手流式作业）
- **双轨视觉识别**：基于 CameraX + ML Kit，支持毫秒级条形码识别与中央 ROI 生产日期点阵字 OCR（含 4 帧滑动窗口防抖投票）。
- **大键位盲打数字键盘**：告别繁琐日历选择器，全面兼容 4 位（`MMDD` 自动跨年推导）、6 位（`YYMMDD`）与 8 位（`YYYYMMDD`）盲打，提供 350ms 防抖实时到期日预览；内置「同上件」「今天」「昨天」及「产日 | 到期」分段切换。
- **同品多批次连录模式**：开启「连录同品」开关，扫一次条码即可连续敲入同一商品的多个不同生产日期，免去反复扫码。
- **破损码兜底与今日流水**：待扫码空闲区集成 **[ 手动输条码 / 搜商品 ]**（支持后 4 位或品名模糊匹配）及 **今日已录计数 + 最近 5 条流水**，被顾客打断也能一眼续接。
- **货架分区锁定与单手人体工学**：手电筒、变焦（`1.0x/1.5x/2.0x`）与「当前理货分区锁定胶囊」统一下沉至预览区底边拇指热区；锁定分区后新建商品自动归区。
- **扫码自动抓拍实物图**：扫码瞬间自动抓拍包装图压缩为 WebP 本地保存，支持全屏放大查看与独立大快门键随时重拍。
- **快捷建档与语音防呆**：支持 14天/21天/45天/36个月及任意自定义保质期建档；提供 TTS 中文语音播报、震动反馈、4 秒撤销条及已过期商品强制弹窗拦截。

### 2. 📋 批次台账（双重视角追踪）
- **双模式切换**：支持「🕒 录入时间倒序」流水追踪与「📦 按商品维度」聚合展开查看。
- **纠错与流转**：支持直接修改错录批次的生产/到期日期并自动重算预警日，支持一键变更状态（在架 / 折价 / 下架 / 售罄）与删除记录。

### 3. 🛡️ 临期分级巡检（食安合规闭环）
- **三级红/橙/黄看板**：按货架分区吸顶分组展示 `🔴 立即下架`、`🟠 临期预警`、`🟡 促销打折`，底部导航栏实时显示红+橙待处置数字角标。
- **食安防呆与误触撤销**：已过期商品自动隐藏「已贴折价签」按钮防止合规隐患；任意处置操作后提供 4 秒撤销条。
- **一键复制巡检日报**：自动生成按货架分区与紧迫程度排版的纯文本日报，直接粘贴发微信工作群向店长汇报。
- **定时 + 手动巡检**：支持每日 07:30 后台自动早报通知，并可在巡检页一键「手动巡检」即时触发扫描与系统通知。

### 4. ⚙️ 灵活阶梯预警与打折规则
- **6 档保质期阶梯可调**：涵盖 1 年以上、半年~1 年、3~6 个月、1~3 个月、短保及仅录到期日（EXP），其中**大于等于 6 个月商品默认提前 60 天预警下架、提前 90 天打折促销**。
- **一键联动重算**：调整全局阶梯或单品专属阈值后，可一键重新推算本地所有在架批次的预警与打折触发日期。

### 5. 🏪 多店多用户协同与数据安全
- **免短信多租户账号体系**：采用「门店码 + 工号/账号 + 密码」（服务端 pgcrypto bcrypt 加密 + 会话 Token），0 短信费用、支持离线持久化会话，亦支持「单机体验模式」。
- **精准数据隔离策略**：
  - **商品字典**：按 `store_id` 隔离，**同店员工实时共享**（一人建档，全员免录），未知条码兜底查询云端 69 码底库；
  - **在架批次**：**个人/设备独占，不跨员工混淆**；
  - **实物照片**：仅存手机本地私有目录。
- **无损全量备份与在线自动更新**：支持导出/还原包含数据库与实物照片的完整 ZIP 备份包；集成 GitHub Actions + GitHub Releases 自动构建分发（R8 瘦身 + ABI 拆包）与 App 内按架构检查更新。

---

## 🏗️ 系统架构

```mermaid
flowchart LR
    A["CameraX 预览 / ML Kit 扫码"] --> B["本地 Room SQLite (WAL SSOT)"]
    B -->|已知商品| C["盲打键盘 / 连录模式 / ROI OCR"]
    B -->|未知商品| D["云端 69 码底库 / 一键快捷建档"]
    D --> C
    C -->|阶梯算法 + 过期拦截| E["本地落盘 + 语音/震动 + 4秒撤销"]
    E --> F["临期三级巡检 / 批次台账 / 日报导出"]
    B -->|商品字典 Outbox| G["WorkManager 后台增量同步"]
    G <-->|按 store_id 隔离共享| H["Supabase 云端数据库"]
```

---

## 🛠️ 技术栈

| 领域 | 技术选型 |
| :--- | :--- |
| **开发语言 & UI** | Kotlin, Jetpack Compose, Material Design 3 |
| **架构模式** | MVVM + Offline-First SSOT + Hilt 依赖注入 |
| **本地持久化** | Room (WAL 模式), SharedPreferences |
| **视觉与扫码** | CameraX, Camera2Interop, Google ML Kit (Barcode & Text Recognition) |
| **图片处理** | Coil Compose, WebP 压缩本地私有存储 |
| **后台调度** | AndroidX WorkManager (周期云同步 & 每日 07:30 巡检提醒) |
| **云端与分发** | Supabase (PostgreSQL PostgREST / RPC), GitHub Releases, OkHttp, Gson |
| **自动化交付** | GitHub Actions CI/CD, Python 3 零依赖发布脚本 |

---

## 🚀 快速开始

### 1. 环境要求
- Android Studio Hedgehog / Iguana 及以上
- JDK 17
- Android SDK API 34 (最低支持 Android 8.0 / API 26)

### 2. 本地编译与单元测试
```bash
# 克隆仓库
git clone https://github.com/wade6716/ShelfGuard.git
cd ShelfGuard

# 运行全部单元测试
./gradlew testDebugUnitTest

# 构建 Release APK
./gradlew assembleRelease
```

### 3. 云端数据库与安全凭据配置（可选）
本项目默认支持 **100% 离线单机编译运行**，源码中不包含任何生产密钥或签名私钥。如需开启多门店字典共享与版本元数据分发：
1. 在 Supabase Dashboard 的 **SQL Editor** 中执行 [`supabase_schema.sql`](./supabase_schema.sql)，初始化多店表、`app_sessions` 会话表及 `SECURITY DEFINER` 安全 RPC。
2. 复制 [`local.properties.example`](./local.properties.example) 为 `local.properties` 并填入你自己的 `SUPABASE_URL` 与 `SUPABASE_PUBLISHABLE_KEY`（`local.properties` 已被 `.gitignore` 忽略，切勿提交）。

### 4. 自动化打包与发版 (GitHub Actions + GitHub Releases 分发)
采用 **GitHub Releases 托管 APK 二进制（R8 混淆压缩 + `arm64-v8a` / `armeabi-v7a` 按架构拆包，突破 Supabase 50MB 限制）+ Supabase 仅存轻量版本元数据** 方案：
- 在 GitHub 仓库 `Settings -> Secrets and variables -> Actions` 配置以下 Secrets：
  - `ANDROID_KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`（签名私钥，未配置时自动降级为 debug 签名）
  - `SUPABASE_URL`、`SUPABASE_PUBLISHABLE_KEY`、`SUPABASE_SERVICE_ROLE_KEY`（可选，用于注入官方云节点与写入 `app_releases` 元数据）
- 推送形如 `v1.0.x` 的 Git Tag 即可触发 [`.github/workflows/release.yml`](./.github/workflows/release.yml)：
```bash
git tag -a v1.0.8 -m "Release v1.0.8"
git push origin v1.0.8
```

---

## 📄 开源协议

本项目基于 [MIT License](./LICENSE) 开源。

---

## 📁 目录结构

```text
ShelfGuard/
├── .github/workflows/
│   └── release.yml                # GitHub Actions 自动打包与 GitHub Releases 分发流水线
├── app/src/main/java/com/shelfguard/app/
│   ├── core/                      # 认证哈希、阈值规则、语音反馈、图片存储、自动更新
│   ├── data/                      # Room 数据库/DAO/Entity、仓库层、备份、云同步与定时巡检
│   ├── vision/                    # CameraX 双轨帧分析器、ROI 裁剪、OCR 引擎
│   └── ui/                        # Compose 界面 (极速理货/批次台账/临期巡检/商品字典/设置/账号)
├── scripts/
│   ├── import_seeds_to_supabase.py    # 69 码商品种子库批量导入工具
│   └── publish_release_to_supabase.py # 版本元数据登记与发布辅助脚本
├── supabase_schema.sql            # Supabase PostgreSQL 完整建表与认证 RPC 脚本
├── USER_GUIDE.md                  # 一线理货员最佳实践使用手册
└── PLAN.md                        # 系统初始架构设计文档
```

---

## 📚 相关文档

- 📖 [一线理货员使用教程手册 (`USER_GUIDE.md`)](./USER_GUIDE.md)
- 🏛️ [架构设计蓝图 (`PLAN.md`)](./PLAN.md)
- 🗄️ [Supabase 数据库 DDL (`supabase_schema.sql`)](./supabase_schema.sql)
