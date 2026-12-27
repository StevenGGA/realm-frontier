# 1.7 开发现场

此分支保存进行中的代码，玩家发行包仍使用 main 的 1.6.0。各模块可编译并不表示已接通。这里没有通过完整生存实测的 1.7 发行包。

## 当前进度

- [NativeFounding](../src/main/java/dev/realm/frontier/city/NativeFounding.java) 与 [命令入口](../src/main/java/dev/realm/frontier/city/NativeFoundingCommands.java) 尝试用背包内的核心和建造工具走原生建城和建筑工小屋派单。接口按同一领主及原位保存回执。重登恢复、领地权限、材料消耗与小屋实际施工待验证。
- [原生分区](../src/main/java/dev/realm/frontier/city/NativeDistrict.java) 有早期木道、选址、原生小屋和分期派工的在研代码。[规划器](../src/main/java/dev/realm/frontier/city/NativeCapitalPlanner.java) 描述候选布局。需要逐种确认土建、工作岗位、床位和设备的实际状态。
- [物流](../src/main/java/dev/realm/frontier/city/NativeFreight.java) 尝试通过工棚、物资请求和取件请求衔接 D03。需要从真实仓库发料、快递员到货、手摇加工、回收入库、满仓挂起和重进不重复交货的证据。
- [生存客户端驱动](../src/smoke/java/dev/realm/frontier/Pioneer.java) 的第一轮在自然世界找到云杉。砍树时攻击输入反复松开，未观察到第一根原木进背包。当前分支已修改长按行为，尚未复测。驱动到达备齐材料的检查点后仍需接入创城和后续工程。不要把启动成功、存档成功或编译成功当作游玩完成。

## 环境与分工

使用首页的依赖准备步骤。需要实测工程时加入 `-IncludeSmoke`。当前工程中的开拓者图纸由 [settler_pack.py](../tools/settler_pack.py) 生成。在干净的开发副本中执行下列命令会向两个本地游戏目录写入云杉风格的开拓者蓝图。已编辑过同名图纸时先备份。

```powershell
py -3 -B -X utf8 tools/settler_pack.py spruce
.\gradlew.bat --max-workers=1 testClasses jar
.\gradlew.bat --max-workers=1 -PrealmSmoke=1 compileJava
```

优先分三个独立改动。第一项验证长按采木、工作台、木镐和自然取石，记录合成两个核心前后的物料。第二项由原生建筑工自建一级小屋并按玩家规划铺出木道。第三项用原生请求做仓库到工棚再回仓的单次实物核对。每次标明实测角色、世界类型、是否补料、输入输出和下一处中断。禁止以创造供料或直接改建筑等级代替生存验收。
