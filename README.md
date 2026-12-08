# ChargeWatch 充电监测

> 面向小米 / 红米（MIUI / HyperOS）的免 root 充电功率与时间记录 App。  
> 实时显示 **充电器输出功率** 与 **电池输入功率**；每次电量达到 **95%** 时自动生成充电报告；  
> 拔掉充电器后自动记录 **本次使用（放电）从 A% 到 B%、用了多久、耗了多少电**；  
> 连接电脑 ADB 后可开启 **深度模式**：读取 thermalservice、batterystats、逐 UID 耗电与屏幕/Wi-Fi 数据。

**版本**：1.2.0  
**安装包**：`dist/ChargeWatch-v1.2.0.apk`（release 签名，Android 8.0+，targetSdk 35）  
**调试包**：`dist/ChargeWatch-debug.apk`  
**包名**：`com.chargewatch.app`

![界面设计预览](docs/preview.png)

> 上图为界面设计预览（非真机截图），用于说明布局与信息层级；实际界面以 Jetpack Compose 渲染为准。  
> 真机截图：[实时页](docs/device-live-final.png) · [ADB 深度模式](docs/device-deep-final.png) · [容量学习](docs/device-capacity8.png)

---

## 一、功能

### 1. 实时功率监测
- 双功率同屏显示：
  - **输出功率**：充电器端功率。可读取充电器 sysfs 节点时为实测，否则标注“估算”。
  - **输入功率**：电池端功率 = 电池电压 × 电池电流，来自系统 `BatteryManager`，实测。
- 充电时 1 秒刷新，未充电时 10 秒轮询；实时曲线保留最近 4 分钟。
- 同时显示：电池电压、电流、温度、电量、充入电量、充电时长、充电档位。
- 显示充电器“协商功率上限”（部分机型系统会广播最大充电电压/电流）。

### 2. 充电时间记录 + 95% 报告
- 插入充电器自动开始记录；拔下自动结束。
- 电量**首次达到 95%** 时：
  - 立即落盘生成报告（不依赖应用保持前台，锁屏/杀进程也不丢）；
  - 通知栏提醒；
  - 报告包含：开始电量、达到 95% 用时、总时长、平均/峰值输入功率、平均/峰值输出功率、充入 mAh、输入/输出能量、估算效率、最高/平均温度、完整采样曲线。
- 继续记录到拔出，补齐整段会话数据。
- 未达 95% 的会话可选择是否保存（默认保存，并标记“未达标”）。

### 3. 使用记录（放电）
- 拔掉充电器后自动开始：记录 **开始电量 A% → 结束电量 B%、使用时长、耗电 mAh、平均/峰值放电功率、温度曲线**；
- 插上充电器自动结束；也可在实时页手动开始/结束；
- 按机型标称容量预估（15 Ultra 海外 5410mAh / 国内 6000mAh），充满时自动学习系统电量计的实际满电容量；支持系统 `ENERGY_COUNTER` 时优先用能量计计算，提高耗电与功率精度；
- 历史页“充电记录 / 使用记录（放电）”双标签，支持单条/全部 CSV。

### 4. 历史与详情
- 充电记录按“全部 / 已达标 / 未达标”筛选，使用记录按自动/手动标记；
- 详情页查看功率、温度、电量三种曲线；
- 单条/全部导出 CSV（UTF-8 BOM，Excel/WPS 直接打开）；
- 通过系统分享发送 CSV。

### 5. 估算校准
- 无 root 时充电器输出功率 = 电池输入功率 + 系统负载；
- 设置页可拔掉充电器运行 **60 秒校准**，以当前使用场景的放电功率中位数作为系统负载；
- 每次 ≥10 分钟的放电记录结束后，可 **自动用平均放电功率学习系统负载**（可关闭）；
- 也可手动调整系统负载、电池标称容量。

### 6. 后台与小米适配
- 前台服务 + 充电时 `PARTIAL_WAKE_LOCK`，熄屏连续采样；放电时 10 秒轮询，降低耗电；
- 常驻低优先级通知，充电/放电状态实时显示；
- 95% 报告通知、电池高温提醒（阈值可调，默认 40°C）；
- 开机自动恢复监测（可关闭）；
- 内置 MIUI/HyperOS 保活清单与一键跳转（自启动、应用信息、电池优化、通知设置）。

