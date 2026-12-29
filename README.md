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

- **上游 ANTE 1.1.1 视角滚转（1.2.3）**：`GameRendererMixin` 每帧刷新列车姿态后更新 `Rolling`；`CameraMixin` 旋转相机眼位并把滚转四元数乘入相机旋转；`VehicleRidingClientMixin` 把同一列车 roll 应用于乘员位置、第一人称视点和乘车角色渲染。正向、倒置行驶和较大倾角共用同一套上游变换。
- **仅保留视角滚转开关**：`enableRolling` 控制是否把滚转施加到观看镜头；轨面几何保持原姿态。hANTE 此前自制的平滑滚转、惯性偏移及配置项已移除，旧配置文件中的相关键不会生效但也不影响其他设置。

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

当前处于独立 **`hante-1.19.2`** 适配分支，版本 **1.2.5+1.19.2**，协议 11。1.20.1 主线 1.2.5 正式版基线为上游 `alpha` 的 `0506691f`；本分支构建、实机启动范围与尚缺功能见 [Minecraft 1.19.2 适配说明](docs/minecraft-1.19.2.md)。

### 1.2.5 主要变更

- **多人乘员插值修复**：只有本地乘车玩家被列车传送时才同步其 `xo/yo/zo`，不再因附近其他玩家上下车或乘车而抹掉本地行走玩家的逐帧插值。修复自 1.1.1 引入、在 YMTR 3.6.7.4 与 MTR 3.2.2 均可复现的附近乘车导致车外玩家行走卡顿。
- **跨版本路线缓存防崩溃**：路线路径创建器不再让 MTR 3.2.2 读取较新版本 `PathData` 字节时抛 `VarInt too big`；不兼容缓存记录警告并忽略，需要时用当前版本重建路线。
- **空气／水面连接预览**：没有实体方块命中时按视线最远 5 方块生成预览，与 MTR4 行为一致。
- **停稳列车乘员可见性**：零 tick 停靠帧直接补跑 MTR 的乘员位置发布；停车时无视图偏移，交还原生相机相对渲染避免二次平移，仅移动中使用自定义滚转渲染。修复停车后看不见其他乘客及第三人称看不见自己。

### 1.2.4 主要变更

- **修复动态贴图关闭后不释放**：`GraphicsTexture.close(delay)` 先置关闭标记，延迟任务却又因该标记跳过清理，导致 GL 贴图、native 像素与纹理管理器注册项长期滞留并反复输出 `already closed`。现关闭后只拒绝新上传，延迟清理无条件提交到渲染线程；仅释放仍属于本实例的资源注册，并在纹理管理器重载或名称被复用时仍直接释放自己的 `NativeImage`／GL 贴图。重复关闭、关闭后上传与任务已排队但尚未上传的竞态均有保护。默认关闭仍延迟 10 秒。此问题继承自上游 ANTE 1.1.0，不是 hANTE 1.2.2 新引入的回归。
- **MTR 4.0 同款轨道信息预览**：手持轨道连接器点选第一个节点后，把准星指向另一个节点**或任意普通方块**，即可实时看到预测轨道模型与高亮条。**指向轨道节点时，预览固定在节点所在的方块内并严格沿用该节点朝向**，即使准星落在节点顶部或上表面也不会浮到节点上方；指向普通方块时，落点按实际命中向量下取整，完整方块上表面即上方一格，预览铺在方块表面而不是陷进方块。近不透明材质色衬底叠加更亮的轨排纹样，单向轨另有箭头。连接器切换到贝塞尔模式时，彩色预览条、3D 模型、长度和坡度全部沿真实 Bezier 曲线重新计算。两端上方的小标题大数值信息卡从上到下显示 **Gradient（中点局部坡度）**、**水平长度**、**水平半径**、**XYZ 偏移**；不对称双半径随端点交换，直线省略半径，贝塞尔省略不适用的原圆弧半径。仅显示客户端预测，不提前写入轨道数据。

### 1.2.3 主要变更

