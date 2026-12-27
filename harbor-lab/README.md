# 澄港 05 · 空间工程

玩家从[发布页](https://github.com/StevenGGA/realm-frontier/releases/tag/harbor-lab-v0.5.0)选择客户端或服务端。使用独立实例和新世界。保留以前的整合包与存档，不把 04 的 Voxy 0.6.0 混入本版。

- **个人游玩**　将 `Harbor-Lab-05-Client-PCL.zip` 整包拖入 PCL。也可用兼容启动器导入内容相同的 `.mrpack`。Java 21，建议为游戏分配 8 GB。单人创建默认世界，生存模式，推荐种子 `20261227`。Esc 下方的反引号键打开任务书。
- **开服**　另取 `Harbor-Lab-05-Server.zip`，解压到空目录。阅读[中文安装与联机指南](server/README.zh-CN.md)。安装使用 JDK 21，默认开启正版验证与白名单。门杖适合互相信任的玩家，公开服请先阅读权限说明。
- **任务**　[七章主线与七条独立旅程](overrides/任务总览.md)。七章共有 87 项，加冕需要其中 53 项。其余 70 项可自由探索。第六章保留 AE2，另加末地城和空间工程。三种造门用法分别实操签收，同一根杖就能完成。
- **运输**　[下界无人货运搭建指南](overrides/下界货运搭建指南.md)。黑曜石门两侧都要手铺轨道到门边。门杖主要供步行用。请勿乘车穿门。
- **实测**　[本版检查范围与限制](CHECKS.md)。

## 给协作者

本目录独立构建。使用 Minecraft 1.21.1、NeoForge 21.1.262、Create 6.0.10、Immersive Portals Revamped 2.10.8 和 FTB Quests。没有加入 Realm Core、Industry 或 Frontier，根工程的 Gradle 构建不参与发包。

在本目录运行 `python -B build.py`，使用 Python 3.11 或更高版本。输出在 `dist/`，包括客户端 ZIP、MRPACK、服务端安装包和 SHA256SUMS.txt。无需下载游戏即可打包。不要把运行目录、模组 JAR、令牌、存档、同意记录或本地服务器配置放入这里。

| 内容 | 编辑入口 |
| --- | --- |
| 模组版本与原始下载地址 | [modrinth.index.json](modrinth.index.json)，改服务端模组时同步 [下载校验表](server/downloads.tsv) |
| 第六章与汉化 | [任务结构](overrides/config/ftbquests/quests/chapters/06_network.snbt) 和 [中文表](overrides/config/ftbquests/quests/lang/zh_cn.snbt)，保留已有 ID |
| 末地科技与进度 | [Paxi 数据包](overrides/config/paxi/datapacks/)，其中 harbor_space 增加工作台配方，harbor_space_log 记录获得物品的进度 |
| 传送门 | [双端共用配置](overrides/config/immersive_portals.json) 和 [客户端汉化](zh/assets/immersive_portals/lang/zh_cn.json) |
| 服主安装器 | [Setup.java](server/Setup.java) 只负责下载校验、安装与预检，不会载入游戏 |

客户端清单引用第三方作者发布的文件，服务端安装器从原始下载地址获取依赖。资源包与数据包内的授权文件请随包保留。