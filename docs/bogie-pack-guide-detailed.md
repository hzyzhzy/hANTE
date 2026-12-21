# 追加包转向架适配指南（详细版）

> 适用版本：hANTE 1.2.0。本文面向追加包作者、模型作者和脚本开发者，说明怎样让 MTR / YMTR 追加包里的转向架真正随轨道转向，并且始终装在车体上。
>
> 通俗版见 [追加包转向架适配指南（通俗版）](bogie-pack-guide-simple.md)。

## 1. 先分清两件事

hANTE 的转向架效果由两层组成，它们互相配合，但不是同一个东西：

| 层次 | 作用 | 由谁负责 |
| --- | --- | --- |
| 车体姿态 | 决定整节车在弯道上朝哪边、位于哪里 | hANTE；由车型的 `ante:bp1/bp2` 或原生属性驱动 |
| 可见转向架子模型 | 决定轮对、构架相对车体摆多少度 | 追加包模型拆分 + JS 脚本调用 `train.getBogies(car)` 后自行绘制 |

只写 `ante:bp` 只能改变车体姿态。**不会自动把 OBJ、BBModel 或烘焙进车体的轮子拆出来。** 反过来说，只写 JS 而不拆分模型，会出现“旧轮子还固定在车体上，新轮子又叠了一层”的双份转向架。

实验性设置中新增了 **转向架旋转支持**（配置键 `enableBogieRotation`，默认开启）。它控制 hANTE 的转向架能力：

- 开启：原生列车自动按转向架转向；`ante:bp` 生效；`train.getBogies()` 返回实时姿态；追加包脚本可以绘制独立转向架。
- 关闭：原生列车恢复 hANTE 修改前的姿态和转向架绘制；显式 `ante:bp` 的车体姿态修改也停用；`train.getBogies()` 返回空列表。追加包脚本应当检测空列表并退回“固定转向架”的绘制方式，避免整只转向架消失。

## 2. 三种车型，三种适配方式

### 2.1 MTR / YMTR 自带通用转向架

原生 `JonModelTrainRenderer` 本来就使用独立的通用 `MODEL_BOGIE` 网格。hANTE 会自动读取原生属性，不需要追加包做任何事，也不建议给自带车型重复写 `ante:bp`。

运行时读取的是 `TrainClient.trainProperties` 的 `bogiePosition` 与 `isJacobsBogie`。设原生像素偏移为 `zPx = (int)(bogiePosition * 16)`，实际半径为 `b = |zPx| / 16`：

- 普通车型：每节车两个转向架，中心在 `[-b, +b]`。
- Jacobs 车型首车：`[-b, +spacing/2]`，一端是原生外端转向架，另一端是第一个共享关节。
- Jacobs 中间车：`[-spacing/2, +spacing/2]`，两端都是共享关节。
- Jacobs 尾车：`[-spacing/2, +b]`。

hANTE 让车体姿态使用同一组中心，并把 `renderCar` 的通用转向架与 `renderConnection` 的共享 Jacobs 转向架绕各自原生连接枢轴旋转。它不会把转向架网格硬移到轨面点上，因此不会出现“轮子贴轨了但转向架脱离车体”。

### 2.2 `model_properties + OBJ` 动态模型（本 JR 包属于这一类）

典型定义同时包含 `model` 和 `model_properties`，模型里列出了一组 `parts`，OBJ 用 `g` 分组。MTR 会按 `model_properties` 的长度、宽度生成基础车型。这类模型必须做下面四步：

1. 从车体模型中移除旧转向架几何或对应的 `parts` 条目；
2. 把前后转向架分别导出成以自身旋转中心为原点的独立模型；
3. 用 `ante:bp1/bp2` 告诉 hANTE 这两个中心在车体局部坐标的哪里；
4. 写 JS 渲染脚本，对每节车的两个转向架调用 `train.getBogies(car)` 并绘制。

本文第 4～8 节按这四步具体说明。

### 2.3 纯 JS 车型

如果使用 `base_type` 完全由脚本绘制，车体和转向架都由脚本负责。读取姿态的方法与 2.2 相同；车体本身不需要 hANTE 的 `ante:bp` 修改，除非你确实想让引擎替脚本计算车体弦姿态。若使用 `base_train_type` 而不是纯 JS 的 `base_type`，注意两者含义不同。

## 3. 单位、坐标与符号

这是最容易出错的部分。

### 3.1 长度