- **视角滚转重写为上游 ANTE 1.1.1 原套实现**：恢复每帧列车姿态刷新、`Rolling` 的相机眼位旋转与滚转四元数、`CameraMixin` 相机旋转合成、`VehicleRidingClientMixin` 的乘员位置/第一人称偏移/角色绘制。正反向列车和较大滚转都使用上游同一套 `reversed`、pitch、yaw、roll 变换，修复当前版本在大角度或倒行时车内视角严重偏移。移除自制的平滑滚转、参考轴补偿及 `CameraInertia` 惯性；配置界面不再显示相机惯性选项，旧配置残留键会被忽略，仍保留 `enableRolling`。远坐标精度和 1.2.2 及此前的全部兼容修复保留。本版已由用户实机验证并正式发布。
- **转向架支持 180° 翻转轨道**：原生独立转向架现在按自身轨面位置的 yaw、pitch、roll 对齐，先完整抵消车体的轨面滚转与摇摆；Jacobs 共用转向架也在无局部滚转的连接帧上补上目标 roll。修复倒置行驶时仅首尾外置转向架翻转、其他转向架未跟随的问题。
- **车体滚转由实际转向架驱动（仅转向架旋转开启时）**：车体及骑乘镜头读取该车两套真实转向架位置的轨面 roll 并取平均，支持自定义 `ante:bp`、原生 bogiePosition 与 Jacobs 布局；关闭转向架旋转后沿用原算法。
- **可调轨道高度**：新增与滚转设置同样式的轨道高度编辑器。在 Brush 轨道编辑中开启“应用高度”或在复合轨道创建器中调整；用 `+` 添加节点并横向拖动位置，输入高度（M），支持删除、清空、复制及“调整设置”自定义滑块范围（默认 ±8M）。节点之间余弦平滑过渡，首尾外保持端值；轨道模型与列车路径/转向架同步跟随，支持负高度与上下坡。高度随刷子保存，Rail 网络/存档使用可选扩展字段，旧数据默认无高度偏移。
- **高级轨道移动工具**：Brush 轨道编辑中“转换为直线节点”下方新增“高级轨道移动工具”。进入后右击节点一侧的轨段末端显示三色 XYZ 轴与中心点：左键拖动轴箭头单轴平移，拖动中心点沿视线平面平移；**只移动这一端，另一端固定**，去另一节点重新打开工具才可移动另一端。WASD 移动建模摄像机，中键旋转、Shift+中键平移，Esc 完成返回；紧凑键位提示位于左下角。右下角 X/Y/Z 输入框可输入精确偏移（米），回车应用并提交。`G` 开关自动吸附，`T` 切换目标段端点，右键指定另一轨段；移动过的轨段会被下次打开时优先作为吸附目标。端点偏移使用五次 smootherstep 过渡权重叠加在原 MTR 曲线上，两侧一阶、二阶影响均为零，保留端部切线及曲率，侧向或斜向移动形成平滑弯折而不是拉伸成斜直线。偏移同时作用于轨道几何与列车路径，随存档/网络同步，不改变节点拓扑；拖动仅刷新本段及反向段的烘焙缓存，不会累积旧轨道残影。
- **移动后按实际弧长重铺模型**：拉长轨段时不会把原有枕木／轨排直接拉长，而是测量变形后的真实曲线长度，按模型原始重复间距重新计算件数并增加轨排；缩短时减少件数。弯曲时每件模型沿局部切线旋转并按物理弧长均匀分布，因此直轨延长和斜向／转弯移动都保持原模型比例。
- **连接点、自由点、旋转、贝塞尔控制点与预设**：高级轨道移动工具在轨段两端附近显示青色连接点：唯一点直接切换调整末端，多个轨段重叠时弹窗选择，鼠标悬停选项会用黄色曲线预览对应轨段。菜单“自由点+”添加可拖动的洋红塑形点，起终点保持不动；支持多个自由点及删除。新增 XYZ 旋转环，右下角可精确输入局部 XYZ 位移和 RX/RY/RZ 旋转角度。**“贝塞尔”菜单或 `B`** 可将已有轨段切到可编辑贝塞尔：世界中出现青色控制多边形与立体 P1/P2 手柄，左键拖动即可在保持两端不动的前提下改变整段曲线；默认 1/4 方块吸附，Shift 精调。拖动松手提交并同步正反轨，可撤回／重做，自定义控制点也可随形状预设保存。左上角悬浮菜单提供撤回、重做和预设管理；JSON 预设保存在游戏根目录 `hANTE/presets`，可复制到其他客户端，只要目标轨段原始节点间长度一致即可套用。
- **两套上游 ANTE 实验工具（1.2.4 引入；1.2.5 持续更新）**：
  - **铁轨路径编辑器**独立创造物品直接接入 hANTE 完整编辑器：右键节点选中最近轨道，再右键空气即可进入与高级工具相同的三维编辑界面（原版显示三轴/中心点，按“贝塞尔”或 `B` 后拖 P1/P2，支持吸附、撤回和预设）。MTR34 参考包的同类界面只有模式按钮，所以这里没有照搬空壳。
  - **路线路径创建器**按实验代码接入：右键空气打开界面，依次右键轨道节点收集路线段，可改各段轨道类型、停站时间，再填写名称颜色创建直接路线。组件协议升至 **11**，两端都需更新；实验功能可能产生不合法路线，先备份存档。详见 [上游实验工具移植](upstream-tools.md)。
- **摇晃（hANTE）与摇晃（MTR4）**：设置中新增金色“摇晃（hANTE）”分组，含启用开关、0～200% 可调幅度和默认开启的第一人称相机跟随；原“摇晃”改名“摇晃（MTR4）”，旧式摇摆只让缆车默认开启。hANTE 层按速度与走行距离驱动车体五自由度及转向架高频摆振，不做车钩约束；BBModel、LCD 等脚本物件、门、受电弓、乘车玩家及第一人称相机跟随显示姿态。详见 [列车蛇行与悬挂](train-hunting.md)。
- **自由点沿中线自由选位，旋转只动所选点**：“自由点+”或 `F` 后整段轨道显示与轨道节点同色的黄色实心导引长条，鼠标在导线上移动显示品红候选立方体，左键点击任意位置创建自由点；它只能位于轨道中心线上。旋转时固定别的点：选中轨道末端，则另一端固定、该末端绕另一端旋转；选中自由点，则两端和其他自由点固定、该自由点绕中心线锚点旋转其位移向量。XYZ 三轴加长到2M；中心手柄为节点同色的实心黄色立方体，自由点为同大小品红立方体。每个所选目标有独立的 RX/RY/RZ 数值。

