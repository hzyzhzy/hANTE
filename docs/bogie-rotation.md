# 可转动转向架与资源包配置（bogie rotation）

hANTE 1.2.0 移植了 MTR34 的**转向架旋转**：列车车体的位置、偏航、俯仰和车厢有效间距不再只由轨道中心的一个点决定，而是由前后两个转向架在轨道上的切向采样点决定。转向架位于弯道两侧时会自动“内收”，车体沿两转向架的连线排布，过弯与过竖曲线时姿态更接近真实列车。

本篇分为两部分：

1. **让车体使用可转动转向架姿态**：资源包作者只需在车型的基础类型字符串中追加两个 `ante:bp` 标记，不需要写脚本。
2. **让模型里可见的转向架部件真正转动**：把转向架拆成独立模型，用 JavaScript 的 `train.getBogies(carIndex)` 读取每帧转向架相对姿态并绘制。

> 注意：`ante:bp` 只决定“车体与转向架连线”的姿态，不会自动识别 BBModel/OBJ 里名为 `bogie` 的骨骼并让它旋转。可见转向架子模型的动画见[后半部分](#让模型里可见的转向架转动)。

> **MTR/YMTR 自带列车（如 SP1900）的独立转向架已额外改进**：YMTR/MTR34 原版只是用固定局部偏移把通用 `MODEL_BOGIE` 网格画在原始车体姿态下，所以过急弯/掉头时车体转了、外端转向架仍朝一个方向平移。hANTE 1.2.0 现在自动用原生 `TrainProperties.bogiePosition/isJacobsBogie` 的中心参与车体弦姿态（普通车每车 ±b；Jacobs 首车 [-b,+spacing/2]、中间车 ±spacing/2、尾车 [-spacing/2,+b]），再把 `renderCar` 中普通车每车两个/Jacobs 最外端转向架、以及 `renderConnection` 中 Jacobs 所有内部共享转向架，绕各自原生连接枢轴按该处轨面切向旋转相对 `yaw/pitch`。因此转向架沿钢轨平滑转向且不会脱离车体；无需写 `ante:bp`，显式 `ante:bp` 仍优先，车体网格、车门仍按弦姿态正常渲染。仅驱动原生独立 `MODEL_BOGIE`，烘焙或自定义 JS/OBJ 的转向架仍需按下文拆分后用 `getBogies`。

## 1. 在列车型号中开启转向架姿态（无脚本）

### 1.1 普通 MTR 自定义列车（JSON）

在资源包的 `assets/mtr/mtr_custom_resources.json` 的 `custom_trains` 条目里，把 `base_train_type` 写成**规范基础类型 + `ante:bp1` + `ante:bp2`**：

```json
{
  "custom_trains": {
    "demo_train": {
      "name": "Demo Train",
      "base_train_type": "train_9_2_ante:bp1=-3_ante:bp2=3",
      "model": "mtr:demo/train.obj",
      "model_properties": "mtr:demo/train.json",
      "texture_id": "mtr:demo/train.png",
      "flipV": true
    }
  }
}
```

- `train_9_2`：MTR 的规范基础类型，表示单节车长 **10 m**、宽参数 2（`train_<N>_<W>` 的单车长度为 `N + 1` m）。
- `ante:bp1=-3`：第一个转向架位置为 -3 m。
- `ante:bp2=3`：第二个转向架位置为 +3 m。
- 三个部分之间用下划线 `_` 连接；`ante:bp1=` / `ante:bp2=` 必须小写，不要加空格。
- 对 BBModel 列车同样适用：只要它具有 `base_train_type` 并使用 MTR 的模型渲染器，就可以追加这两个标记。

### 1.2 纯 JavaScript 绘制的列车

使用 `base_type` 完全由脚本绘制车体的车型，把标记加在 `base_type`：

```json
{
  "custom_trains": {
    "demo_script_train": {
      "name": "Demo Script Train",
      "base_type": "train_9_2_ante:bp1=-3.5_ante:bp2=3.5",
      "script_files": [ "mtr:demo/train.js" ]
    }
  }
}
```

### 1.3 已有 MTR 模型 + 附加 JS 的混合车型

同时写了 `base_train_type` 与 `script_files`、但没有 `base_type` 的车型，MTR 会以 `base_train_type` 对应的建模型渲染器为底，再叠加 JS。此时同样把标记写在 `base_train_type` 里即可；JS 显示屏、车轮等附加部件会跟随新的车体姿态。

### 1.4 参数规则

| 写法 | 含义 |
| --- | --- |
| `ante:bp1=-3` | 负方向一侧转向架的位置（米） |
| `ante:bp2=3` | 正方向一侧转向架的位置（米） |
| 只写 `ante:bp1` 或只写 `ante:bp2` | 另一个转向架使用默认值 `+spacing/2` 或 `-spacing/2` |
| 两个都不写 | **不启用姿态替换**，列车完全按 MTR 原版算法计算（保持旧资源包零回归） |

`spacing` 是列车单车长度参数，等于规范基础类型的 `TrainType.getSpacing(baseTrainType)`。例如 `train_9_2` 的 `spacing = 10`，默认转向架在 `-5` 与 `+5`；上面显式写成 `-3`、`+3` 后，转向架向车中收拢，虚拟转向架弦长缩短，弯道上车体姿态会更灵活。

必须满足：

- `bp1 < bp2`，两个数都必须是有限数值（可写小数和负号，例如 `-3.25`、`3.75`）。
- 推荐 `|bp| <= spacing / 2`，即转向架位于车体半长以内；过伸布置（`|bp|` 略大于 `spacing/2`）现已可作为车体两端外的悬伸转向架正常跟随轨道，但 `|bp|` 过大仍会在真正到达轨道路径首尾时被限制在路径端点。对短车不要照搬长车的 `±8` 之类数值。
- hANTE 的解析器允许的最大绝对值是 `spacing * 4`；超过范围、顺序颠倒、非数字/NaN/无限值会记录一条以 `[hANTE]` 开头的 WARN 并回退默认值。若整对参数无效，该车型不启用姿态替换。
- **只写一个标记也会启用替换**（另一侧取默认值）；如果只想让脚本读取默认转向架而不改变原版车体姿态，请不要写任何 `ante:bp` 标记。

#### 转向架姿态的计算方式

- 每节车按其前后端轨面进度计算两个转向架的进度；每个转向架以**自己的轨面进度**为中心，沿整条可用轨道路径在其前后取切向采样点（默认 ±1 m；接近路径首尾时缩小采样半径，最小 `0.1` m），得到该处轨面位置（+1 m）、偏航 `yaw` 与俯仰 `pitch`。采样范围不再被限制在整列车占据的区间内，因此最前/最后转向架过弯或过道岔时会与中间转向架一样随脚下轨道转动，`ante:bp` 略超出车体半长时也能保持在车外悬伸位置；只有真正到达轨道路径首尾时才只向路径内侧取样。
- 车体位置为两转向架弦的中点，并按车体原点相对两转向架中点的偏移沿**单位化弦长**回退（因此 `bp1=-3, bp2=+5` 时车体原点向一侧偏 1 m，而不是被未归一化弦长放大）。
- 车体偏航为两转向架连线在 XZ 平面的 `atan2`，俯仰为连线仰角的 `asin`；两转向架重合时俯仰回退为 0。
- 有效车厢间距 `realSpacing = |P2 - P1| + spacing/2 - |bp1| + spacing/2 - |bp2|`，用于车门对位、乘客/座椅位置与车厢连接计算。左右门扫描使用同一姿态。

### 1.5 必须使用“规范基础类型”

MTR 的 `TrainType.getSpacing` 只有在开头是 `train_`、`boat_` 等交通方式前缀时才允许后面有多余的下划线分段；直接写枚举别名时要求整个字符串精确匹配。因此：

```json
"base_train_type": "k_train_small"
```

本身可以正常工作，但

```json
"base_train_type": "k_train_small_ante:bp1=-6_ante:bp2=6"
```

中的别名将无法被识别，MTR 会把 `spacing` 当成默认的 2，导致转向架位置和车长全部错误。

请先把别名换成它的规范 `baseTrainType`，再追加标记。常见对应关系：

| 原版车型别名 | 规范写法 | spacing（单车长度参数） |
| --- | --- | --- |
| `SP1900` / `C1141A` / `M_TRAIN` / `K_TRAIN` / `S_TRAIN` / `K_TRAIN_TCL` / `A_TRAIN_TCL` / `E44` | `train_24_2` | 25 |
| `SP1900_SMALL` / `C1141A_SMALL` | `train_20_2` | 21 |
| `K_TRAIN_SMALL` / `S_TRAIN_SMALL` / `M_TRAIN_SMALL` / `K_TRAIN_TCL_SMALL` | `train_19_2` | 20 |
| `SP1900_MINI` / `C1141A_MINI` / `E44_MINI` | `train_12_2` | 13 |
| `M_TRAIN_MINI` / `K_TRAIN_MINI` / `S_TRAIN_MINI` | `train_9_2` | 10 |
| `MINECART` 等小型车 | `train_1_1` | 2 |

因此对于原来写 `"base_train_type": "k_train_small"` 的车型，应改为：

```json
"base_train_type": "train_19_2_ante:bp1=-6.5_ante:bp2=6.5"
```

而不是在 `k_train_small` 后面直接加标记。自定义车请按实际模型长度选择 `train_<N>_<W>`（单车长度 = `N + 1` m）。

### 1.6 验证与兼容性

1. 使用加载了资源包的测试世界生成一列该车型，确认车长/车门数量正确；如果车长明显变短，通常是用了枚举别名导致 `spacing` 回退成 2。
2. 让列车通过一个明显弯道，观察车体是否沿前后转向架连线倾斜（不再是整节车只跟着轨道中心点）；可分别测试正常方向与折返状态。
3. 确认停站时左右车门与站台对位、乘客座位与车厢连接带没有明显错位。
4. 多人游戏中，**客户端与服务端都需要安装协议兼容的 hANTE；当前 1.2.5 为协议 11**（1.2.0–1.2.3 的协议 10 与之不兼容）。转向架姿态会影响服务端的门/乘客位置计算，只装客户端的旧版本会忽略标记并沿用原版算法。
5. MTR34 上游对**所有列车**都无条件套用转向架姿态；hANTE 为避免旧资源包外观突变，只对写了有效显式 `ante:bp` 的车型启用替换。没有写标记的既有列车（包括 MTR 原版小型车）沿用原版姿态。

## 2. 让模型里可见的转向架转动

### 2.1 拆分模型

标准 MTR 模型属性只知道“整节车模型”及门/灯等部件，不会自动旋转转向架骨骼。要让轮对、构架等可见转向架随轨道弯曲而偏转，推荐：

1. 从车体模型中**移除**原本固定在车底的转向架几何体（保留车体、底架、车门、车内座椅等）。
2. 把前后转向架各导出一个独立模型文件，原点放在**转向架中心**，例如 `bogie.obj`（或 BBModel）。也可以只导出一个模型，按索引区分左右/前后。
3. 在列车的 JavaScript 渲染脚本中，用 `train.getBogies(carIndex)` 取得两个转向架相对车体的实时姿态，再用 `ctx.drawCarModel(模型, carIndex, 变换矩阵)` 绘制。

如果模型是 JS 全绘制的（使用 `base_type`），车体本身也由脚本绘制，仍用 `ctx.drawCarModel` 画车体与转向架；`getBogies` 返回的坐标已经是相对车体坐标系的量，可直接叠在 `Matrices` 上。

### 2.2 JavaScript API：`train.getBogies(carIndex)`

```text
train.getBogies(carIndex: int): List<ScriptPositionRotation>
```

- 返回该车厢的**两个转向架**（`get(0)` 对应 `ante:bp1` 一侧，`get(1)` 对应 `ante:bp2` 一侧）的每帧快照；`carIndex` 越界或该车暂无有效姿态时返回空列表。
- 每个 `ScriptPositionRotation` 提供两种访问方式（Rhino 与 GraalJS 均可）：
  - MTR34 风格方法：`position(): Vec3`、`yaw(): float`、`pitch(): float`
  - JavaBean getter：`getPosition()`、`getX()`、`getY()`、`getZ()`、`getYaw()`、`getPitch()`
- 坐标系：位置是**相对车体原点**的以米为单位的三维偏移（已包含高度，约在轨面上方 1 m）；`yaw`、`pitch` 是该转向架相对车体偏航/俯仰的差值。车体的世界位置、车体总偏航/俯仰与滚转由 `ctx.drawCarModel` 的车体基底姿态处理，脚本只需要负责相对量。
- 数值为当前渲染帧按需从 `railProgress`、路径距离与 `reversed` 实时计算，不依赖列车构造器缓存；折返、手动驾驶及刚出库的列车也能读取。
- 没有显式 `ante:bp` 的列车也可读取（默认位于实际 `spacing/2` 车端）；但要同时得到弯道上更自然的车体姿态，建议按第 1 节显式配置。
- 注意：该 API 返回**快照**，可在 `render` 中使用；不要在其他线程长期保存对象。

### 2.3 绘制示例

下面的 `bogieModels` 代表已经上传好的独立转向架模型（`ModelCluster`/`DynamicModelHolder`，加载方式与普通车体模型相同：`ModelManager.loadPartedRawModel` / `Resources.idRelative`，再经上传辅助函数得到）。`render` 中循环每节车厢：

```javascript
function render(ctx, state, train) {
  const mat = new Matrices();
  for (let car = 0; car < train.trainCars(); car++) {
    const bogies = train.getBogies(car);
    if (bogies == null || bogies.size() < 2) continue;
    for (let i = 0; i < bogies.size(); i++) {
      const b = bogies.get(i);
      mat.pushPose();
      mat.translate(b.getX(), b.getY(), b.getZ()); // 相对车体原点的偏移（米）
      mat.rotateY(-b.getYaw());         // Rhino 绘制原始 OBJ 时注意方向取负
      mat.rotateX(b.getPitch());        // 相对车体的俯仰差
      ctx.drawCarModel(i == 0 ? bogieModels.bogie1 : bogieModels.bogie2, car, mat);
      mat.popPose();
    }
  }
}
```

说明与调参：

- `bogieModels.bogie1` / `bogieModels.bogie2` 是示意名称，按您的模型分组替换为实际上传结果。若前后转向架几何相同，可以都传同一个模型。
- 该相对姿态与 MTR34 的 `bogiesRelative` 约定一致。若您的转向架模型导出时车头方向与车体相反（例如沿用了 MTR 轮对的局部朝向），需要在 `translate` 后先额外加一次 `mat.rotateY(Math.PI)` 再应用 `b.yaw()`；以模型原点和朝向实际测试为准。
- 若模型的滚转/轮径动画由脚本自己控制，可在 `mat.popPose()` 前继续叠加局部旋转/平移；`getBogies` 只提供转向架位置的偏航与俯仰，不包含车轮自转、悬挂弹簧压缩或转向架自身的倾摆。
- 转向架原点应在自己的旋转中心（通常在两轴中心、轨面附近）；若模型原点在车体底部，需要先在模型导出时修正，或在 `mat.translate` 中补上固定偏移。
- 需要动态隐藏原模型中的固定转向架时，可像普通 OBJ 分组一样把转向架拆成独立分组/文件；不要同时保留车体模型里的旧转向架，否则会看到“双层转向架”。

### 2.4 常见问题

**Q：加了 `ante:bp` 后，所有车的转向架都变了吗？**  
不是。只有该车型的 `base_train_type` / `base_type` 中写了有效标记才会改变姿态替换；其他车型不受影响。

**Q：MTR 原版自带的小型车为什么转向架在车挡处？**  
MTR 原版小型车的模型车体比 `spacing` 更短，若给它们写了按长车习惯放大的 `ante:bp`，转向架会落到模型车体之外很远；没有显式标记时 hANTE 不改变原版姿态。请按实际模型轴距选 `|bp| <= spacing/2` 左右的值，或移除标记保持原版姿态。若列车已真正驶到轨道路径的尽头（如车挡/车库终点），转向架仍会被限制在该路径终点，这是路径边界而不是车长边界。

**Q：为什么之前最前/最后转向架看起来是固定死的？**  
旧的移植沿用了 MTR34 把转向架采样范围限制在整列车占据区间的做法。首车最前端、尾车最后端的转向架正好位于该区间边界，只能向车内侧取样，并且位置用采样中点近似，所以看起来被钉在列车两端。1.2.0 已改为以转向架自身轨面进度为中心、在实际可用轨道路径内对称取样，并直接以转向架自己的轨面点为位置；该问题已修复。

**Q：车体姿态变了，但模型上的转向架还是旧的/反方向？**  
`ante:bp` 只改变车体姿态，不直接驱动模型部件。请按 2.1～2.3 把转向架拆出并用 `getBogies` 绘制；模型朝向问题按 2.3 的说明加 `rotateY(Math.PI)` 调整。

**Q：我只想显示可转动转向架，不想改变车体姿态？**  
不写 `ante:bp` 可保持车体原版姿态，仍可在脚本中调用 `getBogies` 读取默认车端的切向姿态来绘制独立转向架；但车体本身不会按转向架连线调整，弯道上可能与转向架有少量相对位移。要完整效果请同时启用显式标记。

**Q：老版本 hANTE 或只装 MTR34 上游可以使用同一个资源包吗？**  
字符串标记是向后兼容的：旧版 hANTE 会忽略不认识的 `ante:bp` 段并保持原姿态；MTR34 上游识别相同标记（但上游对无标记列车也强制计算，且不对称 bp 的中点点位移存在未归一化问题）。如果希望在 MTR34 与 hANTE 1.2.0 都获得正确效果，建议使用对称或接近车体中心的 bp 值，并在 hANTE 中验证。