- Minecraft 世界、MTR 的车长/`spacing`、`TrainProperties.bogiePosition`、`ante:bp1/bp2`、动态模型 OBJ 顶点、`getBogies()` 返回的位置：都用 **格 / 米**。
- 只有原生 `MODEL_BOGIE.render(..., zOffset)` 的局部偏移是 **1/16 格模型像素**：

```text
zPx = trunc(bogiePosition * 16)
bogiePosition = zPx / 16
```

实测原生 `bogiePosition=3.0` 对应 `zOffset=48`。符号相同：负的 `zPx` 对应负的 `bogiePosition`。

`train_19_2` 的 `spacing` 是 20 格，所以未配置时虚拟转向架默认在车体两端 `±10`；JR 包模型的实际转向架中心更靠内，约为 `±7`，因此必须显式写 `ante:bp`，不要靠默认值。

### 3.2 角度

- `ante:bp` 与姿态里的 `yaw`、`pitch`、`Matrices.rotateY/rotateX` 全部用 **弧度**。
- `15° ≈ 0.262 rad`，`26° ≈ 0.454 rad`，`8° ≈ 0.140 rad`。

### 3.3 `getBogies()` 返回什么

`train.getBogies(carIndex)` 返回该车两个 `ScriptPositionRotation` 快照，顺序与 `ante:bp1`、`ante:bp2` 对应。每个快照：

- 位置相对车体原点，单位米，已经包含约 1 米的轨面高度修正；
- `yaw/pitch` 是转向架处轨面切向相对车体姿态的差值；
- Rhino 脚本中请使用 JavaBean getter：

```javascript
var p = b.position(); // 可用，但不要随即调用 p.x()
var x = b.getX(), y = b.getY(), z = b.getZ();
var yaw = b.getYaw(), pitch = b.getPitch();
```

实测 YMTR 内置 Rhino 中 `position()` 返回的混淆后 `Vec3` 不暴露 `x()/y()/z()`，调用会报 `Cannot find function x`。直接使用 `getX/getY/getZ/getYaw/getPitch` 在 Rhino 与 GraalJS 都稳定。

### 3.4 原始 OBJ 的旋转方向

hANTE 内部车体/转向架使用 MTR 的 yaw 约定；通过 `ctx.drawCarModel` 绘制自行加载的原始 OBJ 时，局部 `rotateY` 的正方向与 `getYaw()` 数值相反。JR 包实测：

```javascript
var relYaw = -Math.atan2(Math.sin(rawYaw), Math.cos(rawYaw));
mat.rotateY(relYaw);
```

必须取负号。丢掉负号时转向架会朝弯道外侧撇；角度越大越明显，看起来像轮子横在钢轨上。`atan2(sin, cos)` 用于把结果归一化到 `(-π, π]`，避免原始值在 `+1.223 → -5.036` 这种 ±π 分支处突然跳变（两者归一化后都约为 `+71°`，取负后都约为 `-71°`，方向连续）。

`pitch` 按本包模型实测直接使用归一化后的 `getPitch()`；如果另一种模型的导出坐标相反，应在直线上先确认俯仰为 0，再在坡道上校准符号。不要盲目同时翻转 yaw 和 pitch。

## 4. 测量模型的转向架中心

### 4.1 OBJ 坐标

以本 JR 包为例，OBJ 的 X 是车宽、Y 是车高、Z 是车长，顶点数值就是格。先用文本搜索找到 OBJ 的 `g DT71`、`g DT21`、`g dt21`、`g f_dt21` 等分组，再统计该组被面引用的顶点在 Z 轴上的分布。

一个分组里可能同时包含前后两只转向架。例如 `DT71` 的 Z 范围是 `-8.549 … +8.549`，负半区与正半区各是一只。取每只的低位轮轴顶点（例如 `y < -0.4`）求 Z 均值，或取主连通几何范围中点，比直接取整个分组或整节车中心可靠。

本次实测：

| 模型族 | OBJ 分组 | 单只轮轴低位顶点 Z 均值 | 写入的 `|ante:bp|` |
| --- | --- | ---: | ---: |
| 211 / 415 / e231 的 DT71 | `DT71` / `m_DT71` | 约 `±7.004` | 7.00 |
| 203 的 DT21 | `dt21` / `f_dt21` | 约 `±6.831` | 6.83 |
| キハ54 的 DT21 | `DT21` | 约 `±7.376` | 7.38 |

注意排除分组中混入的零散远端顶点；它们可能是同一分组里的管件或附件，不应拿来直接算中心。精度取到 0.01 格已经足够；如果模型宽度、轮径或转向架中心本就不在原点，宁可实测也不要用“车长的一半减一”猜。