### 1.2.2 主要变更

- **修复开启距离现象修复时电梯轿厢不渲染**：MTR 电梯在车外观察时，方速 Fangsu 1.4.0 会于 `lambda$render$6` 入口取消原版绘制，改用自身回调继续直接 `matrices.translate(x,y,z)`。hANTE 1.2.1 的电梯重定向只覆盖被取消的原版绘制，因此相机平移取消后轿厢落到视野之外，乘坐、开关门等功能仍正常。1.2.2 在 `LiftClient.tickClient` 的 `RenderLift` 回调入口统一建立兼容作用域：车外路径的第一次世界坐标平移按 double 减相机，轿厢内带 `viewOffset` 的相机局部路径保持原样，原版 MTR 路径不重复转换。另将 `TrainRendererBase` 的相机局部位移改写纳入 `precisionFix` 开关，关闭后完全恢复原版。协议版本仍为 10。

### 1.2.1 主要变更

- **修复第三方排队渲染内容在距离现象修复下消失**：SWC 2.0.0 的闸机与导向标识、天津地铁 1.1.3 的标识牌等附属模组在自己的方块实体渲染器里调用 `RenderTrains.scheduleRender`，回调内的第一次世界坐标平移此前没有跟随 hANTE 的相机相对管线转换，导致模型、文字与贴图落到视野外。现在在排队入口统一识别非 MTR 原生回调，执行时将首次 `PoseStack.translate(DDD)` 的世界位置在 double 中减去相机坐标；原有局部变换、动画、MTR 原生渲染器及 MSD 专用兼容不变。关闭 `precisionFix` 时不启用，协议版本仍为 10。

### 1.2.0 主要变更

> 1.1.14 之后的全部改动统一属于 **1.2.0** 正式版：以下精度/风挡/脚本屏幕修复与初始移植内容同为 1.2.0 发布内容。资源包转向架技术参考见 [可转动转向架与资源包配置](docs/bogie-rotation.md)；动手适配追加包请直接看 [详细版指南](docs/bogie-pack-guide-detailed.md) 或 [通俗版指南](docs/bogie-pack-guide-simple.md)。