### 7. 诊断与自检
- 高级诊断：`BatteryManager` 原始值、电量计/能量计、sysfs 只读探测结果、系统热状态；
- 计算逻辑自检：用合成数据验证功率、能量积分、95% 统计、放电统计、ETA、CSV 等 16 项计算；
- 全程不 root、不写入任何系统节点、不申请网络权限。

### 8. 容量自学习
- 100% 满电时从 `CHARGE_COUNTER` 学习实际满电容量，用 EWMA 平滑，避免单次跳变；
- 以实际容量替代标称容量参与 mAh、剩余时间、能量估算；
- 设置页显示“当前有效容量 / 已学习满电容量”，可关闭或重置；也可从 ADB `batterystats` 学习容量自动同步。

### 9. ADB 深度模式（可选）
- 电脑端运行一个 PowerShell 脚本，用 `adb shell dumpsys` 读取系统级数据；
- 通过 **ADB 广播** 发给 App 内部文件，App 无 INTERNET / 存储权限；
- 展示：内核电池数据、CPU/GPU/电池/外壳温度、热状态、系统学习容量、亮屏/熄屏放电、Wi-Fi/蓝牙耗电、逐 UID 耗电、屏幕分辨率/刷新率、Wi-Fi 信号；
- 同时支持可选的 **使用情况访问**（ADB appops 或系统设置授权）：最近 24 小时亮屏时长、解锁次数、前台应用使用时长。

---

## 二、安装

### 方式 A：直接安装 APK
1. 将 `dist/ChargeWatch-v1.2.0.apk` 传到手机；
2. 点击安装，MIUI 提示“未知来源”时允许文件管理器安装；
3. 首次打开按引导授予通知权限、关闭电池优化、设置自启动。

### 方式 B：adb
```bash
adb install -r dist/ChargeWatch-v1.2.0.apk
```

> 正式包使用本机 `tools/chargewatch-release.jks` 签名；签名密钥与密码文件**不提交到仓库**，调试包使用 Android debug 签名。公开仓库可从源码构建 debug 包，release 包请使用自己的 keystore。

---

## 二点五、ADB 深度模式（可选）

ADB 深度模式不会 root、不会改系统设置；它只是让电脑用 `adb shell` 读取系统服务数据，再通过广播发给 App。

1. 手机开启“开发者选项 → USB 调试”，连接电脑并授权；
2. 在电脑上安装 v1.2.0 并授权：
   ```powershell
   powershell -ExecutionPolicy Bypass -File tools\adb_setup.ps1
   ```
   脚本会：安装/覆盖 APK、授予通知权限、`GET_USAGE_STATS` appops、加入电池优化白名单、设置 active standby bucket、启动 App。
3. 打开 App → 设置 → **ADB 深度模式（电脑桥接）**；
4. 在电脑上保持 USB 连接并运行：
   ```powershell
   powershell -ExecutionPolicy Bypass -File tools\adb_deep_bridge.ps1
   ```
   默认每 15 秒刷新；`-IntervalSec 10` 可调，`-Once` 只采集一次；`Ctrl+C` 停止。
5. 回到 App 的深度模式页，应看到“已连接”和温度/容量/耗电应用等数据。

**授权使用情况访问**（可选，不依赖电脑）：
- `tools\adb_setup.ps1` 已尝试 `cmd appops set ... GET_USAGE_STATS allow`；
- 也可在系统“设置 → 应用 → 特殊应用权限 → 使用情况访问”中手动允许；
- 只读取亮屏时长、解锁次数、前台应用时长，不读取应用内容。

> 为什么不能由 App 自己执行 `adb`/`dumpsys`？普通应用没有 shell 权限；ADB 桥接是把电脑当作受信任的采集端。App 侧没有新增 INTERNET 权限，广播接收器只接受固定 action + token。

---

## 三、首次使用

1. 打开 App，完成引导：
   - 通知权限（Android 13+）
   - 忽略电池优化
   - MIUI 自启动 / 省电策略设为“无限制”
2. 插入充电器：
   - 通知栏出现“充电中 · 输出 xx W”；
   - 实时页显示双功率，曲线自动滚动；
3. 电量到达 95%：
   - 通知“95% 充电报告已生成”；
   - 记录页出现一条“95% 报告”；
4. 拔下充电器：补齐完整会话；进入详情可看曲线、导出 CSV。

---

## 四、双功率的真实含义与精度

Android 公开 API 只能可靠获得**电池侧**数据。不同来源的功率含义如下：