### 4.2 拆分几何

对每只转向架：

1. 只保留属于该半区的完整面；一个面所有顶点都在同一侧再保留，避免跨半面的面被截断。
2. 保留材质、UV、法线、`usemtl` 和 `mtllib`。本包生成的模型放在原 MTL 同目录，直接沿用相对贴图路径。
3. 以转向架中心为原点平移：负端 `z' = z + pivot`，正端 `z' = z - pivot`。X、Y 不平移，保留原本装车高度和左右位置。
4. 前后外形不完全对称时分别导出 `hante_bogie_neg.obj`、`hante_bogie_pos.obj`；完全对称时也可只导出一份并在脚本中复用。
5. 注意 OBJ 面索引允许 `v/vt`、`v//vn`、`v/vt/vn`。生成器输出 `v/vt/` 这种带尾斜杠但没有法线索引的写法会被 hANTE 的解析器拒绝，报 `Could not read vertex index`。

脚本绘制原始 OBJ 时，模型原点必须就在旋转中心。若原点仍在车体中心，`rotateY` 会把整只能量甩出车体。

## 5. 隐藏车体里的旧转向架

本包两种常见表达：

- 动态模型：从 `model_properties` 的 `parts` 数组中删除转向架部件条目，例如 `DT71`、`m_DT71`、`DT21`、`dt21`、`f_dt21`。原 OBJ 可保留作拆分来源。
- 纯 OBJ 或旧格式：从车体 OBJ 删除对应 `g` 分组，或拆成单独文件。

修改前备份原 `model_properties`。删除后应确认：

- 车体、底架、车门、座椅、受电弓仍在；
- 模型打开时不再有旧转向架；
- 新脚本开启后有且仅有一份转向架；
- 在实验性设置关闭“转向架旋转支持”时，脚本的固定回退仍能画出转向架。

只删除贴图或在渲染时设透明度通常不够，因为原几何可能仍参与深度/材质批次；要从部件列表或模型源中真正移除。

## 6. 写入 `ante:bp`

### 6.1 普通 MTR JSON

`base_train_type` 追加形如下划线分隔的标记：

```json
"base_train_type": "train_19_2_ante:bp1=-7_ante:bp2=7"
```

有多个特性时按 hANTE 的 `ante:` 约定继续追加。必须是规范的 `train_<长度>_<宽度>` 类型，不要用枚举别名再硬加后缀。

### 6.2 带 `model + model_properties` 的动态模型：`base_` 前缀陷阱

MTR 的 `CustomResources` 对动态模型会从 `model_properties` 自动生成 `train_19_2` 一类的 `newBaseTrainType`。只有 `base_train_type` 以 `base_` 开头时，MTR 才把它替换成 `train_`；如果直接写 `train_19_2_ante:...`，它不以 `base_` 开头，会被自动生成的类型覆盖，标记就丢了。

正确写法：

```json
"base_train_type": "base_19_2_ante:bp1=-7_ante:bp2=7"
```

MTR 将开头的 `base_` 替换为 `train_`，最终类型为 `train_19_2_ante:bp1=-7_ante:bp2=7`，hANTE 再解析出转向架参数。

本包实际使用：

| 车型 | 长度/宽度来源 | 最终写入值 |
| --- | --- | --- |
| 211 / 415 / e231 系（11 个条目） | length 19, width 2 | `base_19_2_ante:bp1=-7_ante:bp2=7` |
| 203 系（2 个） | length 19, width 2 | `base_19_2_ante:bp1=-6.83_ante:bp2=6.83` |
| キハ54（2 个） | length 21, width 2 | `base_21_2_ante:bp1=-7.38_ante:bp2=7.38` |

## 7. 用 JavaScript 绘制可见转向架

### 7.1 注册脚本并保留原有脚本

在车型对象加上或在已有 `script_files` 中追加：

```json
"script_files": [
  "mtr:class_211/route_led_415.js",
  "mtr:hante_bogies/class415_1500s.js"
]
```

同一车型的多个脚本的 `render` 都会被调用。原有 LCD、PIDS 等脚本无需修改。转向架模型应在脚本顶层只加载一次，而不是每帧加载。

### 7.2 完整可运行模板

下面是本包最终使用的核心结构（以 7.00 格中心、关闭时刚性回退为例）：

