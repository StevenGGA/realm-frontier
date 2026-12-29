# MCC 1.0 · 开发入口

在 `mcc-1.0` 分支开发《魔法、齿轮与殖民地》时先读 [mcc/README.md](mcc/README.md)。当前源码、清单和覆盖文件均在 `mcc/`。使用根目录的 Gradle Wrapper 并传入 `-p mcc`。不提交下载的模组、构建包、个人实例、账号、日志和存档。下方版本和分支说明仅适用于历史工程。

## 列国纪元 · 开发代理入口

接手时先读 [完整交接](docs/AGENT-HANDOFF.zh-CN.md)。当前项目要让玩家从自然采集走到一座居民亲手建成的工业港都，同时保留个人悟道与创造。**单国全程生存尚未验收。**

## 先确认任务和版本

1. 运行 `git status -sb`、`git rev-parse --short HEAD` 和 `git branch -avv`。保留已有改动，确认任务属于哪个分支。产品目标叫 1.0，`main` 是 1.6.0 试玩基线，`develop` 是 1.7 在研代码。新功能从 develop 分支派生，试玩修复从 main 派生，见 [贡献流程](CONTRIBUTING.md)。
2. 对照 [设计目标](docs/ONE-NATION-1.0.zh-CN.md)、[玩家操作](docs/PLAY.md)、[历史实测](docs/ACCEPTANCE.zh-CN.md) 和 [1.7 现场](https://github.com/StevenGGA/realm-frontier/blob/develop/docs/DEVELOP.md)。遇到冲突，按用户最新决定确定目标，按所在提交的代码和实测确定现状。
3. 只执行当前委托。历史待办供排期参考，切勿自动续跑游戏、旧任务或发布。多人协作时先分清各自改哪些文件，由一人负责共用入口、集成和客户端验证。

## 主要约束

- 正式城建走 MineColonies 原生领地、居民、工单、领料与配送。自由镇有独立库存和居民，演示可用。外观、工单入队、实际完工、岗位工作要分别核实。
- 只有地区石料源允许无投入产石。其它工序追踪真实投入、Create 加工、在途和入仓。一级手摇，二级中央动力，前两级人工物流，三级才接蛙港。
- 从玩家可达的入口验证。不要用创造补料、改等级或切换存档证明连续生存。注明脚本、人工、预设与未验证项。不要改真实存档或提交玩家包、第三方 JAR、账号、日志和缓存。

## 开发与交付

按 [环境准备](README.md#第一次运行) 用干净玩家包核对本地依赖。根项目运行 `.\gradlew.bat --max-workers=1 check jar`。测试驱动用独立命令 `.\gradlew.bat --max-workers=1 -PrealmSmoke=1 compileJava`。该属性存在就启用，正式打包要完全省略。Core 和 Industry 各自构建。

交付写清分支与版本、玩家入口、实际改动、执行过的检查、未通过的步骤和复现方式。用 [PR 模板](.github/pull_request_template.md) 自查。改变玩法入口或验收结论时同步更新对应说明。
