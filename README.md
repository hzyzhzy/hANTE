# hANTE

<p align="left">
  <img src="docs/hante-icon.png" alt="hANTE" width="320">
</p>

<p align="left"><a href="#english">English</a> | 中文</p>

hANTE 是
[Aphrodite's Nemo's Transit Expansion (MTR-ANTE)](https://github.com/aphrodite281/mtr-ante)
的独立分支，面向 **Minecraft 1.20.1 / Forge / Fabric** 和 **MTR 3**（包括 YMTR）。
本分支侧重兼容性、驾驶/相机手感、性能，以及挑选上游修复。

本仓库**不是**准备合并回上游的 PR 分支，而是一条独立维护的线路。
上游历史完整保留，便于随时 cherry-pick 需要的修复。

## 与上游的差异

### 跨机场飞机路径修复

ANTE（以及 hANTE 1.1.2 的早期构建）在两个机场之间生成路径时可能报
`gui.mtr.path_not_found_between`。原因是 `BetterPathFinder.addPathPart` 缺少原版
MTR/YMTR `PathFinder` 的“跑道起飞”分支：当列车位于 `RailType.RUNWAY` 且该点只有一个
连接时，原版会把所有跑道端点加入候选；ANTE 改写后没有这一步，飞机无法离开跑道端点
进入空中段。

hANTE 恢复了该分支，并补上：

- `PathPart` 的 `airborne` 标记，避免在空中重复触发跑道逻辑；
- 跳过当前跑道端点和已访问位置，防止自环；
- `addAirplanePath` 使用 8 方向转向步数（不再依赖 `RailAngle` 枚举身份比较）；
- 对 `lastConnections`、`newConnections`、`calculateNewDirection` 的空值保护。

主路径现在可以正常生成。如果整个车厂仍然失败，通常是**地图拓扑**问题，例如：

- 单向跑道只支持一个方向，回程没有可用的起飞/降落跑道；
- 车厂范围内存在完全孤立的侧线，导致车厂取所有侧线的最小成功段数。

### 增强型手动驾驶（移植自 NeoMTR 内置 NTE）

hANTE 把 [NeoMTR](https://github.com/zbx1425/NeoMTR) 内置 NTE 的
**增强型手动驾驶**移植到了 Minecraft 1.20.1 / Forge / Fabric / MTR 3（YMTR 为 Forge 分支）。

功能：

- `/mtrnte virtdrive` 接管当前乘坐的列车；
- 原版 `drive_hmi.png` 驾驶界面：圆形速度表、ATP 黄/红针、目标速度与目标距离条；
- 牵引/制动级位、车门联锁、屏蔽门对标信息、ATP 超速紧急制动；
- 虚拟列车会隐藏原车，避免两辆车头重叠；
- 退出时清理 MTR 的传送/座位状态，避免浮空、无法跳跃/潜行、`/kill` 无效或被传回列车；
- 客户端和服务端使用同一个 jar 时支持多人。

教程：

1. **客户端和服务端安装同一个 hANTE jar**，然后重启；
2. 右键坐进一辆**自动运行**的列车；
3. 输入：
   ```
   /mtrnte virtdrive
   ```
4. 默认键位（MTR 3.6.3）：
   - `↑` / `W`：加速
   - `↓` / `S`：制动
   - `←`：开关车门
   - `X`：回零/惰行
   - 按住潜行约 1.5 秒：退出虚拟驾驶
5. 其他指令：
   - `/mtrnte virtdrive atpcutout`：切除/恢复 ATP（默认开启）；
   - `/mtrnte virtdrive reset`：退出后强制清理卡住的传送/座位状态。
6. 停站接管时给牵引会自动关门，等门动画结束即可起步。

ATP 默认开启；超过 ATP 红针会触发紧急制动。需要完全手动控制时可执行
`atpcutout`。

### 相机与视角

- **相机惯性**：`CameraInertia` + `CameraAccessor` 把惯性偏移烘焙进相机位置；
- **视角滚转**：`Rolling` 支持相机和乘坐位置跟随列车滚转，相机滚转可单独关闭；
- **车厢稳定**：`VehicleRidingClientMixin` 改用不含惯性偏移的相机位置，修复
  “相机在车厢里晃、车厢在画面上被推走”的问题；
- **滚转不再压低相机**（1.1.2）：`Rolling.applyRolling` 恢复滚转造成的 Y 位移，只保留
  水平面内的位移；
- **惯性不再被误清**（1.1.2）：“滚转归零”和“判定下车”使用两个独立超时；
- **过弯采用离心力手感**（1.1.2）：侧向运动使用临界阻尼、无超调；侧向增益从 8 提高到 26。

### YMTR 兼容

- `YmtrAnteFallbackMixin` 关闭 YMTR 的 ANTE fallback 轨道渲染路径。该路径每帧对每根
  铁轨调用两次 `Rail.getPosition`，实测会把帧率压到原来的约 1/5。

### 实验性内存优化（默认关闭）

大追加包环境下模型内存主要来自「所有模型在资源加载时一次性解析并上传」。hANTE 提供了三组
独立开关，把上传推迟到模型第一次真正渲染时：

| 开关 | 作用 |
| --- | --- |
| 实验性：懒加载列车模型 | 列车第一次渲染时才加载 OBJ/BBMODEL |
| 实验性：懒加载 EyeCandy 模型 | 装饰物第一次渲染时才加载模型 |
| 实验性：懒加载轨道模型 | 自定义轨道第一次渲染时才解析/上传模型 |

三者都**默认关闭**，保持与原版一致的行为。开启后会在对应模型首次出现时有一次加载延迟，
之后正常；未出现在视野内的追加包内容完全不占模型内存。

> 这些开关只影响内存占用，不会卸载已经加载的模型，因此不会出现模型消失或透明的问题。

### Bug 修复

| 问题 | 修复 |
| --- | --- |
| 跨机场飞机路径无法创建 | 恢复 `addPathPart` 的跑道起飞分支（见上文） |
| 缆车在某些角度无法连接 | `RailCalculator.calculate` 不再用 `Section.isValid()` 过滤结果；任一参数为 NaN 时旧逻辑会丢弃整组结果 |

## 版本

当前版本：**1.1.14**，基线为上游 `alpha` 的 `0506691f`。

### 1.1.14 主要变更

- 从 ANTE 1.1.1 移植 **贝塞尔曲线轨道模式**：
  - 手持 MTR 轨道连接器对着空气右键，可在「原版」与「贝塞尔曲线」路径模式间切换，快捷栏提示当前模式；对着方块右键仍执行原有的连接/移除操作；
  - 贝塞尔模式下，新连接的两点轨道生成一条以两端节点位置与朝向为控制条件的三次贝塞尔曲线（曲线长度为实际弧长，按弧长取点）；双向轨道各自生成反向曲线；
  - 列车运行、轨道角度、坡度、轨道超高/滚转偏移、脚本列车、轨道模型铺设与拾取提示均按贝塞尔曲线的实际弧长与位置工作；刷子指向贝塞尔轨道时，拾取提示显示 `BezierCurve` 与曲线长度；
  - 贝塞尔曲线随轨道一同保存、加载并通过轨道数据包同步（协议版本 9）；
  - **YMTR 兼容**：不接管 MTR/YMTR 的 `RailwayData.simulateTrains` 轨道同步，也不覆盖 `RenderTrains` 的私有 lambda 回调，避免复现 ANTE 1.1.1 在 YMTR 上轨道数据仍在但全部不渲染的问题；YMTR 自带的 ANTE fallback 路径仍由 hANTE 原有的 `YmtrAnteFallbackMixin` 关闭；
  - 多人游戏需要客户端和服务端使用同一版本的 hANTE（协议版本 9）；协议不匹配的旧版（如 1.1.13）无法加入新版服务端；
- 移植 ANTE 1.1.1 的 **轨道变形** 渲染选项（`hANTE 客户端配置 → 常用 → 轨道变形`，默认开启）：开启立体轨道模型时沿轨道曲线逐顶点弯曲轨道模型，减少弯道接缝与挤压；关闭后使用逐段刚性模型。该功能比普通立体轨道渲染更耗性能，且启用时不会使用实例化轨道渲染；默认开启但可随时关闭；
- 未移植 ANTE 1.1.1 的 GraalJS 迁移（hANTE 仍使用 ANTE 1.1.0 同版 Rhino，JS 兼容口径不变），也未包含上游后续 alpha 的轨道路径编辑器、路线创建器等实验性内容。
- 已在 YMTR 测试实例中用自动化游戏内测试验证：真实服务器创建的贝塞尔轨道（双向）可经轨道数据包同步到客户端，并在开启立体轨道时以 3D 轨道模型沿曲线渲染、关闭立体轨道时以原生双线渲染；轨道包与 `Rail` 往返后曲线的模式、长度、中点、终点和有效性保持一致。
- 修复 **极远坐标（数百万格）移动卡顿/视角抖动**：`CameraMixin` 原先即使没有激活滚转或惯性偏移，也会把原版双精度相机位置转成 `Vector3f`（float）再写回，400 万格处仅 X/Z 方向就被量化到 0.25 格步进；现在相机基准位置全程保留 `Vec3` double，只有确实存在滚转或惯性偏移时才把相对偏移以 double 加到原位置上。`Rolling.Rotation` 的车厢参考位置、平滑位置与 `CameraInertia` 的位置/速度采样同步改为 double，避免大坐标下偏移计算本身被 float 量化。

### 1.1.13 主要变更

- 摇晃改为按车型独立控制，并在「视角」菜单新增金色加粗高亮的 **摇晃** 标题和 **启用摇晃（总开关）**；关闭总开关后停止全部摇晃并隐藏其余摇晃选项：
  - 列车默认开启 **60%**，渡轮/船只默认开启 **50%**，缆车默认开启 **70%**，飞机默认关闭且幅度默认 **10%**；各车型均有独立开关与 0%～200% 幅度滑条；
  - 「经过轨道节点时摇晃」「随机时间间隔摇晃」移到车型选项上方作为全局触发方式，所有车型摇晃都关闭时隐藏；
  - 各车型及上下车幅度滑条在对应开关关闭时隐藏；
  - 上下车摇晃改为独立开关与独立幅度（默认开启 **30%**）：仅检测到真实上下车事件（`Train.ridingEntities` 变化）时触发一次短暂衰减的轻柔摇晃，不再叠加基础摇晃倍率；对应车型摇晃关闭时不触发；
- 「视角」菜单的 **滚转**、**惯性** 也使用同款金色加粗高亮标题；「实验性」页删除与父菜单重复的“实验性功能”大字，**内存优化**、**距离现象修复** 改为同款高亮标题；
- 新增顶层 **调试** 分类，原「脚本: 显示 JS 调试信息」开关移入其中；
- 清理第一方源码中冗长、复述性的注释及遗留注释代码，只在非直观处保留极少数简短说明。

### 1.1.12 主要变更

- 修复 **JS LCD 不跟随列车摇晃**（1.1.10 / 1.1.11 回归）：1.1.10 将摇晃旋转从车身姿态中拆出做缆车修复时，车身摇晃的旋转符号写反了，导致它与 hANTE 脚本列车用于 JS LCD 等脚本绘制部件的姿态方向相反——看起来就是 LCD 不跟车厢一起摇。现已恢复与 1.1.9 一致的符号约定，JS LCD 及其他脚本绘制的部件重新与车厢同步摇晃；
- **上下车加大幅度默认值由 +50% 改为 +10%**（滑条范围仍为 0% ~ +200%）。

### 1.1.11 主要变更

- 「上下车时加大摇晃」改为检测**真实上下车事件**：通过 MTR3 的 `Train.ridingEntities`
  （乘车玩家 UUID 集合）变化判断——有玩家上车（UUID 新增）或下车（UUID 移除）才触发
  摇晃加重，随后按约 1.8 秒时间常数平滑衰减；仅开门不再触发（1.1.10 的开门判定太不真实）；
- 其余默认值与开关同 1.1.10：摇晃默认开启、默认 70%、滑条上限 200%；轨道节点摇晃 /
  随机时间间隔摇晃 / 上下车加大摇晃 / 上下车加大幅度（默认 +50%，最高 +200%）。

### 1.1.10 主要变更

- 列车摇晃默认改为**开启**，默认幅度 **70%**（100% 为 MTR4 默认幅度，已证明偏晃）；
  幅度滑条上限提高到 **200%**；
- 摇晃拆分为独立选项（均在「视角」页）：
  - **经过轨道节点时摇晃**（默认开）：车厢跨过轨道节点 / 分段边界时产生一次明显摇晃；
  - **随机时间间隔摇晃**（默认开）：运行时按随机间隔轻晃（MTR4 巡航晃动）；
  - **上下车时加大摇晃**（默认开）与 **上下车时加大幅度**（默认 +50%，最高 +200%）：
    检测到车门开启（乘客上下车）时，摇晃被推到明显幅度并额外增加设定倍率；
- 每节车厢增加随机相位，避免各车厢整齐划一地同步摇摆；
- 修复缆车摇晃：缆车仍会绕挂点摆动，但**缆绳夹（grip）不再跟随摇晃旋转或平移**，
  始终保持固定在缆绳上；此前缆绳夹随整车摇晃会被甩离缆绳。

### 1.1.9 主要变更

- 新增 **MTR4 同款列车摇晃**（车辆振荡）：列车运行时每节车厢会绕自身纵轴左右轻摇——
  巡航时偶发轻微晃动，经过轨缝 / 轨道分段处时幅度加大，停车后逐渐平息；
  算法移植自 MTR4 的 `Oscillation` / `VehicleExtension.simulate`（含 1 秒周期、
  5 秒斜坡、2 秒衰减），并适配了 MTR 3 的 blocks/tick 速度单位；飞机不摇晃。
  **默认关闭**，需在设置中手动开启；
- 设置界面「视角」分页新增 **启用列车摇晃** 开关（默认关闭）与 **列车摇晃幅度** 滑条
  （0%~150%，100% 为 MTR4 默认幅度，150% 为 MTR4 上限）；配置保存在 `mtrsteamloco.json`
  的 `enableTrainSway` / `trainSwayMultiplier`。
- 摇晃同时作用于 MTR 原生列车、hANTE 脚本列车（ScriptedTrainRenderer）以及 D51 / DK3 蒸汽列车，
  车厢连接处也跟随摇晃；视角滚转仍只使用轨道超高，不随 1 Hz 摇晃晃动。

### 1.1.8 主要变更

- 修复与 **方速（fangsu）** 的兼容问题：方速在探测 hANTE 的眼糖方块实体时按
  `""` → `fabric.` → `forge.` 顺序查找 `BlockEyeCandy$BlockEntityEyeCandy` 并反射
  `isPlatform()`，且只捕获 `NoSuchMethodException`。由于 universal 包同时携带两套类，
  Forge 上会先命中 Fabric 变体，其方法描述符含 Fabric 中间名，反射解析抛出
  `NoClassDefFoundError` 并逃逸，导致方速的开门方向判定整局失效、每 tick 刷屏写日志。
  现在 jar 内额外附带一个**不含任何 Minecraft 类型的纯接口**（裸包名），并让两侧真实类
  实现它，方速的探测第一项即命中且反射安全——开门方向判定恢复正常，刷屏消失；
- 该修正随构建自动应用（`mergeJars` 之后执行），对 Forge 与 Fabric 两个平台同时生效。

### 1.1.7 主要变更

- 配置界面：「实验性」分页内新增 **内存优化** 与 **距离现象修复** 两个分组，
  并去掉各选项的「实验性：」前缀；
- 修复光影下**阴影抖动**：阴影 pass 使用光源视角矩阵，此前方块实体（屏蔽门、吊板、
  指示牌、闸机）、轨道、轨道节点、列车与装饰物件仍按相机坐标改写平移，导致影子随
  玩家移动抽搐。现在这些绘制在阴影 pass 中一律使用世界坐标；
- 新增**视角晃动守卫**：当同时开启「修复远坐标抖动」与光影时，临时关闭原版的视角晃动
  （否则轨道会随走动抽动）；任一条件解除后自动恢复玩家原本的设置。
- 移除已废弃功能的遗留缓存：此前每列车型都会额外保存一份模型 JSON 与属性深拷贝，
  且这些条目永不回收；现在只在懒加载期间临时持有引用，加载完即释放。

### 1.1.6 主要变更

- 新增 **【实验性】修复远坐标抖动**（默认开启）：hANTE 自己的几何体（轨道、装饰物件、
  脚本列车、节点方块、距离标签）改为「以轨道区块为基准烘焙 + 相机相对矩阵」，
  世界坐标只保留在 double 侧。修复远离出生点后的轨道抖动，以及超过约 1000 万格后
  轨道直接消失的问题；
- 新增 **【实验性】开启 MTR 距离现象修复（Mixin）**（默认关闭）：直接改写 MTR 自身
  渲染中的世界坐标平移，覆盖列车、屏蔽门、吊板、指示牌、线路图。
  注意：开启后乘坐列车时车厢可能错位，且宿主已经修好距离现象时（如 YMTR 3.6.4）不需要它；
- 配置界面重组：新增 **视角** 分页（视角滚转、视角惯性、惯性强度、回弹速度、余晃时间），
  实验性项目统一收进 **实验性** 分页并统一为「实验性：」前缀，JS 调试信息置于该页最前；
- 配置界面标题改为「hANTE 客户端配置」。

### 1.1.5 主要变更

- 新增三组**实验性模型懒加载**开关（列车模型 / EyeCandy 模型 / 轨道模型），**默认关闭**，
  可在 `hANTE 设置 → 实验性功能` 中开启；追加包较多时实测可省约 1.5 GB 内存；
- 模型解析缓存改为弱引用，上传后的 CPU 侧副本可被回收；
- Fabric 侧的 ModMenu 描述与 Forge 统一。

### 1.1.4 主要变更

- 修复跨机场飞机路径缺少跑道起飞段的问题；
- 移植 NeoMTR 内置 NTE 的增强型手动驾驶（HMI、ATP、虚拟列车、指令与教程见上文）；
- 修复退出虚拟驾驶后的浮空、无法跳跃/潜行、`/kill` 无效、偶尔被传回列车的问题；
- 修复停站接管时车门联锁导致无法起步，以及基础模拟把速度夹在 20 km/h 的问题；
- 更新模组名称、作者、主页、MIT 许可证与 HZYMTR 分支图标；
- 新增 Forge + Fabric 双加载器通用包（Fabric 支持已可用）。

## 兼容性

- Minecraft **1.20.1**
- Forge / Fabric 通用 jar（需要 Fabric API + MTR Fabric）
- MTR **3.2.2** / YMTR **3.X.X**
- 多人虚拟驾驶要求客户端和服务端使用同一个 jar

## 构建

需要 **JDK 17**（不是 21）。

```powershell
$env:JAVA_HOME = "<你的 JDK 17 路径>"
$env:GRADLE_USER_HOME = "<你的 Gradle 缓存路径>"
.\\gradlew.bat build
```

产物：
- Forge：`forge/build/libs/forge-<版本>+1.20.1.jar`
- Fabric：`fabric/build/libs/fabric-<版本>+1.20.1.jar`
- 双加载器：`build/MTR-hANTE-<版本>+1.20.1-universal.jar`

发布时只保留双加载器 universal 包，Forge / Fabric 单独产物仅用于本地构建。

已知构建陷阱：

1. **不要使用 `--offline`** —— 首次构建需要联网拉取 parchment 映射。
2. **必须使用 JDK 17**。JDK 19+ 会触发 Loom 的 LWJGL 升级流程，可能报
   `Cannot mutate content repository descriptor 'LoomLocalRemappedMods(...)' after repository has been used`。
3. 如果 `:forge:remapJar` 报
   `Jar ... already contains an access transformer`，执行一次 clean build。

## 授权与致谢

授权继承上游，详见 [LICENSE](LICENSE)。

MTR-ANTE（原名 MTRSteamLoco）由 **Zbx1425** 创建于
[Teacon 2022](https://teacon.cn)，现由 **Aphrodite** 维护。
本分支由 **HZYZHZY** 和 **Ch1hayaAnonQWQ** 维护。

增强型手动驾驶实现移植自 [NeoMTR](https://github.com/zbx1425/NeoMTR) 内置 NTE。

- 上游仓库：https://github.com/aphrodite281/mtr-ante
- 上游文档：https://aphrodite281.github.io/mtr-ante/#
- 上游 Modrinth：https://modrinth.com/mod/mtr-ante
- MTR：https://github.com/jonafanho/Minecraft-Transit-Railway

---

# English

hANTE is an independent fork of
[Aphrodite's Nemo's Transit Expansion (MTR-ANTE)](https://github.com/aphrodite281/mtr-ante),
targeting **Minecraft 1.20.1 / Forge / Fabric** and **MTR 3** (including YMTR).
It focuses on compatibility, driving/camera feel, performance, and selected upstream fixes.

This repository is **not** a pull-request branch intended to be merged upstream; it is a
separately maintained line. The full upstream history is preserved so useful fixes can be
cherry-picked at any time.

## Differences from upstream

### Cross-airport airplane path fix

ANTE (and early hANTE 1.1.2 builds) can report
`gui.mtr.path_not_found_between` when generating a path between two airports. The cause is
that `BetterPathFinder.addPathPart` was missing the runway-takeoff branch used by the
original MTR/YMTR `PathFinder`: when a train is on a `RailType.RUNWAY` position with exactly
one connection, the original adds all runway endpoints as jump targets. ANTE's rewrite did
not, so an airplane could not leave the runway endpoint and enter the airborne segment.

hANTE restores that branch and adds:

- an `airborne` flag on `PathPart` so runway logic is not re-triggered in the air;
- skipping the current runway endpoint and already visited positions to prevent self-loops;
- 8-direction turn-step calculation in `addAirplanePath` (no `RailAngle` enum identity
  comparison);
- null guards for `lastConnections`, `newConnections`, and `calculateNewDirection`.

The main route can now be generated correctly. If a depot still fails as a whole, it is
usually a **map topology** issue, for example:

- a one-way runway supports only one direction (no takeoff/landing runway for the return leg);
- a completely isolated siding inside the depot area makes the depot take the minimum
  successful segment count across all sidings.

### Enhanced manual driving (ported from NeoMTR's built-in NTE)

hANTE ports the **enhanced manual driving** feature from
[NeoMTR](https://github.com/zbx1425/NeoMTR)'s built-in NTE to Minecraft 1.20.1 / Forge / Fabric / MTR 3
(YMTR is a Forge branch).

Features:

- `/mtrnte virtdrive` takes over the train you are currently riding;
- the original `drive_hmi.png` cab display: round speedometer, ATP yellow/red needles,
  target speed and target-distance bar;
- traction/brake notches, door interlock, platform-door alignment information, and ATP
  overspeed emergency braking;
- the virtual train hides the original one, avoiding two overlapping train fronts;
- on exit, MTR teleport/seat state is cleaned up to prevent floating, disabled jump/sneak,
  ineffective `/kill`, or being teleported back onto a train;
- multiplayer support when client and server use the same jar.

Tutorial:

1. Install the **same hANTE jar on both client and server**, then restart.
2. Right-click to sit in an **automatically running** train.
3. Run:
   ```
   /mtrnte virtdrive
   ```
4. Default controls (MTR 3.6.3):
   - `↑` / `W`: accelerate
   - `↓` / `S`: brake
   - `←`: toggle doors
   - `X`: neutral / coast
   - hold sneak for about 1.5 seconds: exit virtual driving
5. Other commands:
   - `/mtrnte virtdrive atpcutout`: cut out / restore ATP (ATP is enabled by default);
   - `/mtrnte virtdrive reset`: force-clear a stuck teleport/seat state after exiting.
6. When taking over at a station, applying power automatically closes the doors; wait for
   the door animation, then the train can move.

ATP is enabled by default; exceeding the ATP red needle triggers emergency braking. Use
`atpcutout` when full manual control is desired.

### Camera and view

- **Camera inertia**: `CameraInertia` + `CameraAccessor` bake the inertia offset into the
  camera position.
- **View roll**: `Rolling` supports camera and passenger-position roll with the train; camera
  roll can be disabled separately.
- **Car stability**: `VehicleRidingClientMixin` was reworked so cars use a camera position
  without the inertia offset — fixing the "camera shakes inside the car while the car is
  pushed around the screen" problem.
- **Roll no longer pushes the camera down** (1.1.2): `Rolling.applyRolling` restores the Y
  displacement caused by roll and keeps only the horizontal displacement.
- **Inertia is no longer reset incorrectly** (1.1.2): "roll zero" and "left the train" use
  separate timeouts.
- **Cornering uses a centrifugal feel** (1.1.2): lateral motion is critically damped with no
  overshoot; lateral gain was increased from 8 to 26.

### YMTR compatibility

- `YmtrAnteFallbackMixin` disables YMTR's ANTE fallback rail-rendering path. That path calls
  `Rail.getPosition` twice per rail per frame and was measured to reduce FPS to about 1/5.

### Experimental memory optimisation (off by default)

With large addon packs, model memory comes mostly from parsing and uploading every model
during resource load. hANTE offers three independent toggles that defer upload until a model
is rendered for the first time:

| Toggle | Effect |
| --- | --- |
| Experimental: lazy-load train models | Load OBJ/BBMODEL only when a train is first rendered |
| Experimental: lazy-load EyeCandy models | Load decorative models only when first rendered |
| Experimental: lazy-load rail models | Parse/upload custom rail models only when first rendered |

All three are **off by default**, matching vanilla behaviour. When enabled there is a one-off
load hitch the first time a model appears; afterwards it behaves normally, and addon content
that never enters view occupies no model memory at all.

> These toggles only affect memory usage. They never unload an already-loaded model, so models
> cannot disappear or turn transparent.

### Bug fixes

| Problem | Fix |
| --- | --- |
| Cross-airport airplane path cannot be created | Restore the runway-takeoff branch in `addPathPart` (see above) |
| Cable car cannot connect at some angles | `RailCalculator.calculate` no longer filters results with `Section.isValid()` — a NaN in any parameter discarded the whole result |

## Version

Current version: **1.1.14**, based on upstream `alpha` at `0506691f`.

### 1.1.14 highlights

- Ported the **Bezier curve rail mode** from ANTE 1.1.1:
  - right-click with MTR's rail connector while aiming at air to toggle between **Vanilla** and **Bezier** path modes (the action bar reports the current mode); right-clicking a block still performs the normal connect/remove action;
  - in Bezier mode, a newly connected rail is a cubic Bezier curve built from both nodes' positions and facing directions, with length and sampling defined by true arc length; the two directions of a bidirectional connection each get the reversed curve;
  - train movement, rail angles, gradients, roll/superelevation offset, scripted trains, rail model placement and the picker tooltip all follow the curve's real arc length and positions; pointing the brush at a Bezier rail shows `BezierCurve` and its length;
  - curves are saved, loaded and synced with the rail data (protocol version 9);
  - **YMTR compatibility**: hANTE does not take over MTR/YMTR's `RailwayData.simulateTrains` rail sync or overwrite `RenderTrains`' private lambda callback, avoiding the ANTE 1.1.1 issue where rail data still exists on YMTR but no rails render at all; YMTR's built-in ANTE fallback path stays disabled by hANTE's existing `YmtrAnteFallbackMixin`;
  - multiplayer still requires the same hANTE version on client and server (protocol version 9); older versions with a different protocol (such as 1.1.13) cannot join a 1.1.14 server;
- Ported ANTE 1.1.1's **Rail Deformation** rendering option (`hANTE client config → Common → Rail Deformation`, enabled by default): with 3D rail models enabled, rail model vertices are bent along the track to reduce seams and pinching on bends; disabling it uses rigid per-segment models. It is more expensive than plain 3D rail rendering and disables instanced rail rendering while enabled; it can be turned off at any time;
- Did not port ANTE 1.1.1's GraalJS migration (hANTE keeps the ANTE 1.1.0 Rhino, so the JS compatibility statement is unchanged), nor the later upstream alpha experiments such as the rail path editor and route-path creator.
- Verified in a real YMTR test instance with an automated in-game check: bidirectional Bezier rails created on the server synced to the client through the rail packet and rendered as deformed 3D rail models when 3D rails were enabled, and as native double lines when 3D rails were disabled; a `Rail.writePacket` / `new Rail(buf)` round trip preserved path mode, length, midpoint, endpoint and validity.
- Fixed **walking/view stutter at extreme coordinates (millions of blocks)**: `CameraMixin` previously converted vanilla's double-precision camera position to a float `Vector3f` and wrote it back even when no roll or inertia offset was active — at 4,000,000 blocks this quantised X/Z to 0.25-block steps. The base camera position now stays a double `Vec3`; only active roll/inertia offsets are added (in double) to it. `Rolling.Rotation`'s car reference position and smoothing, plus `CameraInertia`'s position/velocity sampling, now use doubles so the offsets themselves are not quantised at large coordinates.

### 1.1.13 highlights

- Sway is now controlled independently per vehicle type under a gold, bold **Sway** heading in the **View** tab, with an **Enable Sway (Master Switch)** toggle; turning the master switch off stops all sway and hides every other sway option:
  - train defaults to **60%** (enabled), ferry/boat **50%** (enabled), cable car **70%** (enabled), airplane **10%** (disabled); each type has its own toggle and 0%–200% amplitude slider;
  - **Sway When Passing Rail Nodes** and **Random-Interval Sway** now sit above the vehicle entries as global triggers and are hidden when every vehicle type's sway is off;
  - each vehicle type's and the boarding/alighting amplitude slider is hidden when its toggle is off;
  - boarding/alighting sway now has its own toggle and independent amplitude (default **30%**, enabled): actual board/alight events (`Train.ridingEntities` changes) trigger one short, decaying gentle rock, no longer scaled by the base sway multiplier, and only while that vehicle type's sway is enabled;
- **Rolling** and **Inertia** in the **View** tab use the same gold, bold section headings; the duplicate **Experimental features** heading was removed from the Experimental tab and **Memory optimisation** / **Distance-phenomenon fixes** use the highlighted heading style;
- added a top-level **Debug** tab and moved the **Scripts: Display JS Debug Info** toggle into it;
- removed verbose, redundant comments and leftover commented-out code from first-party sources, keeping only a few short notes for non-obvious constraints.

### 1.1.12 highlights

- Fixed **JS LCD not following train sway** (regression in 1.1.10 / 1.1.11): when 1.1.10 split the
  sway rotation out of the combined car roll for the cable-car fix, the sway rotation sign for
  the car body was inverted. It ended up opposite to hANTE's scripted-train pose, which is used
  for JS LCDs and other script-drawn parts, so the LCD appeared not to sway with the car. The
  sign convention now matches 1.1.9 again, so JS LCDs and other script-drawn parts sway in sync
  with the carriage;
- the **Boarding / Alighting Sway Boost default changed from +50% to +10%** (slider range is still
  0% ~ +200%).

### 1.1.11 highlights

- **Increase Sway While Boarding / Alighting** now reacts to **actual boarding/alighting events**:
  it watches MTR 3's `Train.ridingEntities` (the set of riding player UUIDs). A UUID being added
  (a player boards) or removed (a player alights) triggers the sway boost, which then decays
  smoothly with a ~1.8 s time constant. Merely opening the doors no longer triggers it
  (the door-based check in 1.1.10 was not realistic);
- all other defaults and switches are as in 1.1.10: sway on by default, default 70%, slider up to
  200%; rail-node sway / random-interval sway / boarding sway boost / boost amount (default +50%,
  maximum +200%).

### 1.1.10 highlights

- Train sway is now **enabled by default**, with a default amplitude of **70%** (100% is MTR4's
  default and proved too strong); the amplitude slider now goes up to **200%**;
- sway is split into independent options (all on the **View** page):
  - **Sway When Passing Rail Nodes** (on by default): a stronger sway when crossing a rail node /
    path boundary;
  - **Random-Interval Sway** (on by default): faint random sway while cruising;
  - **Increase Sway While Boarding / Alighting** (on by default) with **Boarding / Alighting
    Sway Boost** (default +50%, maximum +200%): when the doors are open (passengers moving),
    the oscillation is pushed to a visible level and the multiplier is increased by the boost;
- each carriage now has a random phase offset so cars do not rock in lockstep;
- fixed cable car sway: the cabin still swings around its hanger, but the **cable grip no longer
  rotates or translates with the sway** and stays fixed on the cable (previously the grip was
  dragged off the cable).

### 1.1.9 highlights

- Added **MTR4-style train sway** (vehicle oscillation): each carriage gently rocks around its
  longitudinal axis while the train is running — a faint random sway while cruising, a stronger
  sway when crossing rail joints / path boundaries, and a smooth decay after stopping. The
  algorithm is ported from MTR4's `Oscillation` / `VehicleExtension.simulate` (1 s period,
  5 s ramp-up, 2 s decay), adapted to MTR 3's blocks/tick speed unit; airplanes do not sway. **Off by default** — enable it manually in the config screen;
- the **View** page of the config screen now has an **Enable Train Sway** toggle (off by default) and a
  **Train Sway Amplitude** slider (0%–150%; 100% = MTR4 default, 150% = MTR4 maximum). Stored in
  `mtrsteamloco.json` as `enableTrainSway` / `trainSwayMultiplier`;
- sway applies to MTR's built-in train renderer, hANTE's scripted trains and the D51 / DK3 steam
  trains; gangway connections follow the swaying car ends. Camera rolling still uses only rail
  superelevation, so the horizon does not rock at 1 Hz.

### 1.1.8 highlights

- Fixed the incompatibility with **fangsu**: when probing hANTE's eye-candy block entity,
  fangsu looks up `BlockEyeCandy$BlockEntityEyeCandy` in the order `""` -> `fabric.` -> `forge.`
  and reflects `isPlatform()`, catching **only** `NoSuchMethodException`. Because the universal
  jar ships both class sets, Forge hits the Fabric variant first; its method descriptors carry
  Fabric intermediary names, so the reflective resolution throws `NoClassDefFoundError`, which
  escapes and kills fangsu's door-side prediction for the whole session while spamming the log
  every tick. The jar now additionally carries a **plain interface with no Minecraft types**
  (bare package name) that both real classes implement, so the very first probe candidate
  resolves safely: door-side prediction works again and the log spam is gone;
- the fix is applied automatically by the build (right after `mergeJars`) and covers both
  Forge and Fabric.

### 1.1.7 highlights

- Config screen: the **Experimental** page now has two groups, **Memory optimisation** and
  **Distance-phenomenon fixes**, and the `Experimental:` prefix was removed from the entries;
- fixed **shadow jitter** with shaders: the shadow pass uses the light's view matrix, but block
  entities (platform screen doors, hanging panels, signs, gates), rails, rail nodes, trains and
  eye candy still rewrote their translation with camera coordinates, so their shadows twitched
  as the player moved. Those draws now use world coordinates in the shadow pass;
- added a **view-bobbing guard**: when "Fix far-coordinate jitter" and shaders are both active,
  vanilla view bobbing is temporarily disabled (otherwise rails twitch while walking); the
  player's original setting is restored as soon as either condition no longer holds.
- removed a leftover cache from an abandoned feature: every train model used to keep an extra
  copy of its model JSON and a deep copy of its properties, and those entries were never
  reclaimed. The JSON is now only held while lazy loading is pending and released afterwards.

### 1.1.6 highlights

- Added **Experimental: Fix Far-Coordinate Jitter** (on by default). hANTE's own geometry
  (rails, eye candy, scripted trains, node blocks, distance labels) is now baked relative to
  rail chunks and drawn with camera-relative matrices, keeping world coordinates in double
  precision. Fixes rail wobble far from spawn and the rails disappearing beyond roughly
  10 million blocks;
- added **Experimental: Enable MTR Distance-Fix (Mixin)** (off by default). It rewrites the
  world-coordinate translation inside MTR's own rendering, covering trains, platform screen
  doors, hanging panels, signs and route maps. Note: while riding a train the car may be
  misplaced, and hosts that already fixed the distance phenomenon (e.g. YMTR 3.6.4) do not
  need it;
- config screen rework: new **View** page (camera rolling, camera inertia, strength,
  stiffness, damping); all experimental options moved into the **Experimental** page and
  renamed with an "Experimental:" prefix, with the JS debug toggle listed first;
- the config screen title is now "hANTE Client Config".

### 1.1.5 highlights

- Added three **experimental model lazy-loading** toggles (train models / EyeCandy models /
  rail models). They are **off by default** and can be enabled in
  `hANTE settings → experimental features`; with many addon packs they save around 1.5 GB;
- the model parse cache now uses weak references so uploaded CPU-side copies can be collected;
- the Fabric ModMenu description now matches Forge.

### 1.1.4 highlights

- Fixed the missing runway-takeoff segment for cross-airport airplane pathfinding;
- ported NeoMTR's built-in NTE enhanced manual driving (HMI, ATP, virtual train, commands and
  tutorial above);
- fixed floating / disabled jump and sneak / ineffective `/kill` / occasional teleport back
  onto a train after exiting virtual driving;
- fixed the station door interlock preventing departure and the base simulation clamping
  speed to 20 km/h;
- updated mod name, authors, homepage, MIT license, and icon for the HZYMTR branch;
- added a Forge + Fabric universal jar (Fabric support is available).

## Compatibility

- Minecraft **1.20.1**
- Forge / Fabric universal jar (requires Fabric API + MTR Fabric)
- MTR **3.2.2** / YMTR **3.X.X**
- Client and server must use the same jar for multiplayer virtual driving

## Building

Requires **JDK 17** (not 21).

```powershell
$env:JAVA_HOME = "<your JDK 17 path>"
$env:GRADLE_USER_HOME = "<your Gradle cache path>"
.\\gradlew.bat build
```

Output:
- Forge: `forge/build/libs/forge-<version>+1.20.1.jar`
- Fabric: `fabric/build/libs/fabric-<version>+1.20.1.jar`
- Universal: `build/MTR-hANTE-<version>+1.20.1-universal.jar`

Releases ship only the universal jar; the loader-specific jars are local build outputs.

Known build traps:

1. Do **not** use `--offline` — the first build needs network access for parchment mappings.
2. Use **JDK 17**. JDK 19+ triggers Loom's LWJGL upgrade flow and can fail with
   `Cannot mutate content repository descriptor 'LoomLocalRemappedMods(...)' after repository has been used`.
3. If `:forge:remapJar` reports
   `Jar ... already contains an access transformer`, run a clean build.

## License and credits

Licensed under the MIT license inherited from upstream; see [LICENSE](LICENSE).

MTR-ANTE (formerly MTRSteamLoco) was created by **Zbx1425** at
[Teacon 2022](https://teacon.cn) and is maintained by **Aphrodite**.
This fork is maintained by **HZYZHZY** and **Ch1hayaAnonQWQ**.

The enhanced manual driving implementation is ported from
[NeoMTR](https://github.com/zbx1425/NeoMTR)'s built-in NTE.

- Upstream repository: https://github.com/aphrodite281/mtr-ante
- Upstream documentation: https://aphrodite281.github.io/mtr-ante/#
- Upstream Modrinth: https://modrinth.com/mod/mtr-ante
- MTR: https://github.com/jonafanho/Minecraft-Transit-Railway