```javascript
// 顶层加载：每个车型环境只执行一次。路径必须指向以自身转向架中心为原点的模型。
var bogieNeg = ModelManager.uploadVertArrays(ModelManager.loadRawModel(
    Resources.manager(), Resources.id("mtr:my_pack/my_bogie_neg.obj"), null));
var bogiePos = ModelManager.uploadVertArrays(ModelManager.loadRawModel(
    Resources.manager(), Resources.id("mtr:my_pack/my_bogie_pos.obj"), null));
var bogieOffset = 7.00; // 与 ante:bp 的绝对值一致，单位格

function render(ctx, state, train) {
    var cars = train.trainCars();
    var mat = new Matrices();
    for (var car = 0; car < cars; car++) {
        var bogies = train.getBogies(car);
        if (bogies == null || bogies.size() < 2) {
            // 开关关闭、尚在出库或没有姿态：保持原版的固定刚性转向架。
            for (var side = -1; side <= 1; side += 2) {
                mat.pushPose();
                mat.translate(0.0, 0.0, side * bogieOffset);
                ctx.drawCarModel(side < 0 ? bogieNeg : bogiePos, car, mat);
                mat.popPose();
            }
            continue;
        }
        for (var i = 0; i < bogies.size(); i++) {
            var b = bogies.get(i);
            mat.pushPose();

            // 1. 位置：hANTE 根据实际转向架中心实时计算，直接使用，不要自己再算偏移。
            mat.translate(b.getX(), b.getY(), b.getZ());

            // 2. 偏航：归一化到最短角，注意原始 OBJ 绘制坐标系要取负。
            var rawYaw = b.getYaw();
            var relYaw = -Math.atan2(Math.sin(rawYaw), Math.cos(rawYaw));

            // 3. 可选的可视安全限位（本包最终参数，普通弯道低于上限时完全精确）。
            if (relYaw > 0.45) relYaw = 0.45; else if (relYaw < -0.45) relYaw = -0.45;
            mat.rotateY(relYaw);

            var rawPitch = b.getPitch();
            var relPitch = Math.atan2(Math.sin(rawPitch), Math.cos(rawPitch));
            if (relPitch > 0.14) relPitch = 0.14; else if (relPitch < -0.14) relPitch = -0.14;
            mat.rotateX(relPitch);

            // 4. 绘制以旋转中心为原点的模型。
            ctx.drawCarModel(b.getZ() < 0.0 ? bogieNeg : bogiePos, car, mat);
            mat.popPose();
        }
    }
}
```

如果使用同一个对称模型同时画前后，可把最后一行改为 `ctx.drawCarModel(bogieNeg, car, mat);`；本包保留正负两份，因为キハ54等模型的正负半区顶点数并不完全相同。

### 7.3 为什么不能简单乘一个比例或去掉 ante:bp

没有显式 `ante:bp` 时，`getBogies()` 为兼容旧脚本，默认在车体两端 `±spacing/2` 采样。它并不是本包实际的 `±7` 中心。曾尝试：

- 去掉 `ante:bp`，把默认 `±10` 的采样角乘 `7/10=0.7`：只是小圆弧近似，真实模型还有前后外伸、非圆曲线，结果“差一点角度”。
- 把该近似角加大到 ±20°：误差被放大，看起来偏得更多。
- 恢复真实 `ante:bp=±7` 和真实 `b.getX/getY/getZ` 后才得到与原生转向架同源的几何姿态。

因此：**要真实转向架姿态，就给真实中心；脚本不要另造一套近似坐标。**

### 7.4 小半径测试环线为什么需要可见限位

本包在玩家用约几格半径的环形测试线测到原始相对偏航可达 `1.223 rad ≈ 70°`，并在分支处原始显示为 `-5.036 rad`（归一化后仍是约 `+71.5°`）。对真实轨道车辆，转向架相对车体的回转角通常只有几度；70° 是“20 格长车 + 约 14 格轴距 + 玩具半径”下精确几何的数学结果，不是正常车辆会出现的姿态。

本包最终在**绘制阶段**做归一化与限位，而不是改 hANTE 几何：

- 偏航上限约 `±0.45 rad ≈ ±26°`，覆盖普通弯道的精确值，只在极端小回环饱和；
- 俯仰上限约 `±0.14 rad ≈ ±8°`；
- 位置仍完全来自实时 `getX/getY/getZ`，不做固定或缩放。

调参经验：限位 6° 时很难看出独立转动，像绑死在车上；15° 在极小车体姿态变化快时会显得“慢半拍”；26° 在本包测试线上能明显跟弯又不横过来。不同轴距/车长/模型应按自己的轨道半径实测，不要把这个数当成 hANTE 协议常量。