- **修复乘坐列车时风挡/贯通口消失**：MTR34 的 `JonModelTrainRenderer.drawTexture` 相机相对改写无条件减去了世界相机坐标；但乘坐视角下 MTR 已把连接带顶点转换为相机/车厢局部坐标（`carX - offset`）且 `applyAverageTransform` 的外层相机平移被抵消，再减一次相机坐标会把风挡推到远处。现在 `renderConnection` / `renderBarrier` 会标记当前是否处于乘坐空间：车内保留 MTR 原本的局部顶点，车外才执行相机相对转换。挡板（barrier）同路径一并修复。
- **修复脚本列车 JS 屏幕/脚本绘制部件的微小偏移**：`ScriptedTrainRenderer` 与 `RenderSpace.normalizeView` 改为在原始姿态矩阵上**叠加**相机相对平移（保留乘坐/视角滚转/惯性等已存在于 `rawPose` 中的平移项），不再直接替换平移列；车体与 `ctx.drawCarModel` / `WorldDrawCall` 等脚本绘制现在使用一致的相机相对基数。实测用户存档的 JS 列车 `mtr_custom_train_sh15_pth_no_pantograph`：精度开启时车体矩阵与脚本 `basePose` 平移一致到 `1e-6` 格。
- **兼容方速（Fangsu）MTR Addon（修复启动崩溃）**：Fangsu 1.4.0 的 `RenderTrainsMixin` 也对 MTR 标准轨道的 `IDrawing.drawTexture` 调用做了 `@Redirect`，与 hANTE 1.2.0 的相机相对改写落在同一指令上，同时安装会在加载 MTR 时抛出 `InjectionError: renderRailStandardDrawTextureLambda16A ... (0/1)`。现在 hANTE 的 `RenderTrainsMixin` 优先级提高到 1500；检测到 Fangsu 的 `RailTiltRenderHelper` 时，hANTE 将最终的相机相对顶点（关闭精度时为原顶点）转交给 Fangsu 的 rolled/tilted rail 渲染，因此不丢方速的轨道倾斜效果；未安装 Fangsu 时行为不变。
- **兼容 MSD 1.3.7 Forge（修复接触网/接触线不显示）**：MSD 在 MTR 的 `RenderTrains` 排队回调中提交世界绝对坐标；hANTE 相机相对管线取消根部相机平移后，这些接触线会偏出视野。现在在 MSD 的 `Catenary` / `RigidCatenary` / `TransCatenary` 回调前用 double 减去相机位置，并由 `CatenaryWorkaround` 放行对应的 `shouldNotRender` 距离判断；三个可选 `@Pseudo` Mixin 在未安装 MSD 时不激活，不引入硬依赖。已在 NanbinYMTR 完整模组集的含接触网存档快照中验证软接触线恢复可见。
- **修复 Fabric 端转向架注入的映射错误（启动崩溃）**：`TrainMixin` 的 6 个 `calculateCar` `@ModifyVariable` 原先标记 `remap=false`，Forge/YMTR 名字恰好一致可以通过，但 Fabric 运行时 MTR 使用 intermediary 类型（`class_1937`、`class_243`）和 `scanDoors` 调用描述符，导致 `hante$modifyCarX ... failed injection check (0/1) ... Scanned 0 target(s)` 并使 `mtr.data.Train` 加载失败。现改为 `remap=true`，Fabric refmap 正确生成 `calculateCar` 与 `scanDoors(class_1937;DDDFFDI)Z` 的 intermediary 映射；Forge refmap 仍解析为相同的 Mojmap 方法。已在 Fabric 1.20.1（MTR Fabric 3.6.6.1 + Fangsu Fabric 1.4.0）实机进入世界，并在 Forge YMTR 3.6.7.4 回归通过。
- **修复首尾转向架被端点“钉死”**：原先每个转向架的切向采样被限制在整列车占据的区间 `[railProgress - 车长, railProgress]`，第一节车最前端与最后一节车最后端的转向架正好落在这两个边界（或超出边界的 `ante:bp` 被夹回边界），只能向车内侧取样、位置用两侧采样中点近似，导致外端转向架被固定在列车端部，过弯/道岔时不能像中间转向架一样随自己脚下的轨道偏转。现在改为以**该转向架自己的轨面进度**为中心，在整条可用轨道 `[0, 路径总长]` 内对称取样，位置直接取转向架自身轨面点；只有真正到达路径首尾时才退化为单侧采样。反方向列车同样按反向符号取样。
- **MTR/YMTR 自带列车的独立转向架随轨道平滑转向（且不会脱离车体）**：上游对内置列车只是在刚性车体姿态下固定绘制通用 `MODEL_BOGIE`，所以过急弯/掉头时车体转了、转向架不跟。hANTE 现在对原生独立转向架做两件配合的事：① **车体姿态默认改用与可见原生转向架相同的中心**——通过 `NativeBogieProperties` 读取 `TrainProperties.bogiePosition/isJacobsBogie`，普通车型每车用 `±b`，Jacobs 车型首车用 `[-b,+spacing/2]`、中间车用 `[-spacing/2,+spacing/2]`、尾车用 `[-spacing/2,+b]`（`b` 为原生按像素截断后的转向架偏移）；`TrainMixin` 的弦中点/偏航/俯仰/有效间距都基于这些真实中心，因此转向架枢轴始终连接在车体上并沿轨面运动，不会像纯位移方案那样被拉出车外。② `JonModelTrainRendererMixin` 重定向 `renderCar` 的 4 处 `MODEL_BOGIE.render` 与 `renderConnection` 的 Jacobs 共享转向架绘制，用 `NativeBogiePoseProvider` 给出的该转向架自身轨面切向，绕**原生车体连接枢轴**施加相对偏航/俯仰旋转（不平移脱离车体）；`TrainClientMixin.simulateCar` 记录当前车厢索引供连接处采样。无需车型写 `ante:bp`，显式 `ante:bp` 仍优先；普通车型每车两个独立转向架、Jacobs 车型最外端与全部内部共享转向架均处理。仅驱动原生独立 `MODEL_BOGIE`；烘焙在车体或自定义 JS/OBJ 模型里的转向架仍需拆分后用 `getBogies`。
- **实验性“转向架”开关**：配置 → 实验性最顶部金色粗体“转向架”下有“转向架旋转支持”（`enableBogieRotation`，默认开启）。关闭后原生列车与显式 `ante:bp` 恢复宿主原版姿态，脚本 `getBogies()` 返回空；追加包可提供固定刚性回退。
- **装饰物件独立页签显示真实 3D 模型预览**：移植 MTR34 的 `ItemRendererMixin` 与 `DrawScheduler.drawAlone`；模型按包围盒自动旋转 -30°、缩放并落到物品栏原点（MTR34 同款拟合公式），创造模式页签/物品栏/快捷栏/手中均实际绘制 EyeCandy 几何体而非统一 `eye_candy` 图标。支持 `itemModel` 指定的原始模型文件；未指定时自动使用物件自身模型（延迟加载模型在首次绘制图标时按需加载）。已对当前启用的 7 个装饰物件全部截图验证：茶壶、单轨缓冲挡（带/不带立柱）、缓冲头、柱与单轨桥柱等均显示为对应模型。
- 共享渲染底层增强：`ModelCluster` / `RawModel` / `RawMesh` / `FaceList` / `DrawScheduler` 支持 GUI overlay（高亮/悬停）并保留原有默认 `NO_OVERLAY` 行为。
- **转向架默认值兼容短车/内置小车**：脚本 `getCarPositions()` / `train.getBogies()` 在未写 `ante:bp` token 时，默认转向架位置改用列车**实际 `spacing/2`**（此前用车型名称解析值，遇到实际长度不同的内置小型/自定义短车时默认转向架可能落到车厢外，在终点被夹到车挡）。显式 token 的渲染算法不变；没有显式 token 的列车姿态仍完全走原版算法，不启用 MTR34 的“全车强制转向架姿态”。若看到 MTR 原版小型车转向架位于车挡：MTR34 上游对无 token 列车也强制套用该算法，且短车端点默认就在车挡处；hANTE 保持显式开启策略。若给很短的车写了超出 `±spacing/2` 的 bp 值，请改为落在车体半长内的值。

