# LiquidEars

> **一个 App，优雅管好所有耳机。**  
> 一款本地优先、开源透明、仅 **2.9 MB** 的 iOS 26 白色液态玻璃风格多品牌 Android 耳机伴侣应用（Android 10+）。

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-007AFF.svg)](./LICENSE)
[![Android](https://img.shields.io/badge/Android-10%2B%20(API%2029--35)-0EA5E9.svg)]()
[![Release Size](https://img.shields.io/badge/Release%20APK-2.9%20MB-10B981.svg)]()

- **产品官网与在线交互体验**：https://xiangyu-bd.github.io/liquid-ears/
- **Zero Makes 个人开源工具集**：https://xiangyu-bd.github.io/
- **最新签名包下载**：[GitHub Releases](https://github.com/XiangYu-BD/liquid-ears/releases)

---

## 为什么做「LiquidEars」

每换一副不同品牌的蓝牙耳机，手机里就要多塞一个几十到上百 MB、广告弹窗满天飞的厂商专属 App；不同耳机之间界面割裂、调音不互通，切回手机外放时第三方均衡器还常常继续染色。

**LiquidEars** 试图用一套克制、原生、可扩展的开源方案解决这件事：

- **统一插件化驱动架构**：前端界面与蓝牙底层协议彻底解耦，通过 `EarbudDriver` + `DriverRegistry` 低成本扩展后续新品牌耳机。
- **首批真机实测双品牌驱动 + 通用蓝牙兜底**：
  - **vivo TWS 3 Pro / vivo TWS 家族**：RFCOMM UUID `00000837-d102-11e1-9b23-00025b00a5a5` + Compact GAIA v3/v4（独立三环电量、入耳「佩戴中」状态、4 档降噪深度、双通透模式、空间音频、游戏低延迟、DeepX、双设备连接列表、双击/长按手势、查找耳机响铃、FastPair BLE 广播与 Android 16/17 原始 TLV 兼容）。
  - **Sony WF-1000XM3 / WH-1000XM3**：RFCOMM UUID `96CC203E-5068-46AD-B32D-E316F5E069BA` + MDR v1 严格 ACK 流控（左/右/盒电量、强降噪/风噪抑制/2–19 级环境声与专注人声、DSEE HX 开关、连接优先级、内置 EQ、左右触摸板映射、摘下自动暂停、自动关机，并硬拦截 V1 危险关机指令 `0x22`）。
  - **通用蓝牙耳机兜底（`GenericBluetoothDriver`）**：未内置专属协议的其他蓝牙耳机自动通过 Android 标准 HFP 电量接口接入，开箱即享电量监控、编码显示与按设备独立记忆的 10 段均衡器。
- **iOS 26 白色一体化液态玻璃界面（Jetpack Compose + AGSL）**：
  - 瓷白珠光流体背景、顶部一体化设备切换胶囊、影棚透明 3D 硬件渲染图与底部三胶囊悬浮导航（`耳机` / `声学` / `操控`）；
  - 冷启动/握手未完成前显示「同步中…」并锁定控件，杜绝误显示默认值或误覆盖耳机设置。
- **10 段全局声学调音台 + 外放自动直通**：
  - 基于 Android `DynamicsProcessing` 实现 31Hz–16kHz 10 段均衡与自动防削波前级衰减（Auto Pre-Amp），按耳机 MAC 独立记忆曲线；
  - 耳机断连入盒瞬间自动旁路全局 DSP，手机外放保持纯正原声，下次连上耳机即刻无感恢复。
- **左右耳独立电池健康追踪（仅计有效播放）**：
  - 跨重启持久化累积左右耳各自掉电速率与续航估算，内置 5 分钟短重连锚点宽限窗口与单耳异常老化告警（`>= 1.4x`）；
  - 结合 `AudioManager` 仅统计真实播放/通话时长（静置待机不虚增续航），对 Sony 粗台阶上报首段标注「首段初估」。
- **系统级伴侣联动**：开盖/连上自动悬浮弹窗（兼容 Android 16/17 与 HyperOS）、常驻静默电量通知栏、快捷设置磁贴、瓷白液态玻璃桌面小组件、开机自启恢复与内置协议实验室（`ProtocolLabSheet`）。

---

## 隐私与安全声明

1. 本应用**未申请 `INTERNET` 网络权限**，不包含任何服务器接口、统计 SDK、崩溃上报或广告代码，**物理层面 100% 离线**。
2. 蓝牙与悬浮窗权限仅用于本机与已配对耳机通信、显示开盖连接卡片和实时电量通知栏。
3. 所有源码公开可审计，Release 附带 `SHA256SUMS.txt` 供校验安装包一致性。

---

## 本地构建与签名

需要 **JDK 17** 与 **Android SDK 35**：

```bash
# 运行全部 19 项单元测试并编译 Debug 包
./gradlew testDebugUnitTest assembleDebug

# 编译 R8 瘦身 Release 包（约 2.9 MB）
./gradlew assembleRelease
```

### 配置正式 Release 签名（可选）

在项目根目录创建 `keystore.properties`（已被 `.gitignore` 忽略，**切勿提交到仓库**），或设置环境变量 `LIQUIDEARS_KEYSTORE_FILE` / `LIQUIDEARS_KEYSTORE_PASSWORD` / `LIQUIDEARS_KEY_ALIAS` / `LIQUIDEARS_KEY_PASSWORD`：

```properties
storeFile=/path/to/liquidears-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=liquidears
keyPassword=YOUR_KEY_PASSWORD
```

---

## 开源协议

本项目基于 [GNU General Public License v3.0](./LICENSE) 开源。欢迎提交 Issue 或 PR 补充更多耳机品牌与机型驱动。