| 指标 | 来源 | 性质 | 说明 |
|---|---|---|---|
| 输入功率 | 电池电压 × 电池电流（`BatteryManager` + 电池广播） | 实测 | 真正流入电池的功率，不含手机系统消耗 |
| 输出功率 | 充电器 sysfs 节点优先；否则 `输入功率 + 系统负载` | 实测 / 估算 | 充电器输出到手机的总功率，包含主板/屏幕/SoC 消耗 |
| 协商上限 | 电池广播的最大充电电压/电流 | 系统上报 | 仅部分机型提供，代表协议协商上限，不等于实时功率 |

**为什么无 root 读不到充电器实际输出？**

- USB PD / 各家快充协议的实际功率没有公开 Android API；
- `/sys/class/power_supply` 下的充电器节点在 Android 9+ 普遍被 SELinux 限制，普通应用读取会得到“权限不足”；
- 因此 App 采用“电池侧实测 + 系统负载补偿”的方式估算充电器输出，并在界面明确标注“估算”；
- 若你的机型恰好开放了 `usb/voltage_now`、`usb/input_current_now` 等节点，App 会自动改用实测并标注“实测”。

**精度提示**：电量计存在采样误差、符号约定差异、温度漂移；峰值功率可能瞬时跳变。请关注平均值与趋势；需要绝对精度请使用 USB 功率计。

**针对小米 15 Ultra 的精度优化**：
- 海外/部分版本（`25019*`）默认 **5410mAh**，国内 `25010*` 默认 **6000mAh**；满电后再用电量计自动学习真实容量；
- 优先使用系统 `BATTERY_PROPERTY_ENERGY_COUNTER`（nWh）计算能量与平均功率，减少逐点 V×I 积分误差；
- 对瞬时电流做 EMA 平滑（充电/放电切换时立即重置），降低快充电流噪声；
- 放电记录结束后自动学习系统负载，用于下次充电器输出功率估算（可在设置中关闭）。

---

## 五、小米 / MIUI / HyperOS 保活

MIUI 省电策略较激进，建议逐项设置：

1. **应用信息 → 省电策略 → 无限制**
2. **应用信息 → 自启动 → 允许**
3. **最近任务卡片下拉 → 锁定**
4. **通知管理 → 允许通知**
5. **电池优化 → 不优化**
6. 记录期间关闭“省电模式/超级省电”

App 设置页与引导页均提供对应跳转按钮。系统升级后入口名称可能变化。

---

## 六、数据存储与导出

- 所有数据保存在应用私有目录：
  - 充电：`filesDir/sessions/<会话ID>.json`，崩溃恢复 `active_session.json`；
  - 放电：`filesDir/discharge_sessions/<记录ID>.json`，崩溃恢复 `active_discharge.json`；
- 不联网、不上传；
- 导出 CSV：
  - 记录页右上角“分享”按当前标签导出充电或放电全部摘要；
  - 详情页“导出 CSV”导出该会话的逐点采样；
  - 设置页可分别导出全部充电/放电记录；
- 卸载 App 会删除本地数据，重要记录请先导出。

### CSV 字段（充电会话摘要）
`会话ID, 开始时间, 结束时间, 开始电量%, 结束电量%, 目标电量%, 是否达到目标, 95%用时(秒), 总用时(秒), 平均输入功率(W), 峰值输入功率(W), 平均输出功率(W), 峰值输出功率(W), 充入电量(mAh), 电量是否为估算, 输入能量(Wh), 输出能量(Wh), 估算效率(%), 最高温度(°C), 平均温度(°C), 采样点数, 机型, 备注`

### CSV 字段（放电/使用记录摘要）
`放电ID, 开始时间, 结束时间, 开始电量%, 结束电量%, 使用时长(秒), 平均放电功率(W), 峰值放电功率(W), 耗电(mAh), 耗电是否为估算, 放电能量(Wh), 最高温度(°C), 平均温度(°C), 采样点数, 是否手动记录, 机型, 备注`

### CSV 字段（单会话采样）
`时间, 时间戳(ms), 电量%, 电池电压(V), 电池电流(A), 电池输入功率(W), 充电器输出功率(W), 电池温度(°C)`

---

## 七、项目结构