- **完整移植 MTR34 的距离现象修复**：采用与 MTR34 相同的相机相对渲染契约——`RenderTrains.render` 取消宿主的相机平移，所有仍用世界坐标提交的 MTR 原生绘制在 double 中先减去相机坐标，再转 float 进入管线。覆盖 MTR 列车车体/连接带/乘员、标准轨道（彩色/普通/单向）、信号机、电梯、PSD/APGD 门、吊板线路图、站名、铁路导向牌，以及可选的接触网/山岳线导向牌/俄系电梯门兼容 Mixin；hANTE 自身的轨道、节点、装饰物件、脚本列车、D51/DK3 同步遵循同一坐标契约。旧的实验性 `mixinMtrPrecision` 开关已移除，`修复远坐标抖动`（`precisionFix`，默认开启）现在控制整套管线。
- 修复装饰物件（EyeCandy）基矩阵先在 float 中舍入绝对坐标的问题：以相机为原点用 double 计算 `blockPos - camera + 偏移` 后再构建模型矩阵。
- 修复 D51/DK3、脚本列车车体与连接带、轨道脚本矩阵、轨道节点/距离标签/选择指示线在相机相对管线下的平移；轨道选择指示线也改为 double 减相机后再转 float。
- **移植 MTR34 转向架旋转（bogie rotation）**：在列车基础类型的 `_` 分隔后缀中支持 `ante:bp1=`、`ante:bp2=`，例如 `"base_train_type": "train_9_2_ante:bp1=-3_ante:bp2=3"`。两个转向架分别取轨面上前后切向采样点的位置/偏航/俯仰，车体位置与姿态由两转向架连线决定，`realSpacing` 计入两端悬伸；**没有显式 `ante:bp` 标记的既有列车保持原版姿态算法不变**。脚本可通过 `train.getBogies(carIndex)` 读取相对车体的两个转向架快照。资源包配置方法详见 [可转动转向架与资源包配置](docs/bogie-rotation.md)。
- 修正 MTR34 上游算法的两处边界问题：不对称转向架（如 `bp1=-3, bp2=+5`）的车体中点偏移改为单位化弦长上的距离，不再被弦长错误放大；零弦长时俯仰回退为 0，并对非法/非有限 token 做告警回退。
- **装饰物件独立创造模式页签**：新增 `装饰物件 / Decorative Objects` 页签，始终先放入基础装饰物件物品，再为当前已安装的全部 EyeCandy 各生成一个独立条目（含资源包与脚本物件；带 `prefabId` 与对应显示名称，可直接取用、搜索和放置）。物品 ID 仍为 `mtrsteamloco:eye_candy`，旧存档兼容。
- EyeCandy 注册表改用稳定顺序并更容错：支持顶层仅含 `scriptFiles`/`scriptTexts` 的脚本物件；多物件文件中非对象字段或单个坏条目不致整文件丢失；缺失名称回退为 key。
- 协议版本由 9 升至 **10**：1.2.0 与 1.1.14 及更早版本不可混用（显式转向架会影响服务端门位/乘员姿态）。1.1.14 已单独存档为 git 标签 `v1.1.14`（提交 `d6df535`）及 `out/hante-1.1.14-source-archive.zip`。
- 已在 **YMTR 3.6.7.4** 的 1.20.1 测试实例和 **官方 MTR Forge 3.2.2-hotfix-2** 的隔离测试环境分别验证：两套宿主中列车/轨道（3D 与原生线）与站点导向牌正常渲染，4,000,000 格处平台与茶壶装饰物件位置正确；YMTR 下额外确认原生双线轨道与自定义轨道均可见、现有 4 列列车的转向架姿态可计算且不对称修正后的车体枢轴回退量正确。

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

- **Upstream ANTE 1.1.1 view rolling (1.2.3)**: `GameRendererMixin` refreshes train poses each frame and updates `Rolling`; `CameraMixin` rotates the camera eye arm and composes the roll quaternion into camera rotation; `VehicleRidingClientMixin` applies the same rail roll to rider offsets, the first-person eye position and rendered passengers. Forward, reversed and larger roll angles share the same upstream transforms.
- **One view-roll switch**: `enableRolling` controls whether roll is applied to the viewing camera; rail geometry keeps its pose. hANTE's previous custom roll smoothing, inertia offsets and their config options were removed. Old keys in existing config files are ignored without affecting other settings.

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

Current version: **1.2.5 fix release** (released 2026-12-29), based on upstream `alpha` at `0506691f`.

### 1.2.5 highlights

- **Multiplayer rider interpolation fix**: reset the local player's `xo/yo/zo` anchors only when that local rider is actually moved by the train, never when nearby passengers update; fixes tick-synced walking stutter outside trains present since 1.1.1 on YMTR 3.6.7.4 and MTR 3.2.2.
- **Cross-version route cache crash guard**: the route path creator now rejects incompatible cached `PathData` with a warning instead of crashing MTR 3.2.2 with `VarInt too big`.
- **Air/water rail preview**: when the crosshair ray hits no solid block, preview at the farthest five blocks along the view direction like MTR4.
- **Stationary rider visibility**: publish rider positions on zero-tick stopped frames and use MTR's native null-view-offset renderer while stopped, avoiding a second translation; keep custom rolling only while moving. Fixes invisible passengers and the detached local player model at standstill.