## 8. 排查表

| 现象 | 常见原因 | 处理 |
| --- | --- | --- |
| 车体转了，轮子完全不动 | 只写了 `ante:bp`，没有拆模型和脚本 | 按第 4、5、7 节拆分并绘制 |
| 新轮子出现了，但原车体里还有一套 | 旧几何仍在 OBJ/`parts` | 从 `parts` 或车体 OBJ 移除旧转向架 |
| 两套或身体倾斜异常 | 拆分中心不在 0；正负两份叠加 | 检查顶点已减 pivot；确保每次只画一份 |
| 报 `Cannot find function x` | Rhino 中调用 `p.x()` | 改用 `b.getX()` 等 getter |
| 报 `Could not read vertex index` | 生成的 OBJ 面索引带非法尾斜杠 | 输出合法的 `v/vt`、`v//vn`、`v/vt/vn` |
| 轮子朝弯道外侧撇 | yaw 符号反了 | `relYaw = -atan2(sin(raw), cos(raw))` |
| 转向架突然闪到另一个角度 | 未归一化，跨过 ±π | 先 `atan2(sin, cos)` 再归一化和旋转 |
| 大回环像被甩出车外 | 绕非中心原点旋转，或自行用世界坐标位移 | 模型原点移到轴心；位置只用 `getX/getY/getZ` |
| 极小回环时轮子横过来 | 精确几何角达到 70° 以上 | 归一化后在绘制阶段限幅；不要用假中心 |
| 限制太小，像反应慢半拍 | 饱和上限过低 | 在绘制脚本里提高限位，保留真实位置 |
| 改完文件游戏没变化 | 游戏读取另一份已安装副本；或改的是 Java 开关却只刷新资源包 | 核对实例 `resourcepacks` 实际路径；同步副本；脚本用 F3+T，模组 JAR 变更要重启 |
| 关闭开关后转向架消失 | 脚本对空列表直接 `continue` | 加固定回退，按实测中心画 `±offset` 的刚性转向架 |
| 两车组异常、三车组正常？ | 先用日志数据判断，不要先猜车数 | 记录 `cars/reversed/car/i/p/yaw/pitch`；本包最终证实两车数据正常，极端值来自小半径几何 |

## 9. 验证清单

建议每做一个车型就按顺序验证：

1. **资源加载**：启动器出现 `Loaded N custom train(s)`，`latest.log` 没有该脚本的 `EcmaError`、`WrappedException`、`Could not read vertex index`。
2. **静止直线**：车体完整，无落地、悬空、双份或缺失转向架；相对角度应接近 0。
3. **缓弯**：左右转向架均向弯道内侧偏转；轮对沿切向；无瞬移。
4. **小回环**：允许进入饱和，但不能横到 90°、不能脱离或飞出去；若看起来“慢半拍”适当放宽限位。
5. **折返与不同编组**：2 节、3 节、中间车、尾车都检查；日志区分 `reversed` 与各 `car/i`。
6. **开关关闭**：实验性 → 转向架旋转支持关闭后，原生列车恢复原版；JR 包仍画出固定转向架。
7. **性能回归**：固定世界与视角，记录启动时间、稳态 CPU、内存与日志异常。转向架脚本每帧只做若干三角运算和少量 draw call；模型加载应在顶层完成，不要在 `render` 内读取文件或 new 大对象。

## 10. 本 JR 包的实际产物与备份

- 源目录：`C:\Users\ChihayaAnon\Downloads\MTR_srt_JRtrains_G2610`
- 游戏实际读取的已安装副本：`D:\Minecraft\HZYMTR\versions\1.20.1-NanbinYMTR\resourcepacks\MTR_srt_JRtrains_G2610`
- `assets/mtr/mtr_custom_resources.json`：15 个车型全部加入正确的 `base_19_2/base_21_2` 转向架标记与脚本引用；原文件备份为 `*.before_hante_bogie`。
- 8 份 `model_properties` 的 JSON：删除烘焙的转向架部件；每份保留 `*.before_hante_bogie` 备份。
- 8 个车型目录下各有 `hante_bogie_neg.obj`、`hante_bogie_pos.obj`，共 16 个独立转向架模型，全部沿用原 MTL/贴图、UV、法线。
- `assets/mtr/hante_bogies/`：15 个按车型命名的 JS，含真实位置/朝向、方向修正、26°/8° 可视限位及开关关闭时的固定回退。

修改原追加包前请保留备份；若再分发修改版，请同时遵守原追加包作者在 `readme.txt` 中的授权条款。