```
ChargeWatch/
├─ app/src/main/java/com/chargewatch/app/
│  ├─ MainActivity.kt                 # 单 Activity + Compose 导航（实时/记录/设置/详情）
│  ├─ ChargeWatchApp.kt               # Application，初始化容器
│  ├─ core/
│  │  ├─ model/Models.kt              # 数据模型
│  │  ├─ power/PowerMath.kt           # 功率、能量积分、ETA、估算（纯 Kotlin）
│  │  ├─ session/SessionAnalyzer.kt   # 95% 报告 / 充电会话统计（纯 Kotlin）
│  │  ├─ session/DischargeAnalyzer.kt # 放电 A%→B% / 时长 / 耗电统计（纯 Kotlin）
│  │  ├─ format/Formatters.kt         # 中文数值/时间格式化
│  │  ├─ export/CsvExporter.kt        # 充电/放电 CSV 生成（纯 Kotlin）
│  │  └─ diagnostics/SelfTest.kt      # 16 项计算自检
│  ├─ data/
│  │  ├─ BatteryReader.kt             # BatteryManager + 电池广播 + sysfs + EMA 平滑
│  │  ├─ SysfsProbe.kt                # 无 root 只读节点探测
│  │  ├─ SessionRecorder.kt           # 充电会话状态机 + 95% 落盘
│  │  ├─ DischargeRecorder.kt         # 放电/使用记录状态机
│  │  ├─ DischargeStore.kt            # 放电记录 JSON 持久化
│  │  ├─ DischargeRepository.kt       # 放电历史 StateFlow
│  │  ├─ SessionStore.kt              # 充电 JSON 持久化（原子写入）
│  │  ├─ SessionRepository.kt         # 充电历史 StateFlow
│  │  ├─ LiveTelemetryStore.kt        # 实时数据总线
│  │  ├─ SettingsStore.kt             # SharedPreferences + StateFlow
│  │  ├─ DeviceProfile.kt             # 小米 15 Ultra 等机型默认参数
│  │  ├─ NotificationHelper.kt        # 通知渠道/常驻通知/报告通知
│  │  ├─ DeepBridgeRepository.kt      # ADB 深度数据缓存/解析
│  │  ├─ DeepBridgeReceiver.kt        # ADB 广播接收器（固定 token）
│  │  ├─ UsageStatsReader.kt          # 使用情况访问/亮屏/解锁/前台应用
│  │  └─ ExportManager.kt             # CSV 分享/保存到下载
│  ├─ service/
│  │  ├─ ChargeMonitorService.kt      # 前台服务、采样、WakeLock
│  │  └─ BootReceiver.kt              # 开机恢复
│  └─ ui/                             # Compose 主题、组件、页面（含使用记录详情）
├─ app/src/main/res/                  # 图标、主题、FileProvider 路径
├─ tools/build_apk.ps1                # 离线构建脚本（处理中文路径）
├─ tools/adb_setup.ps1                 # ADB 安装/授权/保活一键脚本
├─ tools/adb_deep_bridge.ps1           # ADB 深度数据桥接（dumpsys → 广播）
├─ tools/run_logic_check.ps1          # JVM 纯计算自检脚本
├─ tools/chargewatch-release.jks      # release 签名 keystore（本地，不提交）
├─ keystore.properties                # release 签名配置（本地，不提交）
├─ docs/使用说明.md                   # 用户操作与 FAQ
├─ docs/技术说明.md                   # 数据来源、算法、架构
├─ docs/preview.png                   # 界面设计预览（非真机截图）
├─ docs/device-live-final.png          # 真机实时页截图
├─ docs/device-deep-final.png          # 真机深度模式截图
├─ docs/device-capacity8.png           # 真机容量学习截图
├─ docs/self-test-output.txt          # 16 项计算自检输出
├─ dist/                              # 构建产物 APK + SHA256
└─ README.md
```

---

## 八、构建

### 环境
- JDK 21
- Android SDK Platform 35 / Build-Tools 35.0.0
- Gradle 8.9（AGP 8.7.3 要求 ≥ 8.9）
- Kotlin 2.0.21 + Compose BOM 2024.10.01（Material3 1.3.1）

### Android Studio
1. 打开 `ChargeWatch` 工程；
2. 确认 `local.properties` 的 `sdk.dir`；
3. Sync → Build APK。

### 命令行（离线环境可用）
```powershell
# 工程路径含中文时，Kotlin 编译器会出错；脚本会自动同步到 ASCII 临时目录构建
powershell -ExecutionPolicy Bypass -File tools\build_apk.ps1
```
输出：`dist/ChargeWatch-v1.2.0.apk`（release）、`dist/ChargeWatch-debug.apk`（debug）。

