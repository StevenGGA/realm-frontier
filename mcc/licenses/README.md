# MCC Whitekeep 2 · 城市模组修改声明和对应源码

2026-12-30 · MCC 修改版。两个模组保留原文件名，客户端和服务端都需要本版。请勿叠装上游版本。

- [ColonyAutopilot](https://github.com/Back-wards/ColonyAutopilot/tree/b3d67e14161aa51b14557e0a6e4e37ca1662b0e6) 1.4.1-mcc.1，Backwards，GPL-3.0。调整自动建造、资源调配、林场和工坊逻辑。许可证见 Autopilot-LICENSE，附加资源声明见 Autopilot-NOTICE.md。
- [MCCityBuilder](https://github.com/VolcanicMG/mccitybuilder/tree/7b5cb35a8fe0da274e557a0dbba243c83bba9702) 1.2.1-mcc.1，© 2026 VolcanicMG，MIT。调整城市规划、分区界面和联机同步。许可证见 Planner-LICENSE。

同一[发布页](https://github.com/StevenGGA/realm-frontier/releases/tag/mcc-v1.0.0-alpha.2-whitekeep.2-zh.1)提供 Patch-Sources.zip，含对应 Java 源码、资源、构建脚本和奇观原稿。Whitekeep/Autopilot、Trade、Workshop、Harvest 为自动建造补丁，Whitekeep/Planner 为规划补丁。各自保留原有许可与版权。

## 从源码编译补丁

检出本次发布标签，先导入同版客户端作为编译依赖。用 JDK 21，在仓库根目录执行以下命令。替换示例路径，forkSources 指向补丁源码包内的 Whitekeep 目录。

~~~powershell
.\gradlew.bat -p mcc "-PmodsDir=D:/Games/MCC/mods" "-PforkSources=D:/Games/Patch-Sources/Whitekeep" cityForks
~~~

Linux 使用 bash gradlew。编译时排除已安装的两个补丁类，重新编译所有补丁 Java 代码并复用同版资源。输出到 mcc/build/cityMods，不写入游戏目录。归档时间戳与编译环境会影响文件摘要。发布包内的成品以 SHA256SUMS.txt 和安装器校验为准。
