# 魔法、齿轮与殖民地 1.0 Alpha 2 七国奇观 2 · 中文版 · 独立服务端

适用 Minecraft 1.21.1、NeoForge 21.1.262、64 位 JDK 21。请使用同版 MCC 客户端。请两端同步更新。与原版 Alpha 2 的客户端不混用。先在空目录和新世界测试，保留旧服及其备份。不要覆盖已有服务器。

1. 完整解压 Server.zip。在终端运行 `java -version` 确认使用 JDK 21。首次安装和启动都需要能运行 Java 源文件的 JDK。
2. Windows 双击 `Install.cmd`，Linux 在解压目录运行 `bash install.sh`。安装器在线下载第三方模组和 NeoForge，校验清单并安装运行库。若下载中断，重新执行安装。安装结束不会启动游戏。
3. 运行 `java Setup.java verify` 检查文件。只有服主本人阅读并同意 [Minecraft EULA](https://www.minecraft.net/eula) 后，才将 eula.txt 中的 `eula=false` 改为 `eula=true`。
4. 检查 server.properties 和 user_jvm_args.txt。默认启用正版验证和白名单，端口 25565，人数上限 4，可视距离 6，模拟距离 4，堆上限 6 GiB。留出堆外内存和操作系统空间，人数上限仅是初始配置。
5. Windows 运行 `Start.cmd`，Linux 运行 `bash start.sh`。等待控制台出现 Done 后，在控制台执行 `whitelist add 玩家名`。首测建议一人建档、选择出身、领取功法并与另一名玩家验证战斗和重连，随后再增加人数。关服用 `stop`。

已包含 Chunky 1.4.23 和供服主排查卡顿的 spark。初次启动不会自动预生成地图，服主可按需配置范围。请自行备份和迁移世界。

## 升级已有服务器

先正常停服并在独立位置备份整个旧服，尤其是存档、配置和玩家权限。用本版新目录完成安装和校验，再迁入存档副本及必要的服主设置。核对 level-name、白名单、权限与端口，保留新版模组、蓝图和任务配置。不要再装上游原版 ColonyAutopilot 或 MCCityBuilder。若需回退，请恢复整套旧服备份。

进入游戏按 I 打开领地志。建城后在领地内按 J 规划。工作小屋和机械需另装，升级后请核对工位。七国施工细节见同目录《领地志.md》。

不要把客户端 mods 目录复制到服务器。Voxy、光影和镜头等仅在客户端运行。排查时先检查 JDK 版本和文件校验结果，再检查日志，分享日志前请删除个人信息。
