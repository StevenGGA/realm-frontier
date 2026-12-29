# 魔法、齿轮与殖民地 · MCC 1.0 Alpha 2

[下载页](https://github.com/StevenGGA/realm-frontier/releases/tag/mcc-v1.0.0-alpha.2) · [第一次进游戏](overrides/先读我.txt) · [战斗与双持](overrides/战斗与双持.md) · [服务端安装](server/README.zh-CN.md)

Minecraft 1.21.1 · NeoForge 21.1.262 · Java 21

## 开始玩

- **PCL**　将 Release 中完整的 `MCC-1.0.0-alpha.2-Client-PCL.zip` 拖入启动器导入。其他支持 Modrinth 的启动器可选 `Client.mrpack`。两个客户端内容相同，任选一个。导入时需要联网下载第三方文件。GitHub 自动生成的 Source code 压缩包仅供开发。
- **开局**　新建独立生存世界，保留默认世界类型和结构生成。确认出身与命格，打开行囊取装备，按 I 查看角色志。打开背包左上角的 FTB 任务书，按主线推进建城和工厂，或从六种开荒配装中选择自己的方向。已有世界请先备份。
- **独立服**　下载 Server.zip。使用相同版本的客户端，先在空目录和新世界验证。两端已在 Linux 独立服验证单名玩家进服、重选与重连，尚未进行多人压力测试。服务端包含 Chunky，需服主手动启动预生成。

## 这一版

测试期提供免费重选，两端需使用同一份新版 MCC。领取初始行囊、停止施法并脱战后，输入 `/mcc reselect` 重选两项，`/mcc reset origin` 只换命格，`/mcc reset start` 只换出身。按 Esc 取消。首次行囊和装备不补发。物品、修为、功法进度和已领悟奥义保留，失效的槽位自动卸下，原有冷却继续生效。

- 21 个任务章节、309 项任务，含建城、工业、维度探索和配装指引。100 门功法、12 个奥义。任务完成、功法研读和角色装备分别记录。
- 发布页 Equipment.xlsx 包含原清单 448 件与补录 14 件。94 件近战动作中，75 件单手、19 件双手。修正匠魂工具、灾变双锤、火焰壁垒和部分副手行为。详见操作说明。
- 个人战利品箱、结构防重叠配置、地形和 Voxy 客户端远景。远景上限预设 256 区块，随探索积累。按 K 可开关光影。结构设置只影响新生成的区块，仍可能有个别结构相交。
- 单人生存测试副本完成 209 组输入，其中 16 组双持。逐件左击测试中，93 件命中扣血，机械动力纸棍产生击退。测试使用预设装备与目标。结果不覆盖全部材料、改造、法术、双持组合或完整生存进度。

## 从源码构建

在仓库根目录操作。使用 JDK 21、Python 3.11 或更新版本。Gradle Wrapper 随仓库提供。先导入同版客户端，找到该实例的 mods 文件夹。也可将清单中的第三方模组下载到 `mcc/deps/`，按索引核对 SHA-512，省略下面的 modsDir 参数。第三方 JAR 仅用于编译。

```powershell
.\gradlew.bat -p mcc "-PmodsDir=D:/Games/MCC/mods" jar
python -X utf8 mcc/build.py
```

Linux 使用 `bash gradlew -p mcc -PmodsDir=/path/to/mods jar`，再执行 `python3 mcc/build.py`。先替换示例路径。构建时从 Create 提取内嵌 Ponder 供编译使用，无需单独安装。输出到 `mcc/dist/`。内部模组版本保留 `1.0.0-dev`，整合包以发布标签为准。构建脚本可用 `--jar` 指向经过游戏验证的成品，用 `--equipment` 附加已核对的装备表。

| 目录或文件 | 用途 |
|---|---|
| src/main/java、src/main/resources | MCC 源码、数值、文本、图标和特效资源 |
| modrinth.index.json、overrides、zh | 客户端依赖及校验值、按键与配置、中文资源包 |
| overrides/config/ftbquests、overrides/config/paxi | 任务与数据包，客户端和服务端共用 |
| server | 独立安装器源码、下载清单、默认配置和启停说明 |

提交改动前核对两端清单与侧别。不要提交下载的依赖、私人配置、凭据、存档、测试实例和日志。