### 1.2.4 highlights

- **Fix dynamic textures never being released after close**: `GraphicsTexture.close(delay)` set the closed flag before scheduling cleanup, then the delayed task skipped actual cleanup because that flag was already true. GL textures, native pixel memory and texture-manager registrations accumulated while `already closed` filled the log. Closing now only rejects new uploads; delayed cleanup is always submitted to the render thread, removes the registration only while it still belongs to this instance, and still directly frees its own `NativeImage`/GL texture after a manager reload or identifier reuse. Repeated close, upload-after-close and already-queued GPU uploads are guarded. Default `close()` still delays 10 seconds. The defect is inherited from upstream ANTE 1.1.0, not a new hANTE 1.2.2 regression.
- **MTR 4 style rail connection preview**: after selecting the first node with a rail connector, aim at another node **or any ordinary block** to see the predicted rail and highlight. **When the crosshair actually targets a rail node, the preview stays in that node's own block cell and inherits the node's facing**, even if the hit is on its top/upper surface; it is never lifted above the node. For an ordinary block, the anchor is the floor of the hit vector, which is the cell above a full block's top face so the ribbon lies on its surface instead of inside it. A nearly opaque material-tinted backing carries a brighter rail/sleeper pattern, with raised one-way arrows when applicable. Switching the connector to Bezier mode rebuilds the coloured ribbon, 3D model, length and gradient along the actual Bezier curve. Cam-facing cards show a small caption above each value, top to bottom: **Gradient** (local mid-curve slope in percent), **Horizontal Length**, **Horizontal Radius/Radii**, **XYZ Offset**. Asymmetric radii swap per endpoint; straight rails omit radius and Bezier mode omits inapplicable circular radii. This is a client-only prediction and never inserts railway data before confirmation.

### 1.2.3 highlights

- **View rolling rewritten to the upstream ANTE 1.1.1 implementation**: restores per-frame train pose refresh, `Rolling`'s camera eye-arm rotation and roll quaternion, the `CameraMixin` camera-rotation composition, and `VehicleRidingClientMixin`'s rider offset, first-person eye offset and ridden-player rendering. Reversed trains and larger roll angles now use the same upstream pitch/yaw/roll and `reversed` transforms, fixing the severe interior view shift of the previous custom implementation. Custom roll smoothing, pivot compensation and `CameraInertia` have been removed, including the camera-inertia config options; obsolete config keys are ignored and `enableRolling` remains. Far-coordinate precision and every compatibility fix through 1.2.2 are retained. This release has been verified in the user's game and is now published.

### 1.2.2 highlights

- **Fix MTR elevator cabins not rendering with the distance-phenomenon fix enabled**: looking at a lift from outside, Fangsu 1.4.0 cancels the original MTR `lambda$render$6` callback and draws the cabin, doors and displays in its own callback, still calling `matrices.translate(x, y, z)` with world coordinates. hANTE 1.2.1 redirected only the original callback that Fangsu replaces, so removing the root camera translation moved the cabin out of view while riding and door functions still worked. Version 1.2.2 wraps the `RenderLift` callback at `LiftClient.tickClient`: the exterior path rebases its first world-space translation by the camera in double precision, the interior path with a `viewOffset` keeps MTR's camera-local transform, and the native MTR redirect is marked handled to avoid a second conversion. The `TrainRendererBase` camera-local rewrites now also honor `precisionFix` and restore stock behavior when it is disabled. Protocol version remains 10.

### 1.2.1 highlights

- **Fix missing third-party queued render content with the distance-phenomenon fix enabled**: addons such as SWC 2.0.0 ticket gates and signage and Tianjin Metro 1.1.3 signs call `RenderTrains.scheduleRender` from their own block-entity renderers. Their first world-space pose translation was not converted for hANTE's camera-relative pipeline, moving models, text and textures out of view. Non-native queued callbacks are now recognized centrally and their first `PoseStack.translate(DDD)` is rebased by subtracting the camera position in double precision. Local transforms, animation, MTR native renderers and the MSD-specific compatibility are unchanged. This is inactive with `precisionFix` off; protocol version remains 10.

### 1.2.0 highlights

> All changes after 1.1.14 belong to the **1.2.0** release: the precision/vestibule/script-screen fixes below and the initial port notes are both part of 1.2.0. See [Rotatable bogies and resource-pack setup](docs/bogie-rotation.md) (Chinese) for pack configuration.

