# 澄港 05 · 好友联机开服指南

本压缩包供服主使用。玩家用同一发布页的澄港 05 客户端包加入。版本为 Minecraft 1.21.1、NeoForge 21.1.262、Immersive Portals Revamped 2.10.8。

## 首次安装

请准备 **64 位 JDK 21** 和能访问 Minecraft、NeoForge、Modrinth、CurseForge 文件源的网络。打开终端执行 `java -version` 和 `javac -version`，两者都应显示 21。安装和启动检查使用 JDK 的源码运行功能，精简 JRE 可能缺少编译器。服务器默认最大堆 6 GB，需另留系统、原生内存和本机客户端的空间。

1. 把服务端 ZIP 完整解压到一个新的、可写的空目录。勿覆盖正在玩的实例。无需复制客户端的 mods、光影或旧世界。
2. Windows 双击 `Install.cmd`。Linux 在解压目录执行 `bash install.sh`。看到 `Installation complete` 和 `Local check passed` 后再继续。
3. 阅读 [Minecraft 最终用户许可协议](https://www.minecraft.net/eula)。如果你同意，把安装目录中 `eula.txt` 的 `eula=false` 改成 `eula=true`。安装器不会代你同意。
4. 默认端口是 25565，只在本机测试时可先在 `server.properties` 中填写 `server-ip=127.0.0.1`。运行 Windows 的 `Start.cmd` 或 Linux 的 `bash start.sh`，第一次会生成新的生存世界。等待控制台出现 `Done`。
5. 默认启用正版验证和白名单。在**服务端控制台**输入 `whitelist add 玩家名`，给自己和每位好友各加一次。用 `whitelist list` 检查。控制台命令不用斜杠。
6. 客户端选择「多人游戏 → 直接连接」。同机填 `localhost`，局域网内填服主的局域网地址。使用非默认端口时在地址末尾加上端口，例如 `192.168.1.5:25570`。外网连接需要服主自行准备可达的网络地址。安装器不会修改防火墙。

## 空间工程和领地

新世界沿用澄港 05 的地形、主世界高度、殖民地发展、FTB 任务、下界铁路和空间工程配方。用客户端的任务书查看「让回程之门亮起」及其后续。服务端保留 Jade 与 JEI 协同支持，光影、Voxy、Iris 和 Sodium 只装在客户端。

**这套默认值适合互相信任的好友。** 生存玩家取得传送门魔杖后可以自定两端位置，可能绕过围墙或领地的常规出入口。任务进度不会给魔杖分配区域权限。请与好友约定哪些地方可以开门，尤其别把门直接通进别人的仓库。

如果计划开放给陌生玩家，建议在开放前停服，把 `config/immersive_portals.json` 中的 `"portalWandUsableOnSurvivalMode": true` 改为 `false`，并保持 `easeCreativePermission` 和 `easeCommandStickPermission` 关闭。普通生存玩家将无法自主用魔杖完成建门实操。此开关不会移除原有门户，已建门需要单独核查。保持正版验证和白名单，避免给普通玩家管理员权限。

## 维护与排查

- 在控制台输入 `stop`，等进程退出后再关窗口。备份整个 `world`、`config`、`server.properties`、白名单和管理员名单，升级前先用副本演练。
- 按需编辑 `user_jvm_args.txt` 中的 `-Xmx6G`。初始视距 8、模拟距离 6、人数上限 8，这些是起步参数，没有做满员性能承诺。
- 下载清单 `downloads.tsv` 给出每个文件的路径、SHA-256 和原始下载 URL。安装器会校验 46 个模组和 NeoForge 安装器，随后由 NeoForge 安装游戏依赖。游戏服务端、第三方模组和玩家数据均不随 ZIP 分发。
- 下载中断可重跑安装，已校验文件会复用。提示文件不匹配时，先把提示的文件移到实例外备份，再重跑。若源站不可达，也可从同版本客户端复制清单中**同名且同哈希**的模组到 `mods` 后重试。不要把整个客户端 mods 目录覆盖过来。
- 可以在服务端目录执行 `java Setup.java verify`，离线检查模组和关键文件，不开服。启动失败时先看控制台和 `logs/latest.log`。若与好友的模组列表不同，优先确认双方都用了同一发布版。
