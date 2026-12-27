# 列国纪元 · 给新开发者与 AI 代理的完整交接

**2026-12-24 接手快照** · [仓库入口](../AGENTS.md) · [试玩说明](PLAY.md) · [历史验收](ACCEPTANCE.zh-CN.md) · [开发分支进度](https://github.com/StevenGGA/realm-frontier/blob/develop/docs/DEVELOP.md)

**玩家要亲眼看到居民用自己采集的材料，把第一条路修出来，最后把同一片海岸建成澄港。** 目前可以体验分段玩法。最早未验证的一步就发生在新世界第一棵树。自动操作找到了云杉，尚未观察到原木进背包。这说明测试驱动的证据中断在这里，不能推断真人砍不了树。新代理接到具体任务后再动手，不要自行续跑上一次的客户端。

## 1. 五分钟接手

| 想弄清什么 | 先看这里 | 读完应能回答 |
|---|---|---|
| 玩家想玩什么 | [单国设计](ONE-NATION-1.0.zh-CN.md) 和 [玩家速查](PLAY.md) | 从哪里打开领主手册，哪条城市路线是正式方向 |
| 哪些结果可复用 | [1.6 三个世界](ACCEPTANCE.zh-CN.md) 和 [1.7 现场](https://github.com/StevenGGA/realm-frontier/blob/develop/docs/DEVELOP.md) | 哪些步骤靠预设，哪一步还没亲眼看见 |
| 怎样开始改 | [贡献流程](../CONTRIBUTING.md)、[根工程](../build.gradle)、[依赖清单](../tools/dev-files.sha256) | 本地依赖从哪里来，如何避免加载两份 Frontier |
| 领主点了按钮以后 | [Frontier](../src/main/java/dev/realm/frontier/Frontier.java) → [NativeDistrict](../src/main/java/dev/realm/frontier/city/NativeDistrict.java) → [NativeBuild](../src/main/java/dev/realm/frontier/city/NativeBuild.java) | 谁有权限，谁接单，如何认定完工 |

版本称呼分三层。**1.0** 是完整单国体验的目标。**1.6.0 和 1.7.0** 是 Frontier 实验工程编号。**0.1.x** 是其他两个自研模组各自的版本。上手先查 `git status -sb` 和 `git log -1 --oneline`。下表的代码快照固定到交接前的提交，此后以新提交与对应验收记录为准。

| 位置 | 当时的事实 | 结论边界 |
|---|---|---|
| [main · ecce431](https://github.com/StevenGGA/realm-frontier/tree/ecce4318f14d575c2081d612c9e0e098a76a13d8) | 1.6.0 试玩基线。建仓时本地 `check jar` 成功，36 个独立断言任务 | 可作为回归参照。三份演示档分别验证过不同内容 |
| [develop · c2cb87a](https://github.com/StevenGGA/realm-frontier/tree/c2cb87a167ef21068f12a3f93c45a962a9262637) | 1.7.0 在研。建仓时本地 `testClasses jar` 和单独的 smoke 编译成功 | 含新增的 `NativeFreightTest`，当次没有执行全套 37 个断言，也没有跑通生存 |
| [Core](../core-mod) 与 [Industry](../industry-mod) | 试玩加载 Core 0.1.7、Industry 0.1.5。仓库的 Core 源码为 0.1.8，Industry 源码为 0.1.5 | 两个独立 Gradle 工程。修改其源码后，根工程不会自动加载新产物。Core 0.1.8 仍需独立验收 |

## 2. 用户已经做出的设计决定

- **两条成长线同时保留。** 单人能从零成为领主。玩家定道路、用途、边界与优先级，居民按住房、粮食、材料、岗位和运输缺口选址施工。玩家也能下场开机、驾船、练功与设计术法。推进的乐趣来自同一片领地越来越能干，升级能看见旧街、扩建工地和运转起来的设备。
- **先完成一个国家。** 发展不要求加入现成势力，也不依赖对外战争或跨国贸易。保留世界模拟和多国差异的扩展空间。纯修仙、灵根世代变化、WorldBox 窗口和独立小世界等另排后续。已有战争或贸易代码不代表本次要扩展或删除它们。
- **第一版包含魔法。** 世界正经历魔法工业革命。不同文化把同一种浊气理解为术法、巫术等。性决定精度和控制，命决定力量与承载。练习要来自实际使用和反馈。玩家用可扩展格盘试验、收录、运用内外术，既能直接操控也能把规律固化在器物上。以有限作用和可组合规则产生意料之外的玩法，控制每次计算的范围和成本。避免让玩家写代码、只背固定配方，或强制引入电力与全世界逐方块物理模拟。
- **城镇分工要简单。** 生产提供食物、木料和石料，制造把它们变为部件、工具和船，消费承接生活与公共服务。道路、仓储、动力、港务、兵营与学宫配套。领主能暂停或调整计划，不必替每个工人下搬运指令。30×30 是规划范围，基准格跨度 17 方块，大建筑可并地。农林牧按实际地形另圈，详见 [圈地规则](NativeFields.md)。规划不会扩张原生领权。
- **建筑随发展改变。** 早期分散小作坊，用当地木石等可负担材料。二级有独立厂房与中央传动。三级可跨多地块并为比王宫还大的联合厂。领地到三级才允许三级设施，领地可继续成长。这个三级约定针对自研设施，MineColonies 的小屋等级另查原生规则。保留地区风貌、实用通路和扩建位置。
- **唯一允许凭空生成的生产源是刷石场。** 群系影响石种权重，各地有基础发展途径。作物、树木、牲畜要在世界中存在。磨选、水洗、压制和装配使用真实 Create 部件与物料。一级手摇，二级中央应力，都以原生仓库和人工配送为目标。三级需要联网的设施自动接入蛙港与中央物流，同一批货只由一条路径履约。
- **港区是一条可操作的产业链。** 船厂和船坞随小中大船同步扩建。目标是居民用料造船、下水组装，玩家能手动驾船，高级船长可通过控制实际动力、螺旋桨和红石舵令完成无人随船的往返、靠泊及装卸。魔力锅炉应有可追踪的能量与传动路径。船体摆好、物理组装、推进、导航、装卸要逐项验证。

做建筑重设计时先画两张图，分别跟随一件原料和一根动力轴到终点。比较三个不同体块的实际渲染，再选方案。验收要从地面和斜俯剖面看清高度差、转向、传动、检修通道与堵料点，并录到实物在动。已有 [联合厂空间](UnionDesign.md) 与 [五层平台](UnionDeck.md) 可作参考。普通代码修复无需重做设计。

## 3. 沿着玩家操作找代码

下列文件以 [Frontier 的 Java 包](../src/main/java/dev/realm/frontier) 为起点。标有 1.7 的文件只在 [develop](https://github.com/StevenGGA/realm-frontier/tree/develop/src/main/java/dev/realm/frontier) 中找。先沿调用关系核对该版本，尤其要检查入口是否注册、服务端是否真正调用了计划器。

| 任务 | 从哪里追 | 关键判断 |
|---|---|---|
| 初始物品、手册与选单 | `FirstDay`、`Frontier`、`Panel`、`LedgerScreen`，另查 Core 的 `StarterCharterEvents`、`FoundingCharterItem` | 右键手册或 `/frontier`，再进「原生内政」或 `/frontier domestic`。常规开局见 [玩家速查](PLAY.md) |
| 建城与原生小屋 | 1.7 [NativeFoundingCommands](https://github.com/StevenGGA/realm-frontier/blob/develop/src/main/java/dev/realm/frontier/city/NativeFoundingCommands.java) → `NativeFounding`，另看 `NativeHutPlanner` | 记录本人领地、两个核心位置、原生居民和工单。回执能帮助恢复，不能证明小屋盖好 |
| 画路、划区、施工 | [city](../src/main/java/dev/realm/frontier/city) 下 `NativeDistrict`、`NativeLayout`、`NativeBuild*`，1.7 增加 `NativePathPlanner` | 区分装饰工单和功能小屋。1.7 的 `NativeCapitalPlanner` 在该快照只有类定义，未找到 Java 调用方，不能声称全城自动规划已接通 |
| 农林牧 | `/realmfields` → `NativeFields`、`NativeFieldsData`、`NativeFieldsWork`、`NativeFieldsBinding` | 记录自定义地界、原生职业绑定、工人实际作业、产物入仓四类证据 |
| D03 磨坊与物流 | `NativeMill`、`NativeStaff`、`NativeOffice`、`NativeOperator`，1.7 [NativeFreight](https://github.com/StevenGGA/realm-frontier/blob/develop/src/main/java/dev/realm/frontier/city/NativeFreight.java)、`NativeFreightCargo` | 原生仓库、已分仓快递员、工棚、操作员、手摇磨与回仓要逐段看。操作员交给工棚后，快递员仍须取件 |
| 自由镇与大型工厂 | `Domestic`、`TownBook`、`Residents`、`Plant*`、`UnionDesign`、`UnionDeck`、`UnionFlow`、`UnionWorks` | 可参考空间设计、设备与传输逻辑。迁移到原生模式时需重新核对工单、岗位和库存。换成殖民地人物外观不会改变底层系统 |
| 术式、动作、魔力动力 | [magic](../src/main/java/dev/realm/frontier/magic) 的 `Weave`、`FlowWand`、`Practice`、`Arts`，以及 [actions](../src/main/java/dev/realm/frontier/actions)、[boiler](../src/main/java/dev/realm/frontier/boiler)、`MotorEntity` | 从引气杖、中格「引」、丢出圆石、持杖按住右键、投出并累计有效练习到 8/8 开始回归。区分施法反馈、真实受力、收录和持续输出 |
| 造船与航行 | `city/Shipyard`、`Wharf`、`PierPlacement` → [fleet](../src/main/java/dev/realm/frontier/fleet) 的 `Launch`、`MarineDrive`、`HelmPackets`、`SeaPilot`、`BerthPilot`、`CaptainLine`、`PortExchange` | 分开检查放置、可动船体、玩家输入、实际推力、航路、靠泊、货舱和码头库存。类名不能证明整条航线运行过 |

### 三个容易引入重复数据的地方

1. **原生工单。** `NativeBuild.submit` 检查归属与权限，`NativeBuildPlot` 核查场地，`NativeBuildPack.publish` 生成蓝图，原生 `WorkOrderDecoration` 入队。保留领地、工单 ID、图纸路径和地点。撤单也会令工单消失。用 `NativeBuild.inspect` 核对实际方块，另核对施工者、功能建筑、床位、岗位与设备。重试前先找旧单。
2. **库存。** 仓库扣料、在途、工棚、工人、机器、出料和取件各有自己的状态。1.7 的 `Fed` 是投入，`Returned` 是交回工棚。要宣称入仓必须实查目标仓库存。逐种物品按配方核对，记清中间品、副产物和停机时仍留在输送带、容器或包裹里的数量。满仓、卸载、重登都不应重复结算。
3. **独立模组。** [Realm Core 源码](../core-mod/src/main/java) 管建城凭证、施工手册、身份、时钟和模拟等。[Realm Industry 源码](../industry-mod/src/main/java) 有冲压机、工人绑定、工坊和殖民地仓运等。Frontier 的 D03 与联合厂要从各自实际入口追，不能从 Industry 的测试推断。其 [旧接口说明](../industry-mod/INTERFACE.md) 写于 0.1.1。更换 Core 时还须单测原生时钟、睡眠和居民状态，保留试玩依赖作对照。

## 4. 上一次停在哪里

**1.6 的三份预设档彼此独立。** 营造岛证明原生施工能发生，含 101 处路面、8 件设备、手摇磨一份圆石变砂砾，以及从手册发单用 23 栅栏和 1 门完成围栏。没有从空地验证完整 D03 厂房到连续生产。磨坊村验证过同址手摇到集中动力，当次由玩家搬货。澄港是自由镇，127 项工程和 24 名居民可作规模参考。轧板计数 35，实存 29，仍有 6 张未定位。芦影号 307 块船体待组装。具体数字与限制见 [历史验收](ACCEPTANCE.zh-CN.md)。换账号还可能丢失演示档领主权限。

**1.7 的新生存档尚未跑过第一根原木。** 上次自然出生后找到云杉，攻击键被反复松开。代码已改为持续按住，修改后未复测。排查先看 [Pioneer](https://github.com/StevenGGA/realm-frontier/blob/develop/src/smoke/java/dev/realm/frontier/Pioneer.java) 的瞄准、按住、拾取、`craft` 和 `finish`，再看 [FreshWorldSmoke](https://github.com/StevenGGA/realm-frontier/blob/develop/src/smoke/java/dev/realm/frontier/FreshWorldSmoke.java) 如何收尾。

| 容易误读的信号 | 真正含义 | 下一项证据 |
|---|---|---|
| `JOURNEY SAVED` 或进程正常退出 | 该轮结束并尝试保存。找不到树、死亡或缺矿也会走结束路径 | 查 `PIONEER t=… CHECKPOINT` 原因、背包增量、现场和重载后的实物 |
| `READY TO FOUND` | 驱动到备料检查点就退出，未调用建城流程 | 从玩家入口实际消耗核心、建立所属领地并保留回执 |
| `NativeFounding.complete` | 建筑工到岗、一级工单入队时就可能为真，小屋仍可为 0 级 | 观察领料、放块、原生小屋达到一级，重进后无重复扣料或派单 |
| 工厂转动、累计产出增长 | 只证明观测点有活动 | 清点真实出料和目标仓、在途货及差额，断动力和满仓后再恢复 |

1.7 手动验证建城时，在主世界生存模式带齐建造工具和对应核心。分别站到预定核心格，输入 `/realmsettle hall` 和 `/realmsettle builder`。让开核心位置后输入 `/realmsettle confirm`，再按提示依次靠近。用 `/realmsettle status` 看进度，重进后用本人的 `/realmsettle resume` 核对回执。`cancel` 只停后续操作，已消耗的核心、原生建筑、居民和在队工单保留。该入口独立于 1.6 手动放置路线，也尚未由采集驱动串起。

## 5. 在新机器上复现

**Windows / PowerShell，JDK 21。** 试玩为 Minecraft 1.21.1、NeoForge 21.1.262、Create 6.0.10、MineColonies 1.1.1420。GitHub 的源码 ZIP 不含完整客户端。另取团队提供的 `Realm-1.6.0-Player.zip`，使用没启动过的解压副本。缺少玩家包时仍可读源码、检查调用和写设计，报告无法执行的检查。不要从公开站点随意拼出一套近似依赖。

在目标分支的仓库根目录运行。下面只做环境预检、准备和构建，不启动游戏。示例路径按本机修改。首次解析 Gradle 与 Maven 依赖需要网络。

```powershell
git status -sb
git log -1 --oneline
java -version
$game = 'D:\Realm-1.6.0-Player\Game'
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\tools\prepare-dev.ps1 -GameDir $game -IncludeSmoke -CheckOnly
# 预检成功后，在需要搭建环境的独立工作副本中执行
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\tools\prepare-dev.ps1 -GameDir $game -IncludeSmoke
.\gradlew.bat --max-workers=1 check jar
.\gradlew.bat --max-workers=1 -PrealmSmoke=1 compileJava
```

- [准备脚本](../tools/prepare-dev.ps1) 核对 123 项输入，包含 33 个模组 JAR，其中 10 个用于编译，另有 5 项蓝图文件。普通运行目录 `game-lineage`，隔离演练目录 `smoke-game-dev4`。不要再复制已打包的 Frontier、玩家存档或账号。哈希不一致先找干净输入，保留本地有改动的文件。
- [依赖锁](../tools/dev-files.sha256) 还包括 Structurize、Create Aeronautics 与 Sable、Iron’s Spells、匠魂、农夫乐事、Better Combat、Combat Roll、Tectonic、Beyond Y、Sodium、Iris 和 Distant Horizons 等。优先复用现有机制和表现。装有模组仅说明依赖在场，不能证明某项玩法已接通。
- [断言程序](../src/test/java) 由 `check` 下独立的 `check…Test` 任务执行。可先定向跑 `checkNativeFieldsTest`，1.7 另有 `checkNativeFreightTest`。`testClasses` 只编译测试。看各任务与最终结果，避免被 `test NO-SOURCE` 误导。
- [客户端驱动](../src/smoke/java) 单独编译。只要出现 `-PrealmSmoke` 就启用，即使值为 0。该模式禁止打 JAR。普通包和 smoke 分开调用。Core 开发另查 [上游校验文件](../core-mod/upstream.lock.json) 和 [独立组件准备](../CONTRIBUTING.md#独立组件)。
- 只有 1.7 开拓者实测需要 [settler_pack.py](https://github.com/StevenGGA/realm-frontier/blob/develop/tools/settler_pack.py)。在干净工作副本运行 `py -3 -B -X utf8 tools/settler_pack.py spruce`。默认是橡木，脚本会向上述两个游戏目录写同名开拓者蓝图。已有定制图纸时先保护现场。

**下列入口会启动客户端。** 仅当当前委托包含实机测试时使用，单次只开一个客户端。普通人工验证用 `.\gradlew.bat --max-workers=1 runPlay` 新建生存档。1.7 的隔离采集演练用 `.\gradlew.bat --max-workers=1 -PrealmSmoke=1 -PrealmJourney=new runPlay`。它会在 `smoke-game-dev4/saves` 创建 `Proof-<UUID>`，固定种子 710035，普通难度、单人、不开局域网、无作弊。续测只使用本次生成且通过 `.realm-survival-test` 校验的目录。保留保护检查，不要混用预置展示参数。若没有实测委托，到编译或静态检查为止。

## 6. 如果接到继续开发的委托

下面按玩家路径排优先级。先打通一段可复现体验，再用同一存档继续向后验收，最终范围仍是完整单国。每一步都要记下玩家能看到的原因和下一步操作。

| 顺序 | 前置与验收 | 最容易漏掉的失败 |
|---|---|---|
| ① 新世界第一棵树 | 长按砍断、掉落、拾起，记录原木背包增量。做工作台与木镐、自然挖石，核实核心和建造工具的合法来源。重进核对背包 | 树已消失却没捡到，输入失焦，检查点文字误报。脚本的 80 块木板等值和 8 圆石是路线选择，别写成所有玩家的建城门槛 |
| ② 有人替我盖房 | 承接上一步，确认领地归属、核心扣减和工单。真实建筑工缺料时停工，补料后自建到一级。退出重进再检查 | 等级仍为 0、回执重复扣料、异主可操作、没有实际岗位 |
| ③ 我画的第一条路 | 从手册画 5 块木板的木道。核查原生工单、领料、逐格施工与成品。再试扩建、撤单、圈地、住宅与一种可持续供给 | 地图变色但地上没路，围栏完工却没有工作中的农林牧居民 |
| ④ 仓库第一次自己周转 | 前置是原生仓库、快递员小屋和分仓、D03 厂房与手摇设备、工棚和操作员。只向仓库放可追溯的圆石。跟一批货走完请求、送达、手摇、取件、砂砾回仓，再测满仓和重登 | 玩家代搬、请求重复、交到工棚就计入仓。记录两端库存和全部在途，差额要有实物去向 |
| ⑤ 从小街到澄港 | 保留低级街区、扩建期、满级厂区同址记录。验证中央动力、三级并地和蛙港、实际产板、供给船厂、船坞升级、下水、玩家驾驶和船长跨港往返。穿插悟道、练习、器物驱动和居民生活 | 误把自由镇展示接在原生存档后，手工补料，卸载后复制货物，船离开玩家即失效。最后还要检查存读档和性能 |

### 可以怎样并行

由一人负责 `Frontier`、`NativeDistrict` 等共用入口及集成。其他人按任务拆到采集驱动、原生建城、D03 物流、机械建筑、术式或船舶。先约定输入、输出、写入文件和验证人。美术与建筑可独立交付图纸、材料表和视角，集成人检查实际可造与可用。避免多个代理同时操作同一存档、修改同一入口或启动多个游戏。

### 提交证据

复制下表到 [PR 说明](../.github/pull_request_template.md) 或交接消息。写明哪些仅做过静态检查，哪些由测试驱动操作，哪些由真人从菜单完成。失败记录要能复现，图片与日志只给脱敏片段。

| 记录项 | 填写内容 |
|---|---|
| 版本与入口 | 分支、提交、实际加载的三个自研模组版本、菜单或命令、世界类型 |
| 操作与起点 | 人工或脚本、起始物资、是否预置或补料、可复现步骤 |
| 世界变化 | 工单编号和图纸路径、施工者、等级、实际方块、动力、投入、在途、产物与最终实存 |
| 异常与恢复 | 何处中断、撤单和重载后的结果、尚未对账的差额、下一项最小复现 |
| 测试范围 | 执行命令、通过与失败项、没有运行的项目及原因 |

## 建议技能（Suggested skills）

环境具备时，跨会话交接可用 `handoff`，独立代码审查可用 `review`。没有这些技能也可以按本页的入口和证据要求工作。交接只补新增结论及其依据，详细设计、玩法说明与历史测试留在各自文档。
