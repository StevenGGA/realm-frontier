# MCC 七国营造图纸

每个文明一个 Python 生成器。输出是具体的方块阵列和预留空间。游戏使用 Structurize 装饰蓝图，由领地志逐片提交给 MineColonies。纯几何生成器不写游戏目录，不需要存档。生成物放在独立工作目录，不提交本地测试实例或发行包。

## 阶段升级

七国各有 3、3、5 阶三座奇观。每次玩家确认只授权一阶。阶段内的原生工单串行，上一张需核对编号、路径和落点，并在原生工单结束后验收实块。施工时，主工和最多三名空闲协作工共用工单，协作工仅参与适合的实心方块放置。主工独立处理清场、细部和完工。材料走实物库存。手动调度、已有任务、缺料、饥饿和工地未加载都可能导致协作减少。

在仓库根目录用 Python 3.12 和 NumPy 从 V4 原稿生成 V5。以下命令需要一个新目标目录，保留 V4 索引和蓝图以识别原有分片记录。不要把重新生成的旧版文件混入运行中的存档。

```powershell
$base = "D:/Games/Patch-Sources" # 本版 Patch-Sources.zip 解压目录
$game = "D:/Games/MCC" # 本版客户端实例
$source = Join-Path $base "WondersV4"
$out = Join-Path $base "WondersV5-Rebuild"
if (Test-Path -LiteralPath $out) { throw "请指定新的输出目录" }
New-Item -ItemType Directory -Path $out | Out-Null
Copy-Item -LiteralPath "$source/pack" -Destination "$out/pack" -Recurse
foreach ($country in @("East","West","North","Sand","Forest","Harbor","End")) {
    $script = $country.ToLowerInvariant()
    python -B -X utf8 "mcc/wonders/stages/$script.py" --src "$source/$country" --out "$out/$country"
    if ($LASTEXITCODE -ne 0) { throw $country }
}
python -B -X utf8 mcc/wonders/stage_pack.py --root "$out"
if ($LASTEXITCODE -ne 0) { throw "阶段生成失败" }
python -B -X utf8 mcc/wonders/stage_pack.py --root "$out" --check
if ($LASTEXITCODE -ne 0) { throw "阶段回读失败" }
python -B -X utf8 mcc/build.py --mods-dir "$game/mods" --wonders "$out/pack/blueprints/mcc_wonders" --jar mcc/build/libs/mcc-1.0.0-dev.jar
```

打包时同时校验两份城市规划补丁。不要再安装同名上游模组。复用发行版图纸可直接采用上级 README 的构建命令，无需重生成。

阶段索引名为 `Wxx.stages.tsv`，各列依次为阶段序号、阶段名、文件、相对锚点 X/Y/Z、本区新增块数、宽高深。每阶仅编码本次新增目标，其他位置保留。单张体积上限 2,650,000 格，最大宽深 208 格。入口脚下就是 Y0，不能把设计预留深度加到地面的 Y。验收按当期增量，既有工位不可用预计将建的方块占位。

## 旧版分片重建

在仓库根目录使用 Python 3.12、NumPy 和下列 PowerShell 命令。本节用于历史 V3 原型研究，缺少阶段索引，不可直接作为当前版的打包输入。

```powershell
$drawings = [IO.Path]::GetFullPath((Join-Path (Get-Location) "outputs/sovereign/WondersV3"))
foreach ($country in @("East","West","North","Sand","Forest","Harbor","End")) {
    $script = $country.ToLowerInvariant()
    python -B -X utf8 "mcc/wonders/$script.py"
    if ($LASTEXITCODE -ne 0) { throw $country }
}
python -B -X utf8 mcc/wonders/pack.py --root "$drawings"
if ($LASTEXITCODE -ne 0) { throw "转换失败" }
python -B -X utf8 mcc/wonders/pack.py --root "$drawings" --check
if ($LASTEXITCODE -ne 0) { throw "回读不一致" }
```

转换时可追加 `--client-jar` 指向本机原版 1.21.1 客户端，检查方块 ID。可选 `render.py --root 目录 --all --client 原版客户端路径` 使用 Pillow 输出斜俯视与俯视预览，颜色来自本机材质平均值。空位图纸使用 Structurize 的保留方块。单片最长边 32，裁掉外侧全空行列。索引为原始 TSV 行及按行排序的压缩蓝图共同计算 SHA-256。`index/Wxx.rooms.tsv` 单独存放设备点与预留盒，供客户端阅读和现场定位，坐标同样相对西北地坪角。生成器默认从当前工作目录并写入上述 WondersV3 路径。不要手改一片后继续沿用旧版进度。

## 游戏坐标和验收

- 源阵列顺序 Y、Z、X。入口为南侧中点，脚下地坪 y=0。西北地坪角为入口加 `(-width/2, 0, 1-depth)`，宽度整除。索引 XYZ 为相对西北地坪的锚点，Y 已包括地基偏移。不可再次叠加 ymin。
- 联机时客户端与服务端的游戏根目录均需有 `blueprints/mcc_wonders`。发布时必须传入完整图纸目录。领主标记入口并确认后按顺序派工，施工说明见 [领地志](../overrides/领地志.md)。
- 单元验证应覆盖索引、尺寸、入口、预留盒、首片越界、已在位、工单撤销、缺料、续建及重启。区分自动化摆放、原生单片真实施工与全程生存建造。图纸仅标出职业屋和机械接口，不能把空位算成可运行设备。