- **Fixed vestibules/gangways disappearing while riding inside a train**: MTR34's camera-relative `JonModelTrainRenderer.drawTexture` rewrite subtracted the world camera position unconditionally. In the riding view MTR has already converted connector vertices to camera/view-local space (`carX - offset`) and the camera translation in `applyAverageTransform` is cancelled, so subtracting it again pushed the interior gangway away. `renderConnection` / `renderBarrier` now flag the riding coordinate space: interior geometry keeps MTR's original local vertices, exterior geometry alone uses the camera shift. Barrier panels use the same path and are fixed too.
- **Fixed tiny offsets of JS LCD screens and script-drawn parts on scripted trains**: `ScriptedTrainRenderer` and `RenderSpace.normalizeView` now compose the camera-relative translation additively on the existing pose instead of replacing the translation column, preserving translations already present in `rawPose` (riding offset, camera-roll pivot, inertia). Body and `ctx.drawCarModel` / `WorldDrawCall` script draws share the same camera-relative basis. In a snapshot of the user's world the JS train `mtr_custom_train_sh15_pth_no_pantograph` showed body and script `basePose` translations matching to `1e-6` blocks with the precision pipeline enabled.
- **Fangsu MTR Addon compatibility (startup crash fix)**: Fangsu 1.4.0's `RenderTrainsMixin` also `@Redirect`s the same `IDrawing.drawTexture` calls in MTR's standard-rail lambdas as hANTE 1.2.0's camera-relative rewrite, causing `InjectionError: renderRailStandardDrawTextureLambda16A ... (0/1)` while MTR loads. hANTE's `RenderTrainsMixin` now runs at priority 1500 and, when Fangsu's `RailTiltRenderHelper` is present, forwards the final camera-relative quad (or legacy quad when precision is off) to Fangsu's public rolled/tilted rail rendering. Fangsu's tilt effect is preserved; behaviour is unchanged when Fangsu is not installed.
- **MSD 1.3.7 Forge compatibility (missing overhead wires fix)**: MSD queues world-absolute catenary vertices inside MTR render callbacks. With hANTE camera-relative rendering cancelling the root camera translation those lines move out of view. The optional compatibility mixins now subtract the camera position in double before MSD Catenary/RigidCatenary/TransCatenary callbacks and allow the corresponding camera-relative distance check via `CatenaryWorkaround`. The `@Pseudo` hooks do nothing when MSD is absent; no hard dependency is added. Verified with the full NanbinYMTR mod set in a catenary-equipped world snapshot.
- **Fabric bogie-injection mapping fix (startup crash)**: the six `calculateCar` `@ModifyVariable` annotations in `TrainMixin` previously used `remap=false`. That happened to work on Forge/YMTR where MTR names are Mojmap-like, but Fabric's runtime MTR uses intermediary types (`class_1937`, `class_243`) and the `scanDoors` call descriptor is intermediary too, producing `hante$modifyCarX ... failed injection check (0/1) ... Scanned 0 target(s)` and failing to load `mtr.data.Train`. They now use `remap=true`; the Fabric refmap maps `calculateCar` and `scanDoors(class_1937;DDDFFDI)Z` correctly while the Forge refmap still resolves to the same Mojmap methods. Verified by launching an actual Fabric 1.20.1 instance (MTR Fabric 3.6.6.1 + Fangsu Fabric 1.4.0) to a world, and by a Forge YMTR 3.6.7.4 regression run.
- **Fixed the outermost bogies being pinned to the train ends**: tangent sampling was previously restricted to the occupied train interval `[railProgress - length, railProgress]`. The leading bogie of the first car and the trailing bogie of the last car lie exactly on those bounds (or were clamped back to them for an overhanging `ante:bp`), so they could only sample inward and their position was approximated by the midpoint of those samples. They appeared fixed at the train ends and did not steer with the rail beneath them through curves/turnouts like the inner bogies. Sampling is now centred on each bogie's own rail progress across the whole available rail path `[0, pathLength]`, the bogie position is its own rail point, and only genuine path start/end falls back to one-sided sampling. Reversed trains use the same mirrored convention.
- **Standalone bogies of built-in MTR/YMTR trains now steer smoothly with the rail while staying attached to the car**: upstream drew generic `MODEL_BOGIE` under MTR rigid original car pose, so on sharp turns the body turned while the bogies kept facing one direction. hANTE now combines two changes: (1) the default body pose for native trains uses the **same centres as the visible native bogies**, read from `TrainProperties.bogiePosition/isJacobsBogie` through `NativeBogieProperties`. Ordinary cars use `±b`; Jacobs cars use `[-b,+spacing/2]` on the first car, `[-spacing/2,+spacing/2]` on middle cars and `[-spacing/2,+b]` on the last car (b is the native pixel-truncated offset). Chord midpoint, yaw, pitch and effective spacing all derive from those real centres, so each pivot remains physically attached to the car and follows the rail; bogies are never moved away from the train. (2) `JonModelTrainRendererMixin` redirects all four `MODEL_BOGIE.render` calls in `renderCar` and the shared Jacobs bogie draw in `renderConnection`, rotating around the **original car/connection-attached pivot** by the relative yaw/pitch to the rail tangent at that bogie, without relocating the pivot. `TrainClientMixin.simulateCar` records the current car index for shared-joint sampling. No `ante:bp` is required for native trains; explicit `ante:bp` still wins. Ordinary trains steer both bogies per car; Jacobs trains steer the two outer plus every shared inner bogie. Only native standalone `MODEL_BOGIE` meshes are affected; bogies baked into the body or custom JS/OBJ models still need splitting and `getBogies`.
- **Experimental bogie switch**: Config → Experimental → gold **Bogies** heading → **Bogie rotation support** (`enableBogieRotation`, enabled by default). Turning it off restores stock native/explicit-`ante:bp` poses and makes script `getBogies()` return an empty list; packs can draw fixed rigid bogies as fallback.
- **Real 3D model previews for decorative-object tab icons**: ported MTR34's `ItemRendererMixin` and `DrawScheduler.drawAlone`. Each model is rotated -30° around Y, scaled and placed on the item-slot origin using MTR34's bounding-box fitting formula; the creative tab, inventory, hotbar and held item now draw actual EyeCandy geometry instead of the shared `eye_candy` icon. An explicit raw `itemModel` file is supported; otherwise the eye-candy's own model is used, including on-demand loading for lazy eye-candy. All seven installed objects were screenshot-verified (teapot, monorail buffer stops with/without mast, buffer head, posts and bridge pillars).
- Shared rendering groundwork: `ModelCluster` / `RawModel` / `RawMesh` / `FaceList` / `DrawScheduler` now accept a GUI overlay (hover highlight) while keeping the old `NO_OVERLAY` default.
- **Short-train default bogie compatibility**: without explicit `ante:bp` tokens, `getCarPositions()` / `train.getBogies()` now derive default bogies from the train's actual `spacing/2` rather than the parsed train-type name, which could put the default bogies outside trains whose real spacing is smaller. Explicit-token pose maths is unchanged. Trains without explicit tokens still use MTR's original pose algorithm unchanged; hANTE does not force MTR34's all-train override. MTR34 upstream does apply bogies to every train, and for very short trains the endpoints naturally coincide with the buffer stop at a terminal. If a very short train has explicit bp values beyond `±spacing/2`, use values inside the car's half-length.

