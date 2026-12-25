# PocketLedger

面向多币种日常记账的极简 Android（Jetpack Compose + Material 3）本地记账应用，支持实时/历史汇率折算、月度/年度报表与 CSV 导出、自定义 Emoji 分类与常用币种、左滑模板一键记账、2×2 Jetpack Glance 桌面小组件及微信/支付宝通知栏自动记账。

---

## 1. 技术栈与强约束（维护时严禁随意变更）

- **构建与语言**：AGP `9.5.3`（内置 Kotlin 支持，**严禁添加旧版 `kotlin-android` 插件**）、Kotlin `2.2.10`、Java 11、`minSdk = 36`、`targetSdk = 37`
- **UI 层**：Jetpack Compose（BOM `2026.02.01`）+ Material 3（**严禁切回 XML Views**）
- **持久化**：Room `2.8.4` + KSP2 `2.3.6`（**严禁改用 `kapt`**），当前数据库版本 `version = 3`
- **桌面小组件**：Jetpack Glance `1.2.0`（`glance-appwidget` + `glance-material3`）
- **汇率数据源**：Frankfurter API（`https://api.frankfurter.dev/v1`）+ 本地 `SharedPreferences` 缓存兜底

---

## 2. 项目结构与核心模块

源码位于 `app/src/main/java/com/example/pocketledger/`：

### 核心数据与持久化
- `Transaction.kt`：账单实体 `Transaction`、`TransactionType`、`RateStatus` 状态机、基础币种常量 `BASE_CURRENCY_CODE = "CNY"`，以及跨币种折算方法 `effectiveRate` / `effectiveBaseAmountInCents`。
- `LedgerConfigEntities.kt`：币种表 `CurrencyEntity`、分类表 `CategoryEntity`（含自定义 Emoji `icon`）、模板表 `TransactionTemplateEntity`、内置种子数据 `DefaultLedgerSeed`、最常用 3 币种计算 `CurrencySelectorLogic` 与模板转账单工具 `TemplateTransactionBuilder`。
- `LedgerDatabase.kt`：Room `version = 3` 数据库、`TransactionDao` / `CategoryDao` / `CurrencyDao` / `TemplateDao`，以及无损迁移 `MIGRATION_1_2`、`MIGRATION_2_3` 与首次建库种子回调。
- `ExchangeRateService.kt` & `RateCache.kt`：Frankfurter 实时/历史汇率请求（含官方支持币种白名单过滤）与 `SharedPreferences` 离线汇率缓存。

### 统计、导出与搜索逻辑
- `MonthlyStats.kt` & `YearlyStats.kt`：月度/年度时间区间与聚合统计（总收支、结余、分类占比、1~12 月收支趋势点）。
- `CsvReportExporter.kt`：UTF-8 BOM + RFC 4180 转义的月度/年度 CSV 生成器，基于 `ContentResolver` + SAF 零权限写入。
- `TransactionSearch.kt` & `LedgerListGrouping.kt`：多关键词分类/备注搜索、按日分组小计（今天/昨天/历史日）与小组件 DeepLink URI 解析。

### UI 主题、组件与页面
- `ui/theme/Color.kt`、`Theme.kt`、`Type.kt`：Light/Dark 双模式「石板青灰 `#3B5B63` + 鼠尾草绿 `#566B62`」语义色板、`LedgerSemanticColors`、等宽数字 `tnum` 排版与 Edge-to-Edge 系统栏明暗同步。
- `ui/components/LedgerDesignComponents.kt`：极简 1dp 细边框卡片 `LedgerCard`、币种徽章 `CurrencyBadge`、汇率状态徽章 `RateStatusBadge`、Emoji 分类头像 `CategoryAvatar` 与日期分组头 `DateSectionHeader`。
- `MainActivity.kt`：应用入口、DeepLink（`pocketledger://quick-add`）路由、底部三 Tab 导航（账单明细 / 报表&统计 / 流水搜索）、首页当月总览与日期分组明细、待整理自动记账提示条。
- `TemplateSheets.kt` & `ConfigDialogs.kt`：大字号 5 段式记账表单（支出收入 → 金额 → 币种汇率子弹窗 → 日期时间子弹窗 → 分类二级菜单与备注）、左滑常用模板页、自定义币种/Emoji 分类管理弹窗。
- `ReportsScreen.kt`、`MonthlyStatsScreen.kt`、`TransactionSearchScreen.kt`：月度/年度左右滑动报表页（原生 Compose `Canvas` 分类环形图与 1~12 月双折线图）、流水搜索页。