### 验证结果
- **APK 构建**：`assembleDebug` / `assembleRelease` 均成功（离线、Gradle 8.9 + AGP 8.7.3）；
- **签名验证**：`apksigner verify` 通过，release 证书 `CN=ChargeWatch`；
- **权限核对**：前台服务、通知、唤醒锁、开机广播、电池优化豁免、可选使用情况访问；**无 INTERNET / 存储 / 定位权限**；
- **纯计算自检**：JVM 与 App 内均 16/16 通过，输出见 [docs/self-test-output.txt](docs/self-test-output.txt)；
- **真机验证**（小米 15 Ultra / `25019PNF3C` / Android 17 / HyperOS 4.0）：v1.2.0 覆盖安装成功；实时页、设置、ADB 深度模式、使用情况授权均正常；容量从 5410mAh 学习到 5267mAh；ADB 桥接单次/循环采集均成功。
- 真机截图见 [实时页](docs/device-live-final.png)、[深度模式](docs/device-deep-final.png)、[容量学习](docs/device-capacity8.png)。

**release APK SHA-256**：

```
CE9834E816DD0AB2FE7EF2A5008BE3B9011A6A6765B13D2A9E8D92E327207AB5  ChargeWatch-v1.2.0.apk
```

完整校验文件：`dist/SHA256SUMS.txt`。

> 构建脚本使用本机缓存的 Gradle 依赖（`GRADLE_USER_HOME` 已复制到临时目录），适用于当前无网络环境。联网环境可直接用 Gradle Wrapper / Android Studio 构建。

---

## 九、已知限制

1. **充电器输出功率**：无 root 时多数机型无法读取充电器侧节点，显示为估算值，精度取决于系统负载估计；
2. **电流符号**：各厂商 `CURRENT_NOW` 正负定义不同，App 以充电状态校正；个别机型满电/涓流阶段可能短暂为 0；
3. **后台被杀**：MIUI 需要手动设置无限制；服务被杀后重新打开 App 会自动恢复未完成会话；
4. **开机自启**：Android 15 对部分前台服务类型有启动限制，特殊用途类型通常可用，失败时打开 App 即可恢复；
5. **无双卡/无线充电特殊适配**：无线充电时按 `EXTRA_PLUGGED=WIRELESS` 识别，曲线与统计逻辑一致；
6. **数据仅本机**：卸载会删除数据，请及时导出；
7. **使用记录包含待机**：统计的是两次充电之间的整体时长，锁屏/待机也会计入，不是屏幕使用时间；
8. **自动学习负载**：长期在低负载场景使用后，系统负载可能偏低；可在设置中关闭自动学习或手动校准；
9. **ADB 深度模式依赖电脑**：需要 USB 连接并运行桥接脚本；不能由 App 单独执行 `dumpsys`；
10. **使用情况访问可选**：未授权时深度页会提示授权，不影响充电/放电记录；
11. **sysfs 仍可能不可读**：本机 HyperOS 4 / Android 17 对 `adb shell` 读取 `/sys/class/power_supply` 也返回 Permission denied；深度模式读取的是 `dumpsys` 系统服务，不是 sysfs。

---

## 十、隐私与免责声明

- 应用不申请 `INTERNET` 权限，不收集、不上传任何数据；\n- 使用情况访问为可选权限，仅读取亮屏/解锁/前台应用时长；ADB 深度数据只存在本机；
- 不读取通讯录、位置、照片、麦克风、相机；
- 不修改充电电压/电流，不 root，不写入系统节点；
- 功率与效率为系统数据推算/估算结果，可能与专业仪表存在偏差，仅供个人参考；请勿据此判断充电安全。

---

## 十一、版本记录

- **1.0.0**（2026-11）：首个完整版本；双功率实时监测、95% 自动报告、历史曲线、CSV 导出、MIUI 保活引导、sysfs 诊断、计算自检。
- **1.1.0**（2026-11）：新增 **放电/使用记录**（A%→B%、时长、耗电、功率曲线）；小米 15 Ultra 6000mAh 默认值；能量计优先、电流 EMA 平滑、放电自动学习系统负载；充放电双历史与 CSV。\n- **1.2.0**（2026-11）：新增 **ADB 深度模式**（电脑桥接 dumpsys/thermalservice/batterystats → 广播）、**使用情况访问**（亮屏/解锁/前台应用）、**满电容量自学习**（15U 海外 5410mAh 默认）、热状态展示；真机小米 15 Ultra / Android 17 验证。