- **Complete port of MTR34's distance-phenomenon fix**: adopts MTR34's camera-relative render contract. `RenderTrains.render` cancels the host camera translation, and every stock MTR draw that still submits world coordinates subtracts the camera in double precision before entering the float pipeline. This covers MTR train bodies/connections/riding players, native rails (coloured/plain/one-way), signals, lifts, PSD/APGD doors, route boards, station names and railway signs, plus optional compatibility mixins for catenary / Yamanote signs / RU metro elevator doors. hANTE's own rails, nodes, eye candy, scripted trains and D51/DK3 follow the same contract. The old experimental `mixinMtrPrecision` switch is removed; `Fix Far-Coordinate Jitter` (`precisionFix`, enabled by default) now controls the complete pipeline.
- Fixed EyeCandy base matrices rounding the absolute world position to float first: `blockPos - camera + offset` is now computed in double before building the transform.
- Fixed translations for D51/DK3, scripted train bodies/connections, rail script matrices, rail nodes/distance labels/selection indicator under the camera-relative contract; the rail selection line now subtracts the camera in double before casting to float.
- **Ported MTR34 bogie rotation**: `ante:bp1=` and `ante:bp2=` suffixes are supported in the underscore-separated train base type, e.g. `"base_train_type": "train_9_2_ante:bp1=-3_ante:bp2=3"`. Each bogie samples the rail tangentially around its position; the car pose is derived from the line joining the two bogies and `realSpacing` includes both overhangs. **Existing trains without explicit `ante:bp` tokens keep the original MTR pose algorithm unchanged.** Scripts can read a per-frame car-relative snapshot of both bogies through `train.getBogies(carIndex)`. See [Rotatable bogies and resource-pack setup](docs/bogie-rotation.md) (Chinese).
- Fixed two edge cases in the upstream MTR34 algorithm: the asymmetric-bogie car centre offset (`bp1=-3, bp2=+5`) now uses a distance along the normalised chord instead of scaling the unnormalised vector; zero-length chords fall back to zero pitch; invalid/non-finite tokens log a warning and fall back safely.
- **Dedicated decorative-object creative tab**: a new `Decorative Objects / 装饰物件` tab always contains the base eye-candy item followed by one entry for every currently installed EyeCandy model (built-in, resource packs and script-only objects), each carrying its `prefabId` and display name so it can be taken, searched and placed directly. The item ID remains `mtrsteamloco:eye_candy`, preserving old saves.
- EyeCandy registry now keeps stable ordering and is more tolerant: top-level script-only objects (`scriptFiles`/`scriptTexts`) are accepted; non-object fields or one bad entry in a multi-object file no longer discard the whole file; a missing name falls back to its key.
- Protocol version raised from 9 to **10**: 1.2.0 cannot be mixed with 1.1.14 or earlier (explicit bogies affect server-side door/passenger poses). 1.1.14 is archived separately as git tag `v1.1.14` (commit `d6df535`) and `out/hante-1.1.14-source-archive.zip`.
- Verified on real 1.20.1 test worlds with both **YMTR 3.6.7.4** and **official MTR Forge 3.2.2-hotfix-2** in isolated directories: trains/rails (3D and native lines) and station signage render correctly, and a platform plus teapot eye candy placed at 4,000,000 blocks appear at the correct location. YMTR was additionally checked with native double-line rails, custom rails, computed bogie poses for all four existing trains and the corrected asymmetric pivot (1.0 block offset for `bp=-3/+5`).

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