### 桌面小组件与自动记账
- `widget/PocketLedgerWidget.kt` & `PocketLedgerWidgetReceiver.kt`：2×2 Glance 小组件（当月折算支出/收入 + 「+ 记一笔」按钮，适配深浅色）与 `WidgetUpdater.refreshAll`。
- `auto/NotificationPaymentParser.kt`：微信/支付宝纯本地支付通知正则解析器（防误报、收支判定、多币种与裸数字兜底、商户备注提取）。
- `auto/PaymentNotificationListenerService.kt`：Android `NotificationListenerService` 监听入库服务、多字段通知正文提取、掉线自动重连与强制唤醒。
- `auto/AutoBookkeepingPrefs.kt` & `auto/AutoBookkeepingDialog.kt`：开关与 60 秒防重存储、权限/连接态实时检测、模拟测试通知发送器及最近 6 条诊断日志。

### 资源与单元测试
- `app/src/main/res/drawable/ic_launcher_*.xml`：米白底（`#FAF8F5`）+ 红色货币符号（`#C63D38`）自适应图标。
- `app/src/main/res/xml/pocket_ledger_widget_info.xml`：2×2 小组件元数据配置。
- `app/src/test/java/com/example/pocketledger/`：全部 19 个 JVM 单元测试（`MonthlyStatsAndCsvTest`、`CustomConfigAndTemplateTest`、`YearlyStatsAndSearchTest`、`UiGroupingAndDeepLinkTest`、`NotificationPaymentParserTest`）。

---

## 3. 构建、测试与运行命令

在项目根目录（Windows PowerShell）执行：

```powershell
# 运行全部本地单元测试（19 个用例）
.\gradlew.bat testDebugUnitTest

# 编译 Debug APK（AGP 9.5.3 输出于 app/build/intermediates/apk/debug/app-debug.apk）
.\gradlew.bat assembleDebug

# 直接安装到 USB 连接的 Android 16+ 设备
.\gradlew.bat installDebug

# 编译已签名 Release APK（需本地存在 keystore.properties 与 keystore/*.jks）
.\gradlew.bat assembleRelease
```

### 签名与敏感文件说明
- `keystore/`、`keystore.properties`、`*.jks`、`release/`、`local.properties` 均已加入 `.gitignore`，**切勿提交到 Git**。
- 无 `keystore.properties` 时，项目仍可正常编译 Debug 与未签名 Release；存在时自动签名，可复制到 `release/PocketLedger-vX.Y.apk` 上传至 GitHub Releases 供换机直接下载。

### 权限与真机使用前提
- `INTERNET`：同步 Frankfurter 实时/历史汇率。
- `POST_NOTIFICATIONS`：仅在「自动记账」弹窗点击模拟通知测试时按需申请。
- `BIND_NOTIFICATION_LISTENER_SERVICE`（系统「通知使用权」）：
  - 侧载安装 APK 在 Android 13+/16 上需先在「应用信息 → 右上角 ⋮ → **允许受限设置**」解锁，再开启通知使用权。
  - 长期保活建议：应用信息 → 电池设为「无限制」、开启自启动、多任务卡片上锁；微信内开启「消息通知 → 通知显示消息详情」。
- CSV 导出基于原生 `ActivityResultContracts.CreateDocument("text/csv")`，**无需任何存储权限**。

---

## 4. 关键设计决策与踩坑记录

1. **金额一律使用 `Long`（分）存储**
   - 账单、模板、月/年统计、搜索汇总全部用 `Long` 累加，严禁浮点存账；CSV 金额通过整数除法/取模 `formatCentsPlain` 格式化，避免小数精度漂移与地区逗号分隔符问题，文件头加 UTF-8 BOM（`\uFEFF`）防止 Excel/WPS 中文乱码。
