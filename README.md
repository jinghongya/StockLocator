# 仓位速查（StockLocator）

离线万级物料储位极速检索与现场建档 App。包名 `com.cw.stocklocator`，应用名与界面标题均为「仓位速查」。
按 PRD v1.6 实现 M1–M5：内存极速检索、卡片展示、新增/识标、Excel 导入导出、设置。

## 技术栈

| 项 | 选型 |
|---|---|
| 语言 / UI | Kotlin 2.0.21 + Jetpack Compose（Material3，Compose BOM 2024.09.00） |
| 构建 | AGP 8.7.3 / Gradle 8.9 / JDK 17 / KSP |
| 存储 | Room 2.6.1（`materials` + `locations` 两表）+ DataStore（设置） |
| 检索 | 纯内存 `SearchIndex`（10k 条常驻，禁止查询期 SQL LIKE） |
| 拍照识标 | CameraX 1.3.4 + ML Kit `text-recognition-chinese:16.0.1`（bundled，完全离线） |
| 云端识标 | Gemini `gemini-2.5-flash`（OkHttp 4.12，失败自动降级本地 OCR） |
| 表格 | 自研 `XlsxReader` / `XlsxWriter`（零 POI 依赖，可 JVM 单测）+ `CsvReader`（UTF-8 → GB18030 回退） |
SDK：`minSdk 26`、`compileSdk / targetSdk 35`、`versionName 1.0.36`。**仅 Light 色板**，不跟随系统深色。

## 构建

环境变量与 SDK 路径（本机已装于工作区外 `C:\AndroidDev`）：

```powershell
$env:JAVA_HOME='C:\AndroidDev\jdk-17'
$env:ANDROID_HOME='C:\AndroidDev\sdk'
```

`local.properties` 已写 `sdk.dir=C:/AndroidDev/sdk`；`gradle.properties` 已写 `org.gradle.java.home=C:/AndroidDev/jdk-17`。
换机器时改这两处，或直接用 Android Studio 打开工程（wrapper 已生成）。

```powershell
cd E:\CW\StockLocator
.\gradlew.bat :app:assembleDebug          # 产物 app/build/outputs/apk/debug/app-debug.apk
.\gradlew.bat :app:testDebugUnitTest       # 单元测试（46 个用例）
.\gradlew.bat :app:assembleRelease         # 产物 app/build/outputs/apk/release/app-release-unsigned.apk
```

### 国内镜像说明

`dl.google.com` / `services.gradle.org` / `repo.maven.apache.org` 在本机网络下不可达，因此：

- Gradle 发行版：`gradle/wrapper/gradle-wrapper.properties` → 腾讯云 `https://mirrors.cloud.tencent.com/gradle/gradle-8.9-bin.zip`
- Maven 仓库：`settings.gradle.kts` 中 `google()` / `mavenCentral()` / `gradlePluginPortal()` 全部替换为阿里云 `maven.aliyun.com/repository/{google,public,gradle-plugin}`
- Android SDK 组件来自腾讯云 `AndroidSDK` 镜像（Google 仓库实时镜像），许可文件已写入 `sdk/licenses/`

## 实测数据（本机 JDK 17.0.2 / Gradle 8.9 / Windows）

### 检索性能（10,000 条合成物料，`SearchIndexTest.perfOn10k`）

| 场景 | p50 | p95 | max |
|---|---|---|---|
| 热查询（索引常驻，4000 次查询） | **0.67 ms** | 4.75 ms | 14.99 ms |
| 冷路径（每次重建索引+查询，200 轮） | 12.75 ms | 17.62 ms | 19.22 ms |

对照 PRD 指标（单次检索 < 30 ms）：热路径 p95 为 4.75 ms，约为指标的 1/6。
冷路径含建索引开销，仅在导入/刷新瞬间发生。测试断言阈值：热 p95 < 30 ms、冷 p95 < 300 ms。

### 单元测试

`testDebugUnitTest`：**52 个用例全绿，11 个测试类**。

- `SearchIndexTest`：跨字段（含储位）/ 多关键词 AND / 大小写不敏感 / 空查询全量 / 编码全等优先 / 储位自然序 / 10k 性能
- `CsvReaderTest`：UTF-8+BOM、GB18030 回退、引号转义、分号分隔、尾部空行
- `XlsxRoundTripTest`：自研 Writer→Reader 回环（含 `& < > "` 转义）+ 直连表头映射
- `HeaderMapperTest`：别名精确匹配、列名噪声归一、二轮包含命中、列不重复占用、缺字段检测
- `ImportPlannerTest`：模式 A 自建升级去标、模式 B 全量、空储位回填旧值、库存结构化、空编码跳过与文件内重复计数
- `NewStorageColumnTest`：新储位优先于旧储位、0/占位符储位清洗
- `RealWorkbookImportTest`：真实表 3901 行端到端（映射 / 逐行储位核对 / 检索）
- `NaturalOrderTest` / `StockParserTest` / `LabelParserTest` / `LocationFilterTest`（储位子弹窗筛选：无条数上限、区段口径取自库内 `zone`）

### 导出文件第三方校验

`XlsxWriter` 产出的 xlsx 已用 Python `openpyxl 3.1.5` 独立读取验证：工作表名、`A1:F3` 维度、3 行 6 列数据与中文全部正确，
`& < > "` 与 `×` 等特殊字符无损（说明自研 OOXML 的 XML 转义与 inlineStr 写法符合规范，Excel/WPS 亦应可直接打开）。

### APK 体积

| 变体 | 体积 | 说明 |
|---|---|---|
| debug | **32.32 MB** | 含 Compose ui-tooling（v1.0.26 交付物实测，33,885,474 字节；SHA-256 `ADDE0A035DE03BDF1868397BAF97DE326FA779FD008B55527985DDDFF6FE6E3A`） |
| release（未签名） | **28.42 MB** | 未开 R8（`isMinifyEnabled = false`） |

体积主要来自 ML Kit bundled 中文 OCR 原生库。已用 `ndk.abiFilters` 只保留 `arm64-v8a` + `armeabi-v7a`，
剥离 x86/x86_64（约 22 MB 模拟器死重）后由 54.5 MB 降至上表数值，低于 45 MB 预算。
如需更进一步：开启 `isMinifyEnabled = true` 并保留现有 `proguard-rules.pro`（ML Kit/Gemini JSON 反射规则已备）。

## 目录结构

```
app/src/main/java/com/cw/stocklocator/
├── MainActivity.kt              # 入口；处理 ACTION_VIEW / ACTION_SEND（微信「用其他应用打开」）
├── StockApp.kt                  # Application
├── data/db/                     # Room：MaterialEntity / LocationEntity / DAO / AppDatabase
├── data/repo/MaterialRepository.kt   # 内存索引 + 写操作刷新 + 导入落库（模式 A/B）
├── data/search/SearchIndex.kt   # 纯内存检索：分词 AND、5 字段子串、相关度 + 自然序排序
├── data/prefs/SettingsStore.kt  # DataStore + Keystore AES-GCM 加密保存 Gemini Key
├── importexport/                # SheetTable / CsvReader / XlsxReader / XlsxWriter / HeaderMapper / ImportPlanner
├── ocr/                         # MlKitOcrEngine / GeminiOcrEngine / LabelParser / ImagePreprocessor / OcrCoordinator
├── ui/                          # AppRoot / AppViewModel / home / edit / camera / importsheet / settings / theme / components
└── util/                        # NaturalOrder / StockParser / Highlight
```

注：`ui/import` 目录下的 `ImportSheet.kt` 包名为 `com.cw.stocklocator.ui.importsheet`（`import` 是 Kotlin 关键字，不能作包名段）。

## 关键实现决策

