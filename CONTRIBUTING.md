# 一起开发

## 分支与提交

从 `develop` 分出短分支，在 PR 中描述玩家能看到的变化。修复 1.6 试玩问题时，从 `main` 分出修复分支，并说明还需同步到哪些地方。不要将同一套 1.6 和 1.7 工程各复制进一个子目录。

```powershell
git switch develop
git pull --ff-only
git switch -c feat/native-delivery
```

按 [首页](README.md) 准备环境。根项目的 `check` 运行 `src/test/java` 下带入口方法的断言程序。Gradle 显示 `test NO-SOURCE` 时，还要看每个 `check…Test` 任务和最终退出状态。常用检查如下。

```powershell
.\gradlew.bat --max-workers=1 check jar
.\gradlew.bat --max-workers=1 -PrealmSmoke=1 compileJava
```

第二条只编译客户端测试驱动。需要启动隔离测试前，用 `prepare-dev.ps1` 补上 `-IncludeSmoke`，检查运行参数和存档保护条件。不要把 `-PrealmSmoke` 带到正式打包命令中。如果依赖已缓存，可加 `--offline`。

## 提交前看三件事

1. **玩家能否到达**。写明从哪个菜单或物品进入。分别标注预置测试、创造供料和真实生存。不要把直接调方法或展示档的完成状态计作生存开局证据。
2. **谁拥有物资**。工单要记录原生编号和图纸路径。区块卸载、重进、撤单、满仓以及不同领主都可能改变结果。报告入料、在途、出料和库存实际变化，注明未核对的差额。
3. **仓库里有哪些文件**。只提交必要源码、数据、测试和文档。不要上传客户端包、第三方模组、账号、令牌、运行日志、存档或 Gradle 缓存。新增第三方资源时注明来源与使用条件，避免公开分发未经确认的资源。

## 独立组件

`core-mod` 与 `industry-mod` 是两个独立 Gradle 工程。开发 Core 时按 [上游清单](core-mod/upstream.lock.json) 将五个同名文件从干净的玩家包 `Game/mods` 放入本地 `core-mod/libs`，运行 `verifyUpstreamDependencies`。Industry 的依赖定义见 [构建脚本](industry-mod/build.gradle)。[历史接口说明](industry-mod/INTERFACE.md) 写于 0.1.1，查当前行为以 0.1.5 源码为准。

当前 Core 源码 0.1.8 与试玩锁定版本不同。修改独立模组时先准备单独的测试目录，明确记录版本组合与兼容性。不要直接把本地构建产物覆盖到玩家包或替换锁定依赖。