2. **汇率状态机与非支持币种兜底**
   - 过去/当天/手动改汇率/自动记账默认 `LOCKED`；未来日期默认 `ESTIMATED`，到期打开 App 同步汇率时自动结算转 `LOCKED`。
   - `ExchangeRateService` 仅将 `FRANKFURTER_SUPPORTED_CODES` 内的外币拼入 API 请求，避免用户自定义的 `MOP` 等非 ECB 币种导致整次汇率同步报错。
3. **Room 升级与 Schema 强校验**
   - **严禁使用 `fallbackToDestructiveMigration()`**。
   - `v2 → v3` 新增 `CategoryEntity.icon` 时，实体必须标注 `@ColumnInfo(defaultValue = "''")` 才能与 `MIGRATION_2_3` 的 `ALTER TABLE categories ADD COLUMN icon TEXT NOT NULL DEFAULT ''` 完全匹配；后续每次改表后需核对 KSP 生成的 `app/build/generated/ksp/debug/kotlin/com/example/pocketledger/LedgerDatabase_Impl.kt`。
4. **语义色板与排版一致性**
   - 关闭 `dynamicColor`，所有页面与 Glance 小组件共用 `PocketLedgerLightColorScheme` / `PocketLedgerDarkColorScheme` 与 `LedgerSemanticColors`，**禁止在 UI 组件中硬编码 `Color.Gray` 或十六进制色值**；全部金额/汇率/百分比必须带 `fontFeatureSettings = "tnum"`。
   - Compose BOM `2026.02.01` 的 Material 3 不默认自带 `material-icons-extended`，底部导航图标采用原生 `Canvas` 绘制，保持零额外图标库依赖。
5. **通知栏自动记账关键避坑**
   - **仅监听微信与支付宝**，不监听银行 App/短信，避免绑定银行卡扣费产生重复记录。
   - **正则陷阱**：千分位金额必须写为 `(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d{1,2})?`（若用 `*` 会将无逗号的 4 位数如 `1500` 截断成 `150`）。
   - **真实微信格式**：兼容 `微信支付` + `已支付28.50`（无 `¥`/无 `元`）、`[N条]` 折叠前缀，并按 `EXTRA_BIG_TEXT → EXTRA_TEXT → EXTRA_TEXT_LINES → EXTRA_MESSAGES` 顺序提取正文；双币通知（如微信汇率卡同时含 `HK$` 与 `人民币实扣`）优先按人民币实扣入账，纯外币通知按外币 + `RateCache` 入账。
   - **后台监听掉线自愈**：系统杀后台或重装包后，权限仍显示已授权但监听服务已断开；通过 `onListenerDisconnected` 调用 `requestRebind`、冷启动自愈、组件 `DISABLED → ENABLED` 强制重连以及 6 条本地诊断日志解决排查盲区。
6. **模板名称同步进备注**
   - `TemplateTransactionBuilder.resolveNote` 会把模板名称自动写入账单备注（若已有额外备注则拼为 `模板名 · 备注`），确保模板一键记账的记录可被「流水搜索」按模板名检索。

---

## 5. 已知限制与后续待办（TODO）

- **系统版本限制**：当前 `minSdk = 36`（仅适配 Android 16+，满足个人换机自用）；若未来需分享给 Android 12~15 机型，可下调 `minSdk` 并补充 `POST_NOTIFICATIONS` 与 `getParcelableArray` 的低版本分支。
- **微信前台扫码局限**：微信在前台面对面扫码支付时，微信自身有时不下发系统通知栏消息，此类场景需手动或通过模板补录。
- **后续可扩展方向**：
  - 本地整库备份与恢复（导出/导入 JSON 或 Room 快照，便于换机无缝迁移历史账单与自定义分类/模板）。
  - 自动记账商户关键词 → 自动归类规则（例如含“地铁/港铁”自动归入 `🚇 交通`，减少手动整理）。
  - 月度预算上限与超支进度提示。
  - 若当前工作区存在刚修复的自动记账重连与微信格式改动，确认真机测试通过后可提交并重新执行 `.\gradlew.bat assembleRelease` 更新 GitHub Release APK。