1. **不用 POI / FastExcel**：二者依赖 `javax.xml.stream`（Android 缺失），需 shim 且 +10~15 MB。改为自研流式读写，零依赖、可 JVM 单测。
2. **顶栏与内容同色**：顶栏不再单独铺色（曾用 `#E5E5EA` 灰带，与 `#F2F2F7` 内容形成两道色带、观感割裂），改为与页面同底 `#F2F2F7`、去掉分隔线；搜索胶囊白色 + 2dp 柔和阴影，卡片白色浮于同色底之上，接近 iOS 分组列表观感。`+ 新增` / `导入Excel` 为纯文字按钮。
3. **左滑操作自研**：`detectHorizontalDragGestures` + `offset`，不用实验性 `anchoredDraggable`，稳定可预测。
4. **检索字段**：编码 / 名称 / 规格 / 储位 / 备注 五字段子串匹配，token 预小写化（PRD「任意字段」口径）。
5. **导入模式**：模式 A 保留自建并把同编码自建升级为正式数据（去 `[自建]` 角标）；模式 B 全量清空重建。
6. **编码强唯一非空**：保存前 trim + 查重，空编码直接拒绝；冲突弹「覆盖 / 合并 / 取消」。
7. **表单与设置改整页**：`新增 / 编辑物料`、`设置` 由 `ModalBottomSheet` 抽屉改为全屏页面（保存/返回常驻顶栏），避免多次上滑才能看全字段。
8. **品牌交互主色 = 黑底白字**：`AppColor.Ink`(#000000) 经 `colorScheme.primary` 统一驱动输入框光标、`TextButton`、`Switch`；主按钮（`PillButton` filled）、`Chip` 选中态、左滑「编辑」同步转黑。`PrimaryBlue` 仅保留给相机取景页快门/提示（深色背景需高辨识度）。
9. **物料卡红色描边 + 背面透光**：`shadow(elevation=10.dp, ambientColor=GlowRed@20%, spotColor=GlowRed@45%)` 制造"从卡片背面透出的红光"，再叠 `border(1.dp, GlowRed@55%)` 描边。彩色阴影依赖 `Modifier.shadow` 的 `ambientColor/spotColor`，**API 28+ 生效**；minSdk 26/27 自动回退无机型无关的灰影，描边仍有效。
10. **识标页改版式**：整页浅色底 → 顶栏（手电筒/关闭）→「智能回填模式」胶囊分段 → 取景卡（四角取景框 + 中央虚线识别区 + 白环黑心快门压卡底边）→ 识别结果预览卡（红边红透光 + `已通过 OCR 自动识别填充 N 个字段`）。识别后**不再直接跳表单**，先本页核对，点「确认回填并编辑」才进 `MaterialEditScreen`（`vm.ocrPreview` / `confirmOcrPreview` / `discardOcrPreview`）。
11. **识标页一屏不滚动（v1.0.5）**：去掉 `verticalScroll`，改「取景卡固定高度 268dp + 回填卡片常驻」——不再在识别到字段后才弹出卡片，未识别时即显示占位（`—` + 底部提示），识别后同一位置填入内容，因此布局高度恒定、不会跳动。底部「确认回填并编辑」（未识别时禁用）+「重拍」外置为外层 Column 直接子节点（内层带 `weight(1f)`），永远不被挤出屏幕。
12. **识标页从全屏 `Dialog` 改为常规全屏页（v1.0.5）**：`Dialog(usePlatformDefaultWidth=false)` 的窗口在 ColorOS/OPPO 上内容区顶部偏 83px（状态栏/挖孔）却按整屏高布局，导致底部按钮被裁掉 65~83px，`statusBarsPadding` / `screenHeightDp` / `displayMetrics` 三种修正均无效。改用与编辑页/设置页一致的 `Surface(fillMaxSize)` + `Column(fillMaxSize().statusBarsPadding())` + `BackHandler`，inset 立即正确。
13. **识标页改底部抽屉弹窗（v1.0.6）**：内容与 v1.0.5 全屏页逐项一致（顶栏 / 智能回填模式分段 / 取景卡 / 回填卡 / 底部操作条），只换容器：`Box(fillMaxSize)` → 38% 黑遮罩（`clickable(indication = null)`，点空白关闭）+ 底部对齐抽屉（顶部圆角 28dp、向上 20dp 轻阴影 ambient 10% / spot 26%、`navigationBarsPadding()` 避让手势条、`AnimatedVisibility` 上滑 280ms + 遮罩淡入 200ms）。抽屉高度取 **0.88f**：0.92f 时遮罩只剩状态栏下方约 38px 可点，且正好切开首页标题字形；0.88f 让遮罩露出完整首页标题区，点遮罩关闭才有实际可点面积（实测 `tap 360,150` 关闭成功）。高度自适应靠「内层 `Column(weight(1f))` + 取景卡 `weight(1f)`」，一屏仍不滚动（实测取景卡 183dp、操作按钮 `[40,1474][680,1570]` 全在 1604 内）。返回键由 `BackHandler` 接管，与遮罩点击、顶栏「关闭」同一出口。
14. **储位子弹窗（v1.0.7）**：识别回填后点回填卡「储位号」行弹出（`preview == null` 时该行不可点，未识别下点击不弹面板，避免"选了也不生效"的假交互）。实现要点：
    - **in-tree 浮层，不用 `Popup`/`Dialog`**：作为抽屉后的同级 `Box(fillMaxSize)` 子节点，规避 ColorOS 窗口 inset 偏移，坐标与抽屉天然一致；层内先放一层 `clickable(indication = null)` 关闭层。
    - **定位与限高**：锚点取储位行的 `boundsInRoot().bottom + 6dp`；可用底部 = `根高度 - WindowInsets.safeDrawing.getBottom()`（本机窗口上报 1652px 比可见 1604px 多 48px，不扣这 48px 面板底边会溢出屏幕约 16px）。`listHeight = min(行数, 6, floor(可用空间/44dp)) * 44dp`，只出整行不裁半行；再以 `minOf(锚点, 可用底部 - 面板高 - 10dp)` 兜底上移，保证底边永不出屏。
    - **数据源复用 `locations` 字典**（`zone/sortKey/itemCount` 由导入自动沉淀），区段胶囊由 `NaturalOrder.zoneOf` 前缀真实派生（全部/A区/B区/C区/其他区），非写死；打开时 `LaunchedEffect` 把当前储位滚到可见首位。
    - **当前值不在字典**（刚识别出的新储位）：以 `itemCount = 0` 合成首行列出并打 ✓，否则用户看不到当前选中值、以为没生效。
    - **手动输入**：底栏「＋ 手动输入新储位」展开内联输入 + 确定/取消，确定走 `pickOcrLocation(value, persist = true)` 同时沉淀进字典；键盘弹出时面板随窗口上移，不被遮挡（实测输入行 873–969、确定 503–581 均可见）。
    - **柜内点击不穿透**：抽屉 `Column` 加 `pointerInput { detectTapGestures {} }`，否则点在卡片的非交互区域会穿透到底层遮罩把整个抽屉关掉（v1.0.6 遗留缺陷，本次实测发现并修复）。
15. **储位子弹窗按点击位置向右偏移（v1.0.8）**：面板不再左右等距居中，改为跟随点击点做右向偏移，形成"从左侧探出"的层级感。规则：
    - **触发条件**：仅当 `preview != null` 且用户点击回填卡「储位号」行时采集该次点击的**行内局部 x**（`awaitFirstDown` 只观察不消费，保留 `clickable` 的点击与涟漪）；点遮罩 / 返回键关闭不改变既有偏移，下次点击重新计算。取不到宽度时退化为 `t = 0.5`。
    - **方向**：恒定向右（+X），永不向左，避免面板跑向屏幕左侧遮挡手势返回区。
    - **偏移量**：`t = clamp(tapX / 行宽, 0..1)`，`向右偏移 = 12dp × t`；落成左右不对称留白：左留白 `16dp + 偏移`、右留白 `16dp − 偏移`（最小 4dp，保证面板不出屏）。面板宽度不变，只整体平移。
    - **实测**（720px / 320dpi，1dp = 2px，基准居中时「全部」胶囊 x = 76）：点 x=120 → 78（+2px ≈ 1.1dp）、点 x=360 → 88（+12px = 6.0dp）、点 x=620 → 99（+23px ≈ 11.3dp），与公式逐点吻合；最右情形面板内容 75–691、底框 55–711，右留白 9px 不出屏。
16. **识标页去提示行 + 子弹窗去搜索框（v1.0.9）**：
     - **删提示行并上移**：移除「智能回填模式 / 端侧离线 · 图片不出手机」整行及配套 8dp 间距，下方内容整体上移——`ModeSwitch` 由 408–504 上移到 344–440，多出的 56dp 由取景卡 `weight(1f)` 吸收（卡变高、快门仍压在卡底边），回填卡与底部按钮因底部锚定位置不变（`确认回填并编辑 [40,1474][680,1570]`）。同时把顶栏副标题改写为「拍照自动识别 编码/名称/规格/储位」：11sp 下原 22 字文案在右组（手电筒 + 关闭）占位后仍溢出成「…」，改写后实测 40–398px（可用 40–452px），不再截断。
     - **删搜索框并上移**：面板移除「🔍 + BasicTextField」与配套间距，区段胶囊上移到面板顶边 +10dp；`fixedHeight` 145dp → **101dp**（胶囊 30 + 6 + 分隔 5 + 底栏 40 + 上下内边距 20）。`filtered` 简化为 `remember(entries, zone)`，`query` 状态删除——储位代码短且高度结构化，「胶囊分区 + 滚动 + 手动输入」足够定位。
     - **回归修复（删搜索框引入）**：面板高度少 44dp 后底边不再盖住底部操作条，而是落在按钮中间把「确认回填并编辑 / 重拍」切成半截字。修复为几何判定而非写死：`BottomActions` 用 `onGloballyPositioned` 上报顶边 `actionsTopPx` 给 `LocationPicker`，面板 `topPx + 面板高 > actionsTopPx` 时操作条 `alpha` 160ms 淡出为 0（关闭面板复位）。实测 3 行面板（顶 1058、高 466px、底 1524 > 操作条顶 1474）→ 操作条淡出、面板下方无残字；键盘态窗口缩高后面板随之上移，同样不留残字。
     - **审美测试结论**（uiautomator bounds + 截图终审，1dp = 2px）：① 无越界——抽屉 192–1604、面板底 1524、按钮 1474–1570 均在屏内；② 间距节奏落在 4dp 网格——标题 232–280 / 副标题 280–328 / 分段 344–440 / 取景卡顶 462 / 回填卡行距 60px(30dp) / 按钮 1474；③ 点击目标——手电筒 79.5×48dp、关闭 48×48dp、分段 155.5×48dp、快门 68×68dp、储位行 292×48dp、主按钮 226×48dp、重拍 84×48dp，全部 ≥44dp；胶囊实测 43dp（30dp 可视 + 外扩）略低于 44dp，判为可接受；④ 对齐——面板内「已存 N 种物料」右边界三行统一 666px；回填卡字段值列 192px 对齐，仅「储位号」（带 📍 的强调行）为 200px，8px 差异属有意缩进。
     - **确认非缺陷**：面板顶边实测 1058 与锚点（储位行 `boundsInRoot().bottom` = 1046 + 6dp）吻合；uiautomator 报的储位行 970–1066 是 48dp 最小触控目标外扩后的范围，不是布局边界——排查时用 `android.util.Log` 打点取真实值，避免按 dump bounds 误判。
17. **物料卡三处视觉收敛（v1.0.10）**：① **去掉红色描边**，只保留 `Modifier.shadow(10.dp, ambientColor = GlowRed@20%, spotColor = GlowRed@45%)` 的背面透光——描边（`border(1.dp, GlowRed@55%)`）在浅底上过于「框线化」，去掉后卡片靠边缘光晕与浅背景分层，红色只作为氛围色；`border` import 一并清掉。② **规格行不再显示「规格」二字**，只显示值（`text = "规格 " + item.spec` → `text = item.spec`）——规格值本身是 `GEB-01-20` / `AFG-02` 这类代码，前缀与名称行重复占宽。③ **右下角储位胶囊文字改黑**（`AppColor.LocationAmber` → `AppColor.Ink`），胶囊底仍是琥珀 `LocationAmberBg`；未设储位仍用 `TextTertiary` 灰占位。实测真机 3915 条物料：卡片无描边、四周留淡红晕；规格行 `GEB-01-20 / GEB-01-15L / AFG-02 / AFG-05` 正文；胶囊 `📍 A01L 1-1` 黑字琥珀底。

18. **识别完成后储位为空改引导语（v1.0.11）**：识标录入页 `OcrPreviewCard` 的储位值文本由 `form.location.ifBlank { "未识别" }` 改为 `form.location.ifBlank { if (onLocationClick != null) "点击此处选择储位" else "未识别" }`。判断依据是调用侧 `onLocationClick = if (preview == null) null else ({ pickerOpen = true })` —— 非空 ⟺ `preview != null` ⟺ 已识别完成，因此不新增参数，字号（15sp Bold）、`⌄` 箭头等样式逻辑一行未动（颜色在 v1.0.12 单独调整，见 #19）。三种状态：① 未识别（`preview == null`）仍显示「未识别」，储位行无 `clickable`、无 ⌄，点击无反应；② 已识别但储位为空 → 「点击此处选择储位」，`maxLines = 1` 下实测未截断（`[200,994][631,1042]`，值区可用到 652px）；③ 已识别且 OCR 填出储位 → 直接显示储位号（`LocationAmber`），不回退为标语。验证方式：临时在 `AppViewModel.openCamera()` 注入「编码/名称/规格/库存有值、储位为空」的 `MaterialForm` + `ocrFilledFields = 5` 装机取证，验证后还原并确认源码（`*.kt`/`*.kts`）无 TEMP 残留。

19. **提醒标语改用品牌蓝（v1.0.12）**：v1.0.11 的灰字标语读起来像占位符而不是可点击提示，故把 `color` 由二分 `if` 改为三分 `when`：储位非空 → `LocationAmber`；储位为空且 `onLocationClick != null`（已识别）→ `PrimaryBlue`；储位为空且未识别 → `TextTertiary`。字号（15sp Bold）、`maxLines/overflow`、`⌄` 箭头、点击区与抽屉几何一律未动，也没有给整行加按钮样式。实测：识别完成且储位为空 → `点击此处选择储位` 品牌蓝 `#007AFF`（`[200,994][631,1042]`，未截断）；未识别 → 仍灰「未识别」、无 ⌄、点击无反应。

20. **新增/编辑页改极简苹果风 + 主操作下沉底部胶囊（v1.0.13）**：`MaterialEditSheet.kt` 整体重写。① **视觉**：去掉原顶部「取消 / 标题 / 保存」工具条，改为 iOS 大标题（30sp Bold）＋ 副标题；字段从 `OutlinedTextField`（带外框与浮动 label）改为**白色分组卡 + 无边框输入行 + 0.5dp 细分隔线**——标签固定 72dp 宽（各行输入起点对齐），必填项标签后跟红色 `*`，锚点字段下方加 11sp 灰色小字说明。三张卡：编码/名称/规格、储位、库存/备注。② **底部胶囊**：`BottomCapsule` 为白色圆角 30dp 胶囊（`shadow` 14dp、黑 12%/18% 双色影子），内含「取消」（透明、`TextSecondary`）与「保存」（黑底白字 48dp 内胶囊），不再占用顶栏；`imePadding()` + `navigationBarsPadding()` 挂在胶囊容器上，键盘弹起时胶囊整体浮到键盘上方，标题与表单区收缩滚动——实测键盘态胶囊 `[166,897][232,945] / [488,897][554,945]`，收起键盘后回到底部 `y 1500–1548`。③ **唯一性与判重**：`MaterialEntity` 的 `code` 走 unique 索引、`name` 只是普通索引，数据层本来就是「**编码唯一、名称可重复**」，`repo.save` 仅按 `code` 查 `findByCode` 并返回 `conflictCode`（`NEW_ONLY`/`OVERWRITE`/`MERGE` 三选一），`submitForm` 对名称只校验非空。本次把这条规则**显式写进界面**：编码行提示「唯一项：重复会提示覆盖或合并」、名称行提示「可重复：同名不同编码视为不同物料」、页脚「带 * 为必填项；编码唯一，名称可重复。」、冲突对话框补一句「仅编码判重，名称重复不算冲突」。**未改动任何校验代码**（原本就符合），只补文案与可验证性。真机验证：输入已存在的 `601000404` → 弹「编码重复：601000404」；随后用 `A0001`/`TSTANAME` 与 `A0002`/`TSTANAME` 两次新增，两条同名记录并存（总数 3915→3917，无冲突提示），验证后两条测试数据已删除、总数回到 3915。

21. **编辑页储位改独立子弹窗 + 标题字号对齐（v1.0.14）**：① **子弹窗**：储位行从「行内展开列表 + 过滤搜索框」改为**只读展示 + 独立子弹窗**——行内只显示值（空为灰「未设置」/ 有值为 `LocationAmber`）与右侧「选择」，整行 `clickable` 打开浮层；浮层是 in-tree 浮层（非 Dialog），锚点取储位行 `onGloballyPositioned { boundsInRoot().bottom }`，`topPx = min(锚点 + 6dp, 可用高度 − 面板高 − 8dp).coerceAtLeast(8dp)`，宽度 `fillMaxWidth().padding(horizontal = 10.dp)`，`shadow(18dp) + clip(18dp)`；面板内容 = 标题栏（选择储位 / 关闭，40dp）+ 区段胶囊（全部 + 首字母去重排序、`horizontalScroll`、44dp）+ 候选列表（📍 储位 + 已存 N 种物料、行高 44dp、内部 `verticalScroll`）+ 底栏（＋ 手动输入新储位 → 输入胶囊 + 黑底「确定」，52dp）。**浮层内不含搜索框**：储位代码短且结构化，胶囊分区 + 滚动 + 手动输入足够定位。点面板外 / 关闭 / 返回键关闭，返回键由 `BackHandler` 优先关浮层、不退出页面。
    - **行数自适应与键盘态**：`visibleRows = filtered.size.coerceIn(1, maxRows)`，候选少时不留空行；`maxRows` 同时受「锚点以下剩余高度」与「`maxHeight` 总量」双重夹取，上限 4 行。踩坑：`imePadding()` 写在 `fillMaxSize()` 之后时，`BoxWithConstraints` 拿到的仍是全屏高度，键盘弹起后浮层底部落到 IME 窗口下方、点击被键盘吞掉（实测手动态点「确定」无反应）；改为 `Modifier.imePadding().fillMaxSize()` 后 `maxHeight` 反映键盘以上的真实可用高度，手动态面板自动收缩为 1 行并整体上移。
    - **标题字号**：`编辑物料` 由 30sp 降到 **16sp Bold**，与底部「保存」16sp 一致（按用户要求牺牲层级感换一致性）。实测墨迹：标题高 29px、单字宽 31.75px；「保存」高 29px、单字宽 31px。
    - **真机验证**（720×1604 / 320dpi）：浮层顶 665、4 行候选 945–1257、底栏 1281–1377，与底部胶囊（1500–1548）不重叠；区段「九楼」→ 1 条（已存 246 种物料）；点候选写入并关闭；手动态自动聚焦（`mInputShown=false→true`、`EditText focused=true`），输入 `T-9F` 点「确定」写入并收起键盘；点面板外 / 关闭 / 返回键均只关浮层。全程未保存，退出后库内仍 3915 条。
22. **长按复制的提示改位置 + 修「黑底黑字」（v1.0.15）**：① **根因**：提示走 Material3 `SnackbarHost`，正文用 `MaterialTheme.typography.bodyMedium`，而本项目 `AppTypography.bodyMedium` 里写死了 `color = AppColor.TextPrimary`（`#1C1C1E`）；`Text` 取色优先级是「显式 `color` 参数 > `LocalTextStyle.color` > `LocalContentColor`」，样式里写死的颜色会盖掉 Snackbar 的 `contentColor`，于是深色容器（M3 默认 `inverseSurface`，实测 `#322F35`）上就渲染成黑底黑字。② **修法**：`SnackbarHost` 传入自定义 `snackbar` 槽——黑胶囊（`AppColor.Ink` 纯黑、14dp 圆角、内边距 18×10dp）+ 显式 `color = AppColor.OnInk` 的 14sp 白字，不再依赖 `contentColor`；实测纯黑 `#000000` / 纯白 `#FFFFFF`，对比度 21:1。③ **位置**：由 `Alignment.BottomCenter + navigationBarsPadding + padding(bottom = 84.dp)`（屏幕底部、压在卡片和 FAB 上）改为 `Alignment.TopCenter + statusBarsPadding + padding(top = 10.dp, start/end = 20.dp)`，即状态栏正下方、屏幕上半部分居中，胶囊宽度随文案自适应（实测 `已复制编码 601000404` 文本区 `[203,123][517,171]`）。④ 只改提示本身的渲染，没动 `AppTypography` 里写死的文字色——那是全应用正文色的来源，改动面远大于本次需求。
23. **搜索结果首卡只剩半截（v1.0.16）**：① **现象**：列表滚到很靠下再搜「270」，首条卡片被裁掉上半截——名称文本 `bounds` 只剩 2px 高（`[52,391][210,393]`）。② **根因**：`HomeScreen` 的 `LazyColumn` 用的是隐式默认 `LazyListState`，`firstVisibleItemIndex` 与像素偏移跨查询保持不变；结果集从 3915 缩到 4 后索引被截断到 0，但残留的像素偏移仍在，首项就被推出视口顶部。③ **修法**：`rememberLazyListState()` 提到 `HomeScreen` 顶层传给 `LazyColumn`，并加 `LaunchedEffect(vm.query, vm.results.size)`——搜索词变化必回顶部；搜索词未变但当前索引越界（导入覆盖后变短）也回顶部；删单条（size 减 1、索引仍有效）保持原位不动。④ **真机验证**：深滚 20 屏后搜「270」→ 首卡 `610000270` 完整（编码 431–479、名称 487–535、规格 541）；搜「601」（983 条）同样从顶部开始；点 ✕ 清空 → 回到 `601000404 / A01L 1-1` 首位。

24. **设置页重排为一屏分组卡 + 删除首行小字（v1.0.17）**：`SettingsSheet.kt` 结构重写。① **问题**：旧版内容总高约 1850px，本机可视区仅 1604px（360×802dp / 1dp = 2px），底部「关于」整段与「数据」提示行落在屏外，需滚动才能看全。② **新结构**：`Surface` → `Column(statusBarsPadding)` → 顶栏（返回 / `设置` 16sp Bold / 右侧 56dp 占位）→ `Column(verticalScroll)`（`start/end = 20dp`、`top = 4dp`、`bottom = 10dp`），内容由「裸标题 + 裸控件」改为 **5 个 iOS 分组**，每段统一为 `SectionLabel`（11sp SemiBold 次要色，上 10dp / 下 6dp）+ `SettingsCard`（白 `AppColor.Card`、`RoundedCornerShape(16.dp)`、无描边）+ 段内 `Hairline`（0.5dp、`padding(start = 16.dp)`）分隔行。③ **新增/替换的布局单元**：`FieldRow`（标签固定 88dp + 13sp `BasicTextField`、行高 `heightIn(min = 46.dp)`、黑色 `SolidColor(AppColor.Ink)` 光标、placeholder 13sp `TextTertiary`、API Key 走 `PasswordVisualTransformation`）替掉原来的两个 `OutlinedTextField`（含浮动 label，每个约 53dp）；`ToggleRow` 压到 `padding(horizontal = 16.dp, vertical = 8.dp)`（13sp 标题 + 11sp 说明 + `Switch`）；`HintText` 11sp `TextTertiary`、`padding(top = 4.dp)`；数据段改成卡内一行两颗 `PillButton`。④ **识标模式段的灰槽**：两胶囊原本是「透明底 + 8% 黑描边」，直接放在白卡上几乎看不见边界（这层对比度退化是重排引入的），故在白卡内加一个 `AppColor.Background`（`#F2F2F7`）圆角 12dp、内缩 5dp 的凹槽承载胶囊——即 iOS 分段控件的标准画法；选中仍是品牌黑（实测中心像素 `#000000`），未选中透出灰槽 `#F2F2F7`。⑤ **删除首行小字**：去掉「共 N 条物料 · 纯本地存储」整行（`SettingsScreen` 的 `totalMaterials` 参数保留但已不参与渲染）。⑥ **版本号动态化**：原来写死的 `1.0.0` 改为 `PackageManager.getPackageInfo(...).versionName`，关于行显示「仓位速查 1.0.17 · 离线优先 · 数据仅存本机数据库」。⑦ **顺带修掉的真实缺陷**：`SettingsScreen` 原本是根 `Box` 的兄弟层（画在 `SnackbarHost` 之上），设置页里点「保存」/「测试连通性」的提示被设置页自己盖住、用户看不到任何反馈；把 `SettingsScreen` 移进根 `Box` 并置于 `SnackbarHost` 之前后提示正常（实测「已保存」`[317,123][404,171]` 黑底白字）。⑧ **真机实测（720×1604）**：识标模式 215–263、胶囊 303–351、Gemini 399–447、API Key 481–529、Base URL 574–622、保存/测试 674–722、提示 744–840、交互 860–908、开关行 936–1042 / 1065–1161、数据 1197–1245、按钮 1291–1339、提示 1381–1429、关于 1449–1497、版本行 1509–1557 —— 全部落在 1604 以内，底部仍余 47px 背景，一屏无需滚动（`verticalScroll` 只作矮屏兜底）。⑨ 回归：胶囊切换、保存、导入拉起 ColorOS 文件选择器（`PickerActivity`）、返回首页、搜索换词回顶全部正常；`testDebugUnitTest` 46 用例 / 10 套件全绿。

25. **云端识标从 Gemini 换成 DeepSeek-flash，并把 API/URL 内置（v1.0.18）**：① **模型口径**：`deepseek-flash`（`/models` 返回 `name = DeepSeek-V4.1-Flash`，`input_modalities = ["text","image"]`，`context_window = 1048576`）；域名 `https://api.deepseek.com`，OpenAI 兼容，鉴权 `Authorization: Bearer <key>`。② **内置凭据不进源码**：`app/build.gradle.kts` 用 `Properties` 读 `local.properties` 的 `DEEPSEEK_API_KEY`，注入 `BuildConfig.DEEPSEEK_API_KEY`；同时注入 `DEEPSEEK_BASE_URL` / `DEEPSEEK_MODEL`，**换模型只改 gradle 一处**。`local.properties` 在版本库外，缺省为空串 = 未内置。③ **请求实现**（新建 `ocr/DeepSeekOcrEngine.kt`，删除 `GeminiOcrEngine.kt`）：`POST /chat/completions`，图片按官方图像理解接口以 `image_url` + `data:image/jpeg;base64,...` 传入；**必须显式 `thinking.type = "disabled"`**——该模型 `effort.default_level = high`（默认开思考），识标这种确定性提取会被拖到十几秒；输出用 `response_format = json_object` 且提示词里出现 "json"，配合"只抄图上文字、看不清返空串"约束换取严格 JSON，返回后再做一次代码块围栏剥离兜底。④ **超时 5s → 20s**（connect 6s / read、call 20s）：原 PRD 的 5s 硬超时对云端视觉太短，会频繁降级；失败降级到 ML Kit 的逻辑未变。⑤ **旧值迁移**：`SettingsStore.normalizeBaseUrl()` 把历史上存进 DataStore 的 `generativelanguage.googleapis.com` 与空串一律回落内置默认——不迁移的话同事机器上云端识标会继续打 Google（本机已复现，迁移后设置页显示 `https://api.deepseek.com`）。⑥ **内置 Key 的生效方式**：`geminiKey` 读盘为空时回落 `DeepSeekOcrEngine.BUILT_IN_KEY`，同事装完即零配置；设置页仍可覆盖，覆盖值照旧 Keystore AES-GCM 加密落盘；提示文案改为「Key 已内置（留空即用）…」。⑦ **刻意不改的内部标识**：`OcrMode.GEMINI`（枚举名已按 `name` 落盘，改名会丢用户选择）、`AppSettings.geminiKey`、`OcrCoordinator.testGemini`；仅把引擎字段/局部变量改名 `cloud` / `attempt`（原名会与新字段互相遮蔽）。UI 文案同步为「✨ 云端 DeepSeek」「云端 DeepSeek 识别」「✦ 云端 DeepSeek 识别」，placeholder 改 `sk-…`。⑧ **实测**：PC 侧 `GET /models` → 200；PC 侧一次真实图片请求（700×260 合成标签图，JPEG 20,933B）→ 200、**879 ms**、返回 `{"code":"610000270","name":"CAC连接体","spec":"CAC075","location":"A04L 2-4"}`，四字段全中且无 markdown 包裹；真机设置页点「测试连通性」→ 顶部提示「连通正常（deepseek-flash）」，API Key 行显示掩码、Base URL 行为 `https://api.deepseek.com`，设置页仍一屏（关于段 1509–1557、屏底 1604）。⑨ **风险（已知并按用户要求接受）**：Key 编进 APK，反编译可提取，需设额度上限并控制分发范围。⑩ `testDebugUnitTest` 46 用例 / 10 套件仍全绿；源码内 `sk-` 明文为 0（只存在于 `local.properties` 与生成的 `BuildConfig`）。

26. **新增/编辑保存成功复用长按复制的提示，并把提示固定在最上层（v1.0.19）**：① **提示只有一条链路**：`AppViewModel.showToast()/toast` → `AppRoot` 的 `LaunchedEffect(vm.toast)` → `snackbar.showSnackbar(msg)` → 自绘黑胶囊（`Alignment.TopCenter` + `statusBarsPadding()` + `top 10.dp` + 左右 `20.dp`；`AppColor.Ink` 底、`AppColor.OnInk` 14sp、`RoundedCornerShape(14.dp)`），长按复制、新增保存、校验失败、设置页保存、导入导出提示全部共用。② **文案对齐**：保存成功原为 `已新增：X` / `已保存修改`，与复制的 `已复制编码 X` 句式不一致，改为 `已新增编码 X` / `已保存编码 X`（`AppViewModel.submitForm`）。③ **修层序缺陷（关键）**：`SnackbarHost` 原本是根 `Box` 的最后一个子节点，而新增/编辑页、冲突弹窗、导入页、相机页是根 `Box` 之后的兄弟层——画在提示之上。保存成功时页面同时关闭，所以多数情况还能看到；但页面开着时的提示（`编码不能为空`、`名称不能为空`、相机/识别失败）会被整页盖死。现把这些浮层统一放进根 `Box` 并排在 `SnackbarHost` 之前，提示恒为最后一层；`AlertDialog`（删除确认）仍是独立窗口，永远在最上。④ **实测（真机 PKW110，1.0.19）**：新增 ZZ9003 → 保存 → 「已新增编码 ZZ9003」`[228,123][492,171]`；同区域像素 y=115..180 抽样为纯黑 `#000000` 4898px + 纯白 `#FFFFFF` 243px；长按复制 → 「已复制编码 601000404」`[203,123][517,171]`、纯黑 5572px + 纯白 262px（同一 y 带 123–171，同一胶囊）。编码留空点保存 → 「编码不能为空」`[273,123][447,171]` 现浮在编辑页之上（改前被页面遮住）。⑤ **回归**：设置页「已保存」`[317,123][404,171]` 仍可见；`导入Excel` 仍拉起 ColorOS `PickerActivity`；3 条测试物料删除后回到 `共 3915 条物料`。⑥ `testDebugUnitTest` 46 用例 / 10 套件全绿（3 例因未设 `REAL_XLSX` 跳过）。版本 `versionCode 20 / 1.0.19`。

27. **卡片顶部右侧改为两枚胶囊：`自建` + 库存数值（v1.0.20）**：① **原因**：`MaterialCard` 顶部是单个 `Row`，编码 `Text` 用 `Modifier.weight(1f)` 撑满整行，把 `自建` 与 `库存 …` 都顶到行尾右对齐；库存为空时只渲染 `自建`，它便独占行尾、正好落在库存原本的位置（实测库存空 `自建 [616,941][658,989]`，有库存 `自建 [544,433][586,481]` + `库存 5 [596,433][668,481]`，胶囊横向漂移 72px）。② **改法**：保持右对齐，但把库存也做成胶囊、去掉「库存」二字——`自建`（10sp SemiBold，`SelfBuiltBlue` 字 / `SelfBuiltBlueBg` 底 / 圆角 4dp / padding 5×1dp）+ 5dp 间距 + 库存数值胶囊（同规格；常规 `TextSecondary` 字 + `AppColor.Background` 底，`StockParser.isZero` 为真时 `DangerRed` 字 + `DangerRed` 12% 底）。两枚胶囊紧挨、整体右对齐，编码仍 `weight(1f)` 单行省略。③ **实测（真机 PKW110，1.0.20）**：自建+5 → `自建 [572,433][614,481]`、`5 [644,433][658,481]`，胶囊底像素 `#E6F5FC` / 字 `#32ADE6`，库存胶囊底 `#F2F2F7` / 字 `#8E8E93`；非自建卡 `601000404` → `1166 [612,433][658,481]`（不再有「库存」前缀）；0 库存 → 胶囊底 `#FFE7E6`、红色字形 62px。④ 3 条测试物料删除后回到 `共 3915 条物料`；`testDebugUnitTest` 46/10 全绿。版本 `versionCode 21 / 1.0.20`。

28. **`自建` / 库存胶囊改为与储位胶囊同规格（v1.0.21）**：① **问题**：v1.0.20 的两枚胶囊用了 `RoundedCornerShape(4.dp)` + `5×1dp` 内边距 + `10sp`，而储位胶囊是 `RoundedCornerShape(50)`（全圆角药丸）+ `9×3dp` + `12sp SemiBold`，小圆角小内边距让前者看起来近正方形、与琥珀药丸风格割裂。② **改法**：两枚胶囊统一为 `RoundedCornerShape(50)` + `padding(horizontal = 9.dp, vertical = 3.dp)` + `12.sp SemiBold`，颜色口径不变（自建 `SelfBuiltBlue` 字 / `SelfBuiltBlueBg` 底；库存常规 `TextSecondary` 字 / `AppColor.Background` 底，`isZero` 时 `DangerRed` 字 / 红 12% 底）。③ **实测（真机 PKW110，1.0.21，截图逐像素量边界）**：`自建` 胶囊 86×**60px**（30dp）、`库存 12` 62×**60px**、`储位` 琥珀胶囊 170×**60px**——三者高度完全一致；三者左上角像素都是卡片白底 `#FFFFFF`、上边中点是胶囊底色，证明全圆角端头切角行为一致。④ 顶部行未被撑高（编码文本节点仍 y 437–485，与改前 433–485 同高）；测试物料删除后回到 `共 3915 条物料`；`testDebugUnitTest` 46/10 全绿。版本 `versionCode 22 / 1.0.21`。⑤ **遗留观感**：库存胶囊底色 `#F2F2F7` 在白卡上偏淡，若需更清楚可换深一档中性色（未改，等确认）。

29. **企业微信「用其他应用打开 → 仓位速查」可直接进导入流程（v1.0.22）**：① **问题**：微信里对 xlsx 选「用其他应用打开」能出现在列表里并进导入，企业微信里同样的操作看不到本应用。② **根因（三处叠加）**：(a) 原 manifest 的 VIEW 过滤器只声明了具体 mime（`application/vnd.openxmlformats-officedocument.spreadsheetml.sheet` 等），而企微实际派发的 intent 是 **`type=*/*`** 或 **完全不带 type**——Intent 带 type 时过滤器必须声明 mime 才参与匹配，仅按 host 写不生效，这两种形态一条都命中不了；(b) 企微更多走 **`ACTION_SEND` / `ACTION_SEND_MULTIPLE`**（分享到其他应用），而原应用只处理 `ACTION_VIEW`，SEND 过滤器也缺 `application/octet-stream` / `application/zip` / `application/x-zip-compressed` / `text/plain`；(c) `MainActivity` 只读 `intent.data`，SEND 系的 uri 实际在 `EXTRA_STREAM` 或 `ClipData` 里，即使命中也拿不到文件。③ **改法**：`app/src/main/AndroidManifest.xml` 新增两条 VIEW 过滤器，都按 **provider authority 白名单**（企业微信 7 个：`com.tencent.wework.external.fileprovider_supportv4`、`…_androidx`、`…external.fileprovider`、`com.tencent.wework.fileprovider`、`com.tencent.wework.shareFileProvide`、`com.tencent.wework.sharemm.fileprovider`、`com.tencent.wework.tmsdk.fileprovider`；微信 2 个：`com.tencent.mm.external.storage.provider`、`com.tencent.mm.fileprovider`）——一条不声明 mime（命中「无 type」），一条 `mimeType="*/*"`（命中「type=*/*」）；`SEND` / `SEND_MULTIPLE` 过滤器补齐上述 4 个类型。用白名单而不是全局 `*/*`，是为了不让本应用出现在图片、安装包等无关文件的「打开方式」里。`MainActivity.handleIncoming()` 重写为按 action 取 uri：`ACTION_VIEW` → `intent.data ?: clipData`，`ACTION_SEND` → `IntentCompat.getParcelableExtra(EXTRA_STREAM)`，`ACTION_SEND_MULTIPLE` → `getParcelableArrayListExtra(...).firstOrNull()`，三者最后统一走 `ClipData?.firstUri()` 兜底，再交原有「复制进 import_cache → 解析 → 预览 → 确认导入」链路。④ **实测 intent 匹配矩阵（真机 PKW110，1.0.22，`cmd package query-activities`，脚本走设备端 `.sh` 文件、参数全程带引号避免 `*/*` 被 shell 当通配符展开成 `bin/[`）**：VIEW 企微 content + `*/*` → 37 个候选、**含本应用**；VIEW 企微 content **无 type** → **只有 1 个候选，就是本应用**；VIEW + `application/octet-stream` → 2 个候选、含本应用；`SEND` + `octet-stream` → 11 个候选、含本应用；`SEND` + `*/*` → 23 个候选、含本应用；`SEND_MULTIPLE` + `octet-stream` → 9 个候选、含本应用；对照 VIEW `content://media/…` + `*/*` → 37 个候选、也含本应用（见⑥）。改前基线：企微 authority 的 VIEW 过滤器在 manifest 里根本不存在、`SEND`/`SEND_MULTIPLE` 也缺上述 4 个类型，故这些 intent 均无法命中（`SEND` 与 `SEND_MULTIPLE` + `octet-stream` 在补类型前实测未命中）。⑤ **端到端**：把真实表推进 `cache/`，`am start -a android.intent.action.VIEW -d content://com.cw.stocklocator.fileprovider/import_cache/t-e2e.xlsx -t application/octet-stream --grant-read-uri-permission` → 应用直接进导入预览页，显示 `t-e2e.xlsx` / `共 3902 行 · 11 列`（未点确认，DB 仍 3915 条；验证后 `cache/t-e2e.xlsx` 与 `/data/local/tmp/t.xlsx` 均已删除）。⑥ **局限**：只要声明了任何 mime，带 `*/*` 的 VIEW intent 就会命中所有声明了类型的过滤器（`IntentFilter.findMimeType` 对 `*/*` 恒真），所以企微若派 `*/*`，本应用会与另外 36 个候选并列出现在「打开方式」里，媒体库同理——系统规则，无法只让本应用精确出现；真正精确的形态是「无 type」，此时列表里只有本应用。**企业微信里真实点一次「用其他应用打开」仍需用户手动确认**，自动化只覆盖到匹配矩阵 + 自有 content:// 端到端。另：`query-activities` 输出里的 `name=` 是 activity 短名，判包要看 `packageName=`。⑦ `testDebugUnitTest` 46 用例 / 10 套件全绿、0 跳过。版本 `versionCode 23 / 1.0.22`。

30. **桌面图标重做：黑底货架 + 琥珀定位点（v1.0.23）**：① **问题**：旧图标是蓝色底 `#007AFF` 上四枚白方块（其中一枚淡黄），和应用「苹果风、黑为品牌主色」的整体调性完全脱节，且在 48dp 下四个等大方块的辨识度一般。② **改法**：改成标准 adaptive icon 三层——底层 `drawable/ic_launcher_background.xml`（108×108 对角渐变 `#26262A → #000000`，避免纯黑发闷）、前景 `drawable/ic_launcher_foreground.xml`（44×44 圆角货架框 + 十字分格，5dp 圆头描边，右下格一枚 `#FF9500` 定位点，与卡片储位胶囊同色）、以及新增 `drawable/ic_launcher_monochrome.xml`（同几何单色，供 Android 13+ 主题图标上色）；`mipmap-anydpi-v26/ic_launcher.xml` 与 `ic_launcher_round.xml` 补 `<monochrome>` 并把背景从 `@color/ic_launcher_background` 换成 `@drawable/ic_launcher_background`；`values/colors.xml` 里那个仅剩兼容意义的 `ic_launcher_background` 同步改 `#000000`。③ **安全区核算**：前景外框四角距中心 `√(22²+22²) ≈ 31.1dp`，落在 adaptive icon 66dp 安全圆（半径 33dp）内，圆形/圆角方/圆角矩形三种遮罩都不会裁到图形。④ **验证**：`aapt2 dump xmltree --file res/mipmap-anydpi-v26/ic_launcher.xml` 确认三层都在（background/foreground/monochrome 各指向独立 drawable），`aapt dump badging` 的 `application-icon-*` 全部指向该自适应图标；几何同构的 SVG 预览见可视化页（圆形 / 圆角方 / 圆角矩形遮罩、48/64/96px 小尺寸、浅色与深色壁纸、monochrome 三档）。⑤ **局限**：真机桌面最终圆角由 ColorOS 遮罩决定，本次未截桌面（设备当时在用户手上使用企业微信，未做任何界面操作），装机后由用户目视确认；`testDebugUnitTest` 46 用例 / 10 套件全绿。版本 `versionCode 24 / 1.0.23`。

31. **图标中心元素换成倒置水滴定位针（v1.0.24）**：① **需求**：把前景里的货架网格换成倒置水滴（地图 pin：圆头在上、尖角朝下），背景渐变与三层自适应图标结构不动。② **改法**：只动两个 drawable。`drawable/ic_launcher_foreground.xml` 换成单个 `<path>`：`android:fillColor="#FFFF9500"` + `android:fillType="evenOdd"` + `android:pathData="M67.64,50.25 A15,15 0 1 0 40.36,50.25 L54,80 Z M54,38.6 A5.4,5.4 0 1 1 53.99,38.6 Z"`；`drawable/ic_launcher_monochrome.xml` 同 pathData、`#FFFFFFFF`。`ic_launcher_background.xml`、`mipmap-anydpi-v26/ic_launcher.xml`、`ic_launcher_round.xml`、`values/colors.xml` 全部未动。③ **几何核算**：圆头半径 15、圆心 (54,44)；针尖 (54,80)；两条切线与圆相切于 `(54±13.64, 50.25)`，切角 `φ=acos(15/36)=65.4°`（切点反验：针尖到切点 `√(13.64²+29.75²)=32.73` = 切线长 `√(36²-15²)`）；针心孔 r5.4 @(54,44)，环宽 9.6。一个 `<path>` 两条子路径靠 `evenOdd` 得到镂空，不需要遮罩层或第二个 path。外接盒 30×51，最远点（圆头顶 y=29、针尖 y=80）距画布中心 (54,54) 分别 25 / 26dp，全部在 adaptive icon 66dp 安全圆（半径 33dp）内；相比上一版 44×44 网格，纵向拉到 51dp，为的是让 48dp 小图标下针形与针心孔仍可分辨。④ **取色**：`#FF9500`（= `AppColor.LocationAmber`，即物料卡上「储位」胶囊同一色），语义直连「储位定位」；黑底对比 `(0.425+0.05)/0.05 ≈ 9.5:1`，远超 WCAG AA 对非文本图形 3:1 的要求。备选：纯白 `#FFFFFF` 21:1（最克制但丢点睛色）、Apple 暗色系统蓝 `#0A84FF` 5.8:1、系统绿 `#34C759` 9.5:1；换色只改 `fillColor` 一行。⑤ **验证**：`testDebugUnitTest` 46 用例 / 10 套件全绿、0 跳过；`aapt2 dump xmltree --file res/mipmap-anydpi-v26/ic_launcher.xml` 三层齐全（`@0x7f070073/74/75`），`--file res/drawable/ic_launcher_foreground.xml` 显示 `fillColor=#ffff9500`、`fillType=1`（evenOdd）、pathData 即上式；装机后 `dumpsys package` 为 `versionCode 25 / 1.0.24`，桌面图标已刷成针形（720×1604 截图实测：针体像素众数 `#CC7700` = 0.8 × `#FF9500`，同屏白色呈现 `#CCCCCC` = 0.8 × `#FFFFFF`，两者同步衰减，证明是当时 ColorOS OTA 弹窗的模态遮罩把整屏压到 80%，矢量本身颜色正确）。几何同构 SVG 预览页补了「水滴颜色候选」一行（琥珀/白/蓝/绿/红五档同几何对照）。⑥ **局限**：真机圆角仍由 ColorOS 遮罩决定；launcher 有图标缓存，个别机型需重启桌面才刷新。

32. **云端识标提示词按真机编码/储位结构重写（v1.0.25）**：① **需求**：按本厂真实编码与储位形态定制提示词，并把物料名称/规格的常见叫法尽量写全，以提高识标回填准确率。② **口径澄清（用户明确）**：**本厂物料编码是纯数字，不含字母、不含任何特殊符号**——这条推翻 v1.0.18 提示词里「可能带字母前缀（如 M61000270）」的表述，并成为区分 `code` 与 `spec` 的最强依据。③ **改法**：只改 `ocr/DeepSeekOcrEngine.kt` 的 `private val prompt`（4 行 → 101 行）。四个 JSON key（`code`/`name`/`spec`/`location`）、`response_format = json_object`、「提示词内须出现 json 字样」等与引擎的契约一律未动；`LabelParser` / `MlKitOcrEngine` / `OcrCoordinator` / 超时参数（6s / 20s）全部未动。④ **提示词结构**（Kotlin raw string + `trimIndent()`，正文不含 `$` 与三引号以免插值）：本厂铁律（纯数字）→ 输出格式硬性要求（恰好四键、值全为字符串、禁第五键、禁 markdown/解释）→ 四字段定义与同义词清单 → 版式识别（同行式 / 上下行式 / 表格式 / 条码不解码只抄旁边文字）→ 硬规则（只抄不推断、不跨行拼接、排除数量日期批次供应商）→ 冲突判定优先级 6 条 → 储位空值规则 → 输出前自检 5 条 → 5 个 few-shot 示例。⑤ **同义词覆盖**：`code` 28 个（物料编码 / 物料编号 / 物料代码 / 编码 / 编号 / 料号 / 料件号 / 料件编码 / 零件号 / 存货编码 / 存货代码 / 产品编码 / 产品编号 / 成品编码 / 图号 / 图号编码 / P/N / PN / Part No / Part Number / Item No / Item Code / ItemCode / Material No / Material Code / Mat Code / Code / SKU）；`name` 20 个（物料名称 / 名称 / 品名 / 品名规格 / 产品名称 / 商品名称 / 存货名称 / 料件名称 / 材料名称 / 物料描述 / 名称描述 / 描述 / 规格名称 / Name / Item Name / Material Name / Product Name / Description / Desc）；`spec` 15 个（规格 / 型号 / 规格型号 / 型号规格 / 规格/型号 / 规格及型号 / 规格说明 / 技术规格 / 尺寸 / 材质 / 等级 / Spec / Specification / Model / Type / Size）；`location` 30 个（储位 / 新储位 / 旧储位 / 储位号 / 储位编码 / 库位 / 库位号 / 货位 / 货位号 / 仓位 / 仓位号 / 存放位置 / 存储位置 / 储存位置 / 上架位 / 上架位置 / 存放点 / 区位 / 位置 / Location / Bin / Bin No / Position / Slot / Shelf 等），并显式规定「新储位与旧储位同时出现时只取新储位」。⑥ **形态规则**：`code` = 纯数字、本厂以 9 位为主（610000270 / 601000404 / 610000404），含字母或符号一律不判 `code`（带型号符号的给 `spec`，其余留空，禁止「没别的编码就凑一个」）；`spec` = 字母数字混排 + × Φ # / mm 或材料牌号（CAC075 / M8×30 / SUS304 / Q235B）；`location` = 区–架–层–位（A04L 2-4 / A01L 1-1 / B12R 3-2），区段可为中文（九楼 / 东区），原样抄写、保留一个空格、不改写不补短横；无标签兜底 = 纯数字且 ≥4 位才判 `code`，1–3 位短数字按数量处理不抄。⑦ **验证**：`testDebugUnitTest` **46 用例 / 10 套件全绿、0 跳过**；从 APK 内逐个 `classes*.dex` 按 UTF-8 字节搜索「本厂铁律」→ **命中 `classes8.dex`**，证明新提示词确实编译进包而不只是源码改动；`aapt dump badging` → `versionCode 26 / versionName 1.0.25`；装机后 `dumpsys package` 同步为 26 / 1.0.25。APK 33,885,470 字节（与 v1.0.24 恰好同字节，但 SHA-256 不同：`BB37B1DAC7D9D1C906ED6ABF9A986061B0DA74065F0B800218C3B0B1E45010D4`）。⑧ **刻意未改**：`LabelParser.looksLikeCode()` 要求「含数字**且**含大写字母或中文」，因此纯数字 9 位编码在**无标签**行上会被判为不像编码——已向用户指出该矛盾，用户明确「不用改」，故保持原样（有「料号/编码」标签时走标签分支，不受影响）。⑨ **局限**：实拍识标准确率仍无法自动化验证，需真机实拍抽样；提示词约 1.4k tokens，单次请求成本与延迟随之略增（`thinking` 仍 disabled）。

33. **新增物料储位子弹窗漏列：去掉写死的条数上限、区段口径统一到库内 `zone`（v1.0.26）**：① **现象**：同事反馈新增物料时选 A 区，以 A 开头的储位只列出一部分，滑到底也找不到目标储位。② **根因四处（叠加）**：(a) `MaterialEditSheet` 的候选列表写死 `filtered.take(40)`——最多只组合 40 行，第 41 条之后在列表里根本不存在，滑动自然找不到；(b) 区段胶囊写死 `zones.take(6)`，只给「全部 + 前 5 个区段」，多出来的区段点不到；(c) 区段口径不一致——弹窗用 `code.takeWhile { it.isLetter() }` 现场猜前缀得到 `A`，而 `LocationEntity.zone` 持久化的是 `NaturalOrder.zoneOf()` 的结果 `A区`，识标页 `CameraSheet` 用的也是后者，两套语义并存；(d) 列表容器是 `Column(verticalScroll)`，一次性组合全部候选。③ **改法**：(a)(b)(c) 抽成纯函数 `util/LocationFilter.kt`（`LocationOption(code, zone, itemCount)` + `zones()` / `filter()`，**不设任何条数上限**，区段一律取库内 `zone`，空值才回退派生），Composable 只负责渲染；(d) 列表换 `LazyColumn` + `items(filtered, key = { it.code })`，只组合可见行。`LocationDao.getAll()` 本就无 LIMIT，数据源一行未动。④ **数据级核对**：真机库导出 sqlite 查询，`locations` 1473 行（A区 787 / B区 640 / C区 34 / 其他区 12），`locationCode LIKE 'A%'` = 787，与 `zone = 'A区'` **完全重合**（双向差集均为 0），`sortKey` 无空值、无重复编码、无空 zone；真实表按「新储位」列去重 1407 条，其中 A 开头 784 条，旧实现 `take(40)` 少列 744 条。⑤ **UI 级取证（真机 PKW110，720×1604）**：重开弹窗 → 首行 `A01L 1-1`（自然序、无裁切）→ 点「A区」→ 连续抛滑至末尾，末 4 行为 `A14R 3-2 / 3-3 / 4-1 / 4-3`，与 `ORDER BY sortKey` 的最后一条 `A14R 4-3` 一致且列表在末尾停住，说明 787 条全部在列并可滑动找到。过程中识别并排除一个假象：`uiautomator dump` 会通过辅助功能滚动该列表，连续 dump 看起来「随机跳位」，而静置连拍三张截屏哈希完全相同，证明应用本身不抖动，故改用截屏取证。⑥ **回归**：退出编辑页未保存，首页仍 `共 3915 条物料`；`testDebugUnitTest` **52 用例 / 11 套件全绿、0 跳过**（新增 `LocationFilterTest` 6 例：784 条不漏、区段不截断到 5、ALL 返回全量、空 zone 回退派生、中文前缀归其他区、空输入仍给「全部」胶囊）；`aapt dump badging` → `versionCode 27 / versionName 1.0.26`，装机后 `dumpsys package` 同步。⑦ **刻意未加搜索框**：用户明确要求子弹窗内不放搜索框，787 条靠滚动定位；若后续要更快，建议按货架再细分胶囊（如 A01L / A02L），而不是塞搜索框。

　　⑧ **逐区真机滚动验证（1.0.26 装机，PKW110）**：对五枚胶囊逐个跑「重开弹窗 → 点区段 → 连续抛滑到底」，判停条件为连续两批截屏 SHA-256 相同；每区起始条目与 `ORDER BY sortKey` 首条一致，停住时末尾条目与库内末条一致：A区 787 → `A01L 1-1` … `A14R 4-3`（5 批）、B区 640 → `B01-04-A` … `B11R 旁`（5 批）、C区 34 → `C1 1-1` … `C3 2-7`（2 批）、其他区 12 → `8L油罐旁` … `洗手间门口`（2 批）、全部 1473 → `A01L 1-1` … `洗手间门口`（9 批，约 225 次抛滑）。首帧与末帧均已人工核图（`E:\CW\.pi\shots\zone-*-top.png` / `zone-*-end.png`）。⑨ **自动化脚本的两个坑**：`& adb pull ... 2>&1` 在 `$ErrorActionPreference='Stop'` 下会抛 `NativeCommandError` 直接中断脚本（表现为「每区只截一张图就结束」，看起来像已完成）；`.ps1` 含中文但文件无 BOM 时，`powershell -File` 按 ANSI 解码会报语法错误。两处均已修正。

34. **首页卡片与顶栏改版：3 行 98dp / 116dp 节距 + 灰红储位胶囊 + 红角弧 + 顶栏 4 图标（v1.0.27）**：① **需求**：照另一款物料储位 App（`com.wms.materiallocator`，实测首页：卡高 98dp、节距 116dp、三行信息）改仓位速查首页——卡内压成 3 行（编码+徽章 / 名称·规格 / 储位+操作）、保留「自建」胶囊、储位胶囊有储位=灰、未上架=红、编辑删除改成卡内文字按钮 + 保留左滑、点卡片直接进「编辑物料」页、右上两角露 `#FF3B30` 角弧、顶栏 4 个纯图标；原有功能（长按复制、底部识标胶囊、命中高亮、删除二次确认、设置页导出入）全部保留。② **改法**：`MaterialCard` 整体重写为 `height(98.dp)` + `padding(h=16, v=11)` 的三行结构（行高 20/19/24dp，行距 5dp、8dp）；第 2 行把名称与规格合成一个 `AnnotatedString`（`名称 · 规格`，`·` 与规格走 `TextSecondary`，单行 `Ellipsis`）；第 3 行左侧储位胶囊、右侧 `编辑`/`删除` 文字按钮（`clickable` 各自消费点击，不再冒泡到整卡）；角弧用 `drawBehind` 画两条 90° `drawArc`（半径 = 圆角 16dp + 描边一半，`Stroke(2.dp)`、`StrokeCap.Round`），右上 270°→360°、右下 0°→90°，只贴右角；整卡 `combinedClickable(onClick = onOpen, onLongClick = onCopyCode)`，`onOpen` 接 `vm.openEdit(item)`；左滑两块换成 `Icons.Filled.Edit` / `Icons.Filled.Delete` + 白字标签（灰 `#8E8E93` / 红 `#FF3B30`）。列表 `contentPadding(h=16, 上下 6/108)` + `spacedBy(18.dp)`，`16*2 + 18*2 + …` 得节距 116dp。顶栏换成 4 个 `TopIconButton`（新增 `Icons.Filled.Add`、导入/导出为新增 `ui/components/GlyphIcons.kt` 里按 24×24 视口自绘的描边托盘箭头、设置 `Icons.Filled.Settings`），`AppRoot` 新增 `onExport` 接 `vm.exportSelfBuilt` + `shareExport`，设置页里的「导出自建物料」按钮原样保留。新增色 token：`LocationNeutralBg/#EFEFF4`、`LocationNeutralText/#3A3A3C`、`LocationAlertBg/#FFE9E9`、`LocationAlertText/#D93A3A`、`CornerAccent/#FF3B30`。③ **刻意取舍**：卡内不再显示「备注」与「点卡展开全文」——点卡已改为进编辑页，备注属编辑态信息（编辑页可见，储位胶囊长按仍可复制）；储位胶囊短按不再进编辑页（避免与整卡点击语义打架），长按复制保留。④ **真机取证（PKW110 / 720×1604 / 320dpi，装机 `versionCode 28 / 1.0.27`）**：`uiautomator` 编码行 y=437/669/901/1133/1365 → **节距 232px = 116dp**，卡高 196px = **98dp**；灰胶囊像素 `#EFEFF4` 底 + `#3A3A3C` 字（601000404「A01L 1-1」），红胶囊 `#FFE9E9` + `#D93A3A`（611000056「未上架」，库内 286 条空储位）；角弧仅现于右上/右下（`#FF3B30`，扫描 y=650–670 / y=820–840 x≈675–687），左侧两角无红；点卡片 → 「编辑物料」页；左滑露出 `编辑`(#8E8E93)/`删除`(#FF3B30) 两块带图标；长按卡 → toast「已复制编码 611000056」，长按胶囊 → 「已复制储位 A01L 1-1」，空储位 → 「该物料暂无储位」；顶栏四图标分别打开 新增表单 / SAF 文件选择器（`com.coloros.filemanager…PickerActivity`）/ 系统分享（`com.android.intentresolver…ChooserActivity`）/ 设置页；临时新增 `900000001 selftest` 验证「自建」蓝胶囊与库存徽章后删除，库回到 **3915 行**（`sqlite3` 复核 + UI「共 3915 条物料」）；`testDebugUnitTest` **52 用例 / 11 套件全绿**，3 例跳过（`RealWorkbookImportTest`，需真实 xlsx，属既有条件跳过）。⑤ **局限**：卡高写死 98dp，系统字体调到超大时单行文本会被 `maxLines=1` 裁切（不撑高卡片）；角弧只做右侧两角（与参考应用一致）。
   - **追加修正（同属 v1.0.27）：胶囊内容居中**。原实现用 `Text` 自带 `padding(vertical)` 撑胶囊，`includeFontPadding` 让字形压在胶囊下沿（实测库存徽章上留白 19px / 下留白 4px，储位胶囊 18px / 9px）。改为三个胶囊统一 `Box(固定高 + contentAlignment = Center)` + `PillTextStyle`（`includeFontPadding = false`、`lineHeight` 贴合字号、`softWrap = false`）：小胶囊定高 20dp、储位胶囊定高 24dp，`编辑/删除` 同步换成关掉字体行距的 `TextStyle`。复测：库存徽章 ink 上 11px / 下 11px（完全居中），储位胶囊 上 13px / 下 15px、左右各 20px；`testDebugUnitTest` 仍 52 用例全绿。

35. **首页条数并入标题副标题 + 搜索栏下新增筛选胶囊（v1.0.28）**：① **需求**：把搜索栏上方那行「共 N 条物料」搬到标题下方、紧跟「更新时间」之后；搜索栏下加 4 个筛选胶囊（全部 / 有储位 / 无储位 / 最近修改），定高 24dp，未选中=白底+细边框+灰字、选中=`#1C1C1E` 实底+白字、计数用更浅字重，单行、横向溢出可滑。② **改法**：`TopNavBar` 结构由「标题列（标题+副标题）| 图标行」改为「标题行（标题 + 图标）在上、副标题独占整行在下」——副标题要放下「MM/dd HH:mm 更新 · 共 N 条物料」（检索时改「共找到 N 条相关物料 · 长按复制编码」），与图标同行会被挤成省略号；`HomeScreen` 删掉原来那行统计，新增 `HomeFilter`（All / HasLocation / NoLocation / RecentlyEdited）与 `visible` 派生列表（最近修改 = 按 `updatedAt` 倒序，其余为过滤），条数跟着 `visible` 走；`Chip`（原先是未被使用的「区段筛选胶囊」）改成 `height(24.dp)` + `border(1.dp, ChipBorder)` + `#1C1C1E` 选中态，`count` 用 `SpanStyle(FontWeight.Normal, 更浅色)` 追加；chips 行 `horizontalScroll(rememberScrollState())` 单行可滑，间距 6dp、左右 16dp；新增 `FilterEmptyState`（有结果但被筛掉时显示「当前筛选下没有物料 + 查看全部」），与「库里没数据 / 搜索无结果」两个空态区分；切筛选同样触发 `scrollToItem(0)`。新增色 `ChipSelectedBg/#1C1C1E`、`ChipBorder/#1A000000`。③ **真机取证（PKW110 / 720×1604 / 320dpi，装机 1.0.28）**：副标题 `12/02 10:35 更新 · 共 3915 条物料`（uiautomator `[32,165][688,193]`，单行不省略）；胶囊竖直扫描 317..364 = **48px = 24dp**，选中底色采样 `#1C1C1E`，未选中白底 + 顶边 `#E5E5E5`（1dp `#1A000000` 叠白）细边；计数颜色 `#AEAEB2` 比标签 `#8E8E93` 更浅；点「有储位」→ 副标题变「共 3629 条物料」、点「无储位」→ 286、点「最近修改」→ 首条变 `610000830`（`updatedAt` 倒序）、点回「全部」→ 3915；检索 `611000056` 后点「有储位」→ 副标题「共找到 0 条相关物料 · 长按复制编码」+ 空态「当前筛选下没有物料 / 查看全部」，点「查看全部」回到 1 条结果；把系统字号调到 1.3 撑出溢出后，chips 行可滑动（`全部` 由 x=48 移到 x=0、`最近修改` 由 664..720 变为 548..672，仍是单行），验证完已把字号恢复 1.0。④ **兼容**：`Chip` 参数名保持 `text`，编辑页区段选择、导入列映射、设置页识标模式三处既有调用零改动；`testDebugUnitTest` 52 用例 / 11 套件全绿。

36. **左滑卡片进出「编辑物料」页后未复位（v1.0.29）**：① **问题**：左滑卡片 → 点滑出的「编辑」→ 编辑并保存 → 返回首页，该卡仍停在滑出态（内容左移 144dp、右侧露出编辑/删除），需手动右滑才复原。② **原因**：滑出状态 `offsetX` / `open` 是 `SwipeActionsBox` 内部的 `remember { mutableStateOf(...) }` 局部 UI 状态，没有任何 key；「编辑物料」页是覆盖在首页之上的同一 Activity 内容（列表不销毁），而 `LazyColumn` 的 `items(key = { it.id })` 在 `refreshResults()` 后仍是同一批 key，Compose 复用同一份组合槽位，于是 `open = true` 原样留存——保存只刷新了数据，不会动这份 UI 状态。③ **修复**：`SwipeActionsBox` 增加 `resetKey: Any?` 参数，内部 `LaunchedEffect(resetKey) { open = false; offsetX = 0f }`；`HomeScreen` 传入 `resetKey = vm.editOpen`，进编辑页（true）与返回（false）各触发一次复位。手工右滑复位、左滑露出、删除后复位等原有行为不变。④ **验证（PKW110，装机 1.0.29 / versionCode 30）**：左滑后首条编码 bounds 由 `[64,419]` 变为 `[0,419][282,459]`（左移 288px=144dp）；点滑出「编辑」进 `编辑物料` 页 → 点「保存」→ toast「已保存编码 601000404」→ 返回首页后编码回 `[64,419][570,459]`，卡片为未滑出初始态；反向回归：左滑仍生效（`[0,419]`）、手动右滑仍能复位（`[64,419]`）；`:app:assembleDebug` 与 `testDebugUnitTest`（52 用例）均通过，crash buffer 无记录。

37. **识标抽屉去掉「端侧离线 OCR / 云端识别」分段胶囊，取景区与回填卡片整体上移（v1.0.30）**：① **改动区域**：`CameraSheet` 内容列顶部那一条分段胶囊（`ModeSwitch`，选中态胶囊底 `#E5E5EA`，实测 y=348..435 = **44dp**）及其下方 `Spacer(14.dp)`，合计 **58dp**；一并删除仅供它使用的私有 `ModeSwitch` / `ModeCell`、`geminiReady` 局部变量，以及 `CameraSheet(vm, ocrMode)` 的 `ocrMode` 入参（`AppRoot` 调用同步改为 `CameraSheet(vm = vm)`）——识标模式仍由设置页写 `settings.ocrMode`，VM 内部照旧读取，行为不变。② **位置关系与期望效果**：内容列顺序由「标题/副标题 → 分段胶囊 → 14dp → 取景卡(weight 1f) → 40dp → 回填卡片 → 操作条」变为「标题/副标题 → 取景卡 → 40dp → 回填卡片 → **58dp 留白** → 操作条」，即腾出的 58dp 全部落到最下方，取景卡与回填卡片**整体上移 58dp、两者尺寸不变**；顶部标题/副标题/手电筒/关闭、取景框四角与虚线识别区、压边快门、回填卡片五行与提示、底部「确认回填并编辑 / 重拍」全部不动。③ **真机实测（PKW110 / 720×1604，装机 1.0.30 / versionCode 31）**：取景卡内「智能 OCR 取景中…」由 y=596 上移到 480、快门「识标」846→730、回填卡片首行「储位号」994→878，**上移量均为 116px = 58dp**；卡内相对位置不变（快门相对取景卡顶 846-464=382 → 730-348=382，储位号相对 994-464=530 → 878-348=530，说明两张卡高度未变）；底部按钮仍在 y=1498..1546 未动；像素扫描确认 `#E5E5EA` 胶囊底色块已消失。④ **回归**：`:app:compileDebugKotlin`、`:app:assembleDebug` 通过，`testDebugUnitTest` 52 用例全绿；设置页识标模式、识标回填、储位子弹窗、手电筒/关闭等未受影响。

38. **识标抽屉底部操作条上移、回填卡片去红色描边改立体阴影（v1.0.31）**：① **改动区域 A（底部操作条）**：`CameraSheet` 内容列末尾的留白 `Spacer(58.dp)` → **22dp**（回填卡片与操作条之间的留白），列后 `Spacer(18.dp)` → **36dp**（操作条与屏幕底部的留白）。② **位置关系与期望效果**：因取景卡是 `weight(1f)`，改这两处不是简单平移——内容列总高被底部留白压缩 18dp，于是取景卡高度 +18dp、回填卡片整体下移 18dp，而操作条上移 18dp，两者之间的净留白由 **74dp** 收窄到 **38dp**（= 22+16）。顶部标题/副标题/手电筒/关闭、取景框四角与虚线识别区、压边快门、回填卡片五行与提示、「确认回填并编辑 / 重拍」按钮尺寸全部不动。③ **改动区域 B（回填卡片立体感）**：`OcrPreviewCard` 删除 `.border(1.dp, GlowRed@55%, RoundedCornerShape(18.dp))` 红色描边；阴影由 `elevation 10dp` + `GlowRed` 彩色光晕改为 `elevation 14dp` + 中性黑（`ambientColor = Black@0.12`、`spotColor = Black@0.22`），圆角 18dp 与 14dp 内边距不变，KDoc 同步改写。④ **真机实测（PKW110 / 720×1604，1dp=2px，装机 1.0.31 / versionCode 32）**：回填卡片首行「储位号」878→**914**（+36px = 卡片下移 18dp）、提示语 1256→1292；操作条文字 1498..1546 → **1462..1510**（上移 36px = 18dp）；量得卡片底边 y=1363、操作条实心面顶 y=1440 → **卡到按钮留白 77px ≈ 38dp**（改前 74dp）；操作条底 1532 到屏幕底 1604 → **72px = 36dp**（改前 36px = 18dp）。像素探针：卡片左缘 x=36..52 由 `#ECECF1` 直接到 `#FFFFFF`，左缘红像素计数 **0**；卡片下缘下方 y=1364 `#E9E9EE`、上缘上方 y=884 `#EFEFF4`，均比背景 `#F2F2F7` 暗 → 中性投影真实存在。⑤ **回归**：`:app:assembleDebug` + `testDebugUnitTest` **52 用例全绿**，`logcat -b crash` 无记录；首页与设置页未改动。

39. **设置页新增「导出全部物料」：全库导出、表头冻结、可直接在 Excel / WPS 编辑（v1.0.32）**：① **问题**：设置 → 数据 里只有「导出自建物料」，其 `buildExportRows` 过滤 `it.source == 1`，而用户库里 3924 条几乎全是导入数据 → 导出的表只有表头，打开「什么都看不到」。② **改法（不动既有功能）**：`AppViewModel` 新增 `exportAll(onReady)`——`repo.snapshot()` 取全库 → `buildAllExportRows()` 生成 8 列表头「编码 / 名称 / 规格 / 储位 / 库存 / 备注 / 来源 / 更新时间」（来源列写「自建」/「导入」）；文件名 `仓位速查_全部物料_yyyyMMdd_HHmm_<N>条.xlsx`、sheet 名「全部物料」；`SettingsScreen` 增 `onExportAll` 参数，「数据」卡由单行改为 `Column(spacedBy 8dp)` 两行（导入 Excel / CSV ＋ **导出全部物料** ／ 导出自建物料）并补一行说明；`AppRoot` 复用既有 `shareExport` 拉起系统分享面板。旧的「导出自建物料」**保留未删**。③ **写出器增强**：`XlsxWriter.write(file, sheetName, rows, widths)` 增加 `<dimension ref="A1:Hn"/>`、`<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>`（表头冻结）、`<cols>` 列宽（14 / 30 / 20 / 14 / 10 / 26 / 8 / 18）；`widths` 为默认空参，旧调用行为不变。④ **真机实测（PKW110 / Android 16 / 720×1604 / 320dpi，装机 versionCode 33 / 1.0.32）**：设置页「数据」区新按钮 bounds `[354,1275][504,1323]`（同行导入按钮 `[96,1275][290,1323]`、下一行自建 `[96,1367][246,1415]`、说明文字 `[40,1457][680,1553]`）；点击后系统分享面板出现「分享 1 个文件」+ `仓位速查_全部物料_20261205_2340_3924条.xlsx`；`run-as com.cw.stocklocator ls -l cache/export` → **203,788 B**（同目录自建导出均 ≤ 7,102 B）。⑤ **内容校验（openpyxl 3.1.5 独立读取，不用自研 reader 自证）**：sheet=`全部物料`、`dims A1:H3925`、`max_row 3925`、`max_col 8`、`freeze A2`、列宽 `A14 / B30 / C20 / D14 / E10 / F26 / G8 / H18`；表头逐字 = 编码 / 名称 / 规格 / 储位 / 库存 / 备注 / 来源 / 更新时间；**数据行 3924、每行都有编码**；来源分布 **导入 3802 / 自建 122**；储位空 **163 行** —— 与首页筛选胶囊「有储位 3761 / 无储位 163」逐一对上；抽样行 `('601000161','格林柱','GED-01-07','B12 1-1','2438',None,'导入','2026-12-03 00:56')`，规格里的 `\xa0` 等原始字符原样保留，单元格可正常取值编辑。⑥ **回归**：`testDebugUnitTest` **52 用例 / 11 套件、0 失败**（其中 3 个 `RealWorkbookImportTest` 依赖 `REAL_XLSX` 环境变量，默认跳过；本次以桌面 `物料仓储位表26-11-19.xlsx` 实跑 → **3/3 PASS**：3901 行全部入库、有储位 3571、无储位 330、与「新储位」列逐行核对不一致 **0**、旧储位泄漏 **0**）。⑦ **刻意未改**：首页布局、识标抽屉、导入链路、数据库结构全部未动。
40. **微信打开导出表格空白：写出器改为「完整标准 OOXML 包」（共享字符串 + 样式 + docProps）（v1.0.33）**：① **现场**：v1.0.32 导出后分享到微信，微信内置表格阅读器（`com.tencent.mm/.pluginsdk.ui.tools.MiniQBReaderUI`，TBS 内核）打开只有一列空白 A，表名与文件名都对，但没有任何单元格内容；同一文件在 PC 上用 openpyxl、以及自研 `XlsxReader` 都能正常读出 3924 行——**不是数据问题，是包结构问题**。② **根因**：解包对比，我们旧的 xlsx 只有 5 个部件（`[Content_Types].xml`、`_rels/.rels`、`xl/workbook.xml`、`xl/_rels/workbook.xml.rels`、`xl/worksheets/sheet1.xml`），单元格用 `t="inlineStr"`；而 WPS/Excel 生成的真实表有 17 个部件，含 `xl/styles.xml`、`xl/sharedStrings.xml`、`docProps/{core,app}.xml`、`xl/theme/theme1.xml`。TBS 内核要求共享字符串表与样式部件存在，遇到「只有 inlineStr 的最小包」直接放弃渲染 → 空白表。③ **改法**：`XlsxWriter` 重写为完整标准包——新增 `docProps/core.xml`、`docProps/app.xml`、`xl/styles.xml`（2 字体 / 2 填充 / 1 边框 / 2 个 cellXfs，表头加粗，**刻意不用 theme 配色**以免再拖 `theme1.xml`）、`xl/sharedStrings.xml`（去重池 + `count`/`uniqueCount`）；单元格全部改为 `t="s"` 共享字符串；`<row r>` / `<c r>` 引用补齐；`<cols>`、`<dimension>`、冻结窗格保留并补上配对的 `<selection pane="bottomLeft"/>`。④ **自证不靠自研 reader**：新增单测 `XlsxRoundTripTest.producesFullStandardParts` 断言 9 个部件齐全、单元格必须是 `t="s"` 且**不得出现 `inlineStr`**、表头 `s="1"`、冻结选择区存在、共享字符串 `count="4"`。⑤ **真机实测（PKW110 / Android 16，装机 versionCode 34 / 1.0.33）**：点「导出全部物料」生成 `仓位速查_全部物料_20261205_2348_3924条.xlsx`，**206,456 B**（旧结构同数据 203,788 B）；解包 9 个部件：`[Content_Types].xml 1079`、`docProps/app.xml 496`、`docProps/core.xml 665`、`xl/sharedStrings.xml 620,393`、`xl/styles.xml 960`、`xl/workbook.xml 522`、`xl/worksheets/sheet1.xml 965,790`、`xl/_rels/workbook.xml.rels 575`、`_rels/.rels 597`；`sheet1.xml` 首段 = `<dimension ref="A1:H3925"/>` + 冻结 pane + 配对 selection + `<c r="A1" s="1" t="s"><v>0</v></c>`。⑥ **数据复核（openpyxl 3.1.5）**：7 项断言全 PASS——`max_row 3925` / `max_col 8` / `freeze A2` / 表头逐字一致 / 数据行 3924 且每行有编码 / 来源 导入 3802 + 自建 122 / 储位空 163（对上首页胶囊 3761+163）；`A1.font.b == True`（表头加粗生效）、`A2` 取值为 str、部件名清单与上面一致。⑦ **回归**：`testDebugUnitTest` **53 用例 / 11 套件、0 失败、0 跳过**（`REAL_XLSX` 指向桌面真实表，`RealWorkbookImportTest` 3/3 PASS）；`logcat -b crash` 无本应用记录。⑧ **已知残留**：微信内置阅读器不可从 adb 拉起（`not exported`），端到端渲染需在微信里重新发一次文件确认；本机无 WPS/Excel/LibreOffice，故以 openpyxl + 部件结构比对作为可执行的严格校验。

41. **编辑页：名称改为选填、储位可手输并支持多储位（v1.0.34）**：① **三条需求**：(a) 物料名称不再是必填，只保证「编码」唯一；(b) 导入时名称缺失就留空，不再回填成编码；(c) 储位不能只能下拉选，要能直接输入，且一格能同时记多个储位（`A01L 2-1,B13 6-4`）——来料多、货架放不下会溢到别的库位。② **新增 `util/Locations.kt`（不改 schema）**：库里储位仍是单个字符串，约定「半角逗号分隔多值」；`SEPARATORS = [,，;；、\n\r]+`（**空格不作分隔符**，储位本身含空格），提供 `split / normalize（去重去空、半角逗号）/ firstOf / count / append / remove`。③ **编辑页 `MaterialEditSheet`**：名称行 `required = false` + 提示「选填：可留空，也可与别的物料同名」；副标题改「编码唯一，名称可留空」；储位行由「整行 clickable 只展示」改为 **`BasicTextField` 可编辑 + 右侧「选择」按钮**（整行不再可点，避免抢焦点），下方提示「可填多个，用逗号分隔：A01L 2-1,B13 6-4」；`LocationPopup` 增加 `selected` 参数，候选行显示 ✓，点行 = **追加/取消切换且弹窗不关闭**（可连续选多个），手动输入也是追加后清空、弹窗保留；底部说明改「带 * 为必填项；仅编码必填且唯一，名称可留空；储位可填多个（逗号分隔）」。④ **保存 / 检索 / 统计链路**：`MaterialForm.toEntity` 用 `Locations.normalize` 落库；`AppViewModel` 删掉「名称不能为空」校验、识标回填储位归一化；`SearchIndex` 自然序键改用首个储位（避免逗号污染排序），检索仍是整串子串匹配 → 搜 `B13 6-4` 能命中；`MaterialRepository.depositLocation` 按段逐个沉淀字典、`refreshLocked` 按段计数（多储位物料在每个储位各计一次）。⑤ **导入链路**：`ColumnField.required` 由 `[CODE, NAME]` → `[CODE]`；`ImportPlanner` 名称去掉 `ifEmpty { code }`；`cleanLocation` 改为逐段清洗（`0 / 0.0 / - / 无` 等占位符逐段丢弃，不再整串丢弃或整串保留）；导入页手动补列区由 `ColumnField.required` 驱动，只有编码会标「必填，未选择」。⑥ **首页卡片**：胶囊文字加 `widthIn(max = 168.dp)` + `Ellipsis`，多储位很长时省略号收尾，不再挤压右侧「编辑 / 删除」。⑦ **真机实测（PKW110 / Android 16 / 720×1604 / 320dpi，装机 versionCode 35 / 1.0.34）**：(1) 新增物料只填编码 `TEST3401`、名称留空 → 保存成功，总条数 3924→**3925**、有储位 3761→**3762**，卡片只显示编码（无名称行）——名称为空不再阻塞保存；(2) 点「选择」弹窗标题「选择储位（可多选）」，连点 `A01L 1-1`、`A01L 1-3` 后弹窗**保持打开**、两行出现 ✓，点「关闭」后输入框内容 = `A01L 1-1,A01L 1-3`；(3) 直接在储位输入框手输追加 `,B13 6-4` → 内容 `A01L 1-1,A01L 1-3,B13 6-4`，`uiautomator` 显示该行是 `android.widget.EditText`（可编辑，非静态文本）；(4) 搜索 `B13 6-4` 命中该物料 1 条；(5) 储位改成 6 个（`A01L 1-1,A01L 1-3,B13 6-4,C01-9-9,D02 3-3,E05 7-7`）后首页胶囊 bounds 宽 **336px = 168dp**（封顶生效）并以省略号收尾，右侧「编辑 [470,487][566,583] / 删除 [570,487][666,583]」位置未变；(6) 储位字典计数：`A01L 1-1` 由 2 → **3**（多储位物料按段计数）、新增 D区 / E区 区段胶囊；删除测试物料后回到 3924 / 3761 / 163，测试写入的 `C01-9-9 / D02 3-3 / E05 7-7` 三条零引用字典记录已清理（`locations` 1531 → 1528）。⑧ **单测**：新增 `LocationsTest`（5 例：全 / 半角逗号、空格不拆、分号顿号换行、归一化去重、firstOf / count / append / remove）；`HeaderMapperTest.reportsMissingRequiredFields` 改判「只有编码必填」；`ImportPlannerTest` 新增「空名称保持空」「多储位拆段 + 占位符逐段丢弃」2 例；`testDebugUnitTest` **60 用例 / 12 套件、0 失败、0 跳过**（`REAL_XLSX` 指向桌面真实表 → `RealWorkbookImportTest` 3/3 PASS，导入回归未受影响）；`logcat -b crash` 无本应用记录。⑨ **刻意未改**：数据库结构（储位仍单字符串）、首页布局与筛选胶囊、导出表结构、识标抽屉。

42. **识标 prompt：把「数字 + 单字母后缀」纳入合法编码形态，并加「绝不拒答」约束（v1.0.35）**：① **现场**：拍照识别 `61000999B` 这类特殊物料编码时，模型直接罢工、不再返回任何结果（不是识别成空，而是整段回复缺失 → 上层拿不到 json）。② **根因**：旧 prompt 的「本厂铁律」写死「物料编码是纯数字，绝不含字母」，且【输出前自检】第 2 条要求「code 必须 100% 纯数字，出现一个字母就不合法」；标签明明写着「存货编码：61000999B」，规则自相矛盾 → 模型按「宁可少抽/不猜」的兜底逻辑放弃整份输出。③ **改法（只动 prompt 文本，不动调用链、字段、超时、降级逻辑）**：`DeepSeekOcrEngine.prompt`——(a) 【最重要的一条（本厂铁律）】改成两种合法形态：①纯数字；②纯数字 + 单个字母后缀（`61000999B` = `61000999` + 字母 `B`，用于特殊物料），并明确「含字母不等于不是编码，先看是不是数字串紧接恰好一个字母」；(b) `code` 的形态特征由一句改为两条形态 + 判定，明确「4～12 位纯数字紧接恰好 1 个英文字母」合法，而字母在前（`M61000999`）、双字母后缀（`61000999AB`）、带符号（`61000999-B`、`6100-0270`）仍不合法；(c) 【冲突判定优先级】第 2 条、`spec` 形态注意段、【输出前自检】第 2 条同步改写，把「纯数字」放宽为「纯数字或纯数字+单字母后缀」，并显式写明「不得因为带字母就判成规格、留空或拒答」；(d) **新增【绝不拒答（硬性要求）】四小节**：无论图片多模糊 / 值多不符合预期，都必须返回四键 json；遇 `数字+单字母后缀` 不得判异常、不得只返回部分字段；实在无法归类就照原样写进最接近的字段并凑齐四键；仅当整张图无任何文字时才允许返回全空 json；(e) 新增【示例】例 6：`存货编码：61000999B` → `{"code":"61000999B","name":"特殊物料","spec":"","location":"C1 1-1"}`（正例，强化「必须照样输出」）。④ **验证**：`assembleDebug` + `testDebugUnitTest` 通过、装机 versionCode 36 / 1.0.35；prompt 为纯文本常量，效果需真机拍 `61000999B` 标签实测（本轮未改 OCR 结果解析代码，`code` 字段原本就是任意字符串）。⑤ **刻意未改**：字段定义与同义词表、降级链路（超时/断网 → ML Kit）、工程配置、UI。

43. **设置页「数据」区改为单栏三个按钮（v1.0.36）**：① **需求**：原来两栏排布（第一行「导入 Excel / CSV + 导出全部物料」，第二行「导出自建物料」）视觉不齐，改成同一栏内竖排，只保留这 3 个按钮，按钮文字一字不改。② **改法（只动 `SettingsSheet.kt` 数据卡片内部）**：删掉两层 `Row` 包装与 `horizontalArrangement` / `verticalAlignment`，改为在 `SettingsCard` 的 `Column`（`verticalArrangement = spacedBy(8.dp)`）里直接放 3 个 `PillButton`，各自 `modifier = Modifier.fillMaxWidth()` 撑满卡片宽度；`filled` 维持原样（导入为主色实心，两个导出为浅色描边），`onImport / onExportAll / onExport` 回调与按钮文案完全不变。③ **刻意未改**：设置页其余分区（识标模式 / 云端 / 交互偏好 / 关于）、两条提示文案、`PillButton` 组件本身、首页与导入导出逻辑。④ **验证**：`assembleDebug` + `testDebugUnitTest` 通过；装机 versionCode 37 / 1.0.36 后真机进设置页 dump 校验三按钮同栏竖排、文案与颜色与改前一致。


## 开发期修复的真实缺陷（测试发现）

- `SearchIndex` 分词未小写化 → 输入大写编码（如 `P-2024-001`）搜不到任何结果。
- `SearchIndex` 未检索储位字段 → 直接搜 `A03-02-B` 无结果（PRD 要求任意字段）。
- `XlsxWriter` 各 XML 部件首行携带换行 → XML 声明不合法（SAX/Excel 均判错），导致导出的 xlsx 无法回读。
- `XlsxReader` 非命名空间模式下 `localName` 为空串而非 `null` → `localName ?: qName` 永不命中，导入任何 xlsx 都是空表。

## 真实表验收（物料仓储位表26-11-19.xlsx）

真实表结构：`Sheet1`，1 行表头 + **3901 行数据**，11 列（含若干空列）。

`序号 | 存货编码 | 存货名称 | 规格型号 | 主计量单位 | 现存数量 | (空) | 新储位 | 旧储位 | (空) | (空)`

用户口径：**储位只取「新储位」列**，旧储位列不参与。

自动映射结果：编码 ← 存货编码、名称 ← 存货名称、规格 ← 规格型号、库存 ← 现存数量、**储位 ← 新储位**（必填项齐全，无需手动映射）。

实测（`RealWorkbookImportTest`，通过 `REAL_XLSX` 环境变量指向表文件；未设置时自动跳过）：

| 指标 | 结果 |
|---|---|
| 数据行 / 入库行 | 3901 / 3901（空编码跳过 0、文件内重复 0） |
| 有储位 | 3571 行 |
| 无储位（新储位为 0 / 空） | 330 行 → 储位为空串，不显示「📍0」 |
| 储位与「新储位」列逐行核对不一致 | **0** |
| 旧储位回填泄漏（新储位为空却有旧值） | **0** |
| 3901 条真实数据单次检索耗时 | **0.664 ms** |

复跑命令：

```powershell
$env:REAL_XLSX="<物料仓储位表绝对路径>"
.\gradlew.bat :app:testDebugUnitTest --tests '*RealWorkbookImportTest*'
```

据此修正的两处实现：

- 表头映射改为**别名优先级**匹配（`新储位` 排在 `LOCATION` 别名首位），避免表里 `旧储位` 或同名噪音列抢占；
- `ImportPlanner` 增加**储位清洗**：`0 / 0.0 / - / — / 无` 等占位值统一视为空储位。

## 真机验收清单（需实机确认，模拟器/CI 无法覆盖）

- [ ] 相机取景、点按对焦、手电筒、EXIF 旋转方向正确（横拍/竖拍均正立）
- [ ] 端侧 ML Kit 中文标签识别：断网状态下 100% 可用，字段回填准确
- [ ] Gemini 模式：填入 Key 后「测试连通性」通过，复杂标签准确率 > 95%，弱网自动降级并提示
- [ ] 微信「用其他应用打开 → 仓位速查」接收 `.xlsx` / `.csv` 直落导入流程
- [ ] 10,000 条数据列表滑动是否满帧；卡片左滑露出「编辑 / 删除」手感
- [ ] 导出 xlsx 在 PC Excel / WPS 打开无告警（自研 OOXML）
- [ ] 深色模式下界面保持 Light 色板（不跟随系统）

## 已知事项

- `assembleRelease` 触发的 `lintVitalRelease` 报 `MainActivity must extend android.app.Activity [InstantiaTable]`：
  `MainActivity` 确为 `ComponentActivity` 子类，属 AGP 8.7.3 + Kotlin-only 源集的已知误报；`lint.abortOnError = false`，不影响产物。
- release APK 未签名（无生产 keystore），安装前需自行签名或改用 debug 包。
- 无内置示例数据：首次启动为空态，引导导入 Excel。
