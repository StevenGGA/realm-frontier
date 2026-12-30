# 魔法、齿轮与殖民地 · Magic, Cogs & Colonies

**MCC 1.0 Alpha 2 · 七国奇观 2 · 联机远景版** · [下载客户端、服务端和装备表](https://github.com/StevenGGA/realm-frontier/releases/tag/mcc-v1.0.0-alpha.2-whitekeep.2-zh.2) · [从零开局](mcc/overrides/先读我.txt) · [战斗与双持](mcc/overrides/战斗与双持.md) · [源码与构建](mcc/) · [独立服安装](mcc/server/README.zh-CN.md)

本分支的当前工程在 `mcc/`。PCL 玩家下载 Release 中的 **Client-PCL.zip**，整包拖入启动器。联机时自动接收主世界已生成的远景，默认半径 64 区块。按 I 查看[领地志](mcc/overrides/领地志.md)。本版已验证一名玩家联机，多人并发和完整王城发展待测。下方为历史项目说明。

## 列国纪元 · Realm Frontier

> **澄港 05 · 空间工程** ｜ [客户端和服务端下载](https://github.com/StevenGGA/realm-frontier/releases/tag/harbor-lab-v0.5.0) · [整合包源码和构建](harbor-lab/) · [七章主线和七条旅程](harbor-lab/overrides/任务总览.md)
>
> 旧版澄港 05 的整合包独立放在 `harbor-lab/`，无需编译根工程，不加载 Realm 系列自研模组。下文是原有 1.7 开发工程的说明。

## 原有 1.7 开发工程

> [从这里了解已做的改动、尚未通过的开局和下一步验证](docs/DEVELOP.md)。试玩与稳定开发基线见 [main](https://github.com/StevenGGA/realm-frontier/tree/main)。

在 Minecraft 的魔法工业革命时代，玩家从第一棵树起步，作为领主规划道路和街区，带领居民建造一座港都。个人成长线允许玩家悟出术式，工厂使用 Create 传动和实际库存。当前重点是单一国家的发展。

**开发者和 AI 代理** · [接手入口](AGENTS.md) · [完整交接、源码地图和验收步骤](docs/AGENT-HANDOFF.zh-CN.md)

**这是协作开发仓库。** 游玩请用 1.6.0 玩家包，解压后先读《玩家手册》。三份演示存档、第三方模组和光影另行提供。源码压缩包不含可直接游玩的客户端。

| 分支 | 用途 |
|---|---|
| `main` | 1.6.0 试玩基线。新同伴从这里熟悉玩法、运行回归。 |
| `develop` | 1.7 工作中的原生建城、分区派工、仓库配送与生存操作脚本。尚未通过从开局到澄港的全程验收。 |

## 第一次运行

建议使用 Windows、Git 和 JDK 21。先将完整的 1.6.0 玩家 ZIP 解压到独立目录，保留一份没启动过的副本。命令中的路径要指向解压后的 `Game` 文件夹。第一次准备 Gradle、NeoForge 和 Maven 依赖需要联网。

```powershell
git clone https://github.com/StevenGGA/realm-frontier.git
Set-Location realm-frontier
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\tools\prepare-dev.ps1 -GameDir 'D:\Realm-1.6.0-Player\Game'
.\gradlew.bat --max-workers=1 check jar
```

脚本按 [文件清单](tools/dev-files.sha256) 核对输入。只复制已登记的依赖、预设和蓝图，跳过玩家存档和打包好的 Frontier JAR，保留本地已修改的客户端设置。使用 `-CheckOnly` 只做预检。开发时可跑 `.\gradlew.bat --max-workers=1 runPlay`，游戏目录是 `game-lineage`。用新世界测试，避免把自己的主存档带进开发环境。

## 读源码的顺序

| 位置 | 负责什么 |
|---|---|
| [Frontier.java](src/main/java/dev/realm/frontier/Frontier.java) | 领主手册、命令和模块入口 |
| [city](src/main/java/dev/realm/frontier/city) | 原生领地、地块、工业、工单、自由镇和船厂 |
| [magic](src/main/java/dev/realm/frontier/magic) · [fleet](src/main/java/dev/realm/frontier/fleet) | 悟道、术式、动力、船舶和操纵 |
| [测试程序](src/test/java) · [客户端实测](src/smoke/java) | 独立断言与隔离世界演练，后者不进入正式 JAR |
| [Realm Core](core-mod) | 独立工程，当前源码为 0.1.8 在研版。试玩依赖仍锁定 0.1.7 |
| [Realm Industry](industry-mod) | 独立工业模组工程，源码版本 0.1.5 |

根工程编译 Realm Frontier，不会自动重编或替换 Core、Industry。试玩基线是 Minecraft 1.21.1、NeoForge 21.1.262、Create 6.0.10 与 MineColonies 1.1.1420。两个独立组件均保留各自的 Gradle 构建配置。

## 开始协作

- [贡献流程](CONTRIBUTING.md) · [玩家上手](docs/PLAY.md) · [验收边界](docs/ACCEPTANCE.zh-CN.md)
- [一个国家的发展](docs/ONE-NATION-1.0.zh-CN.md) · [圈地](docs/NativeFields.md) · [联合厂空间](docs/UnionDesign.md) · [五层平台](docs/UnionDeck.md)

原生内政与自由镇的居民、库存、工单是两套数据。展示档可以说明建筑规模和机械运转。正式生存验收要求从自然采集开始，逐步核对原生工单、领料、施工、配送、入仓和重载。
