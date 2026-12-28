# hANTE

hANTE 是 [Aphrodite's Nemo's Transit Expansion (MTR-ANTE)](https://github.com/aphrodite281/mtr-ante) 的独立分支，面向 **Minecraft 1.20.1、Forge / Fabric、MTR 3（包括 YMTR）**。本分支侧重兼容性、驾驶与相机手感、性能、轨道与线路编辑，以及稳妥移植上游修复。

## 当前版本

**[hANTE 1.2.5 正式版](https://github.com/hzyzhzy/hANTE/releases/tag/1.2.5)** · 2026-12-29 · **协议 11**

- 下载与安装要求见[下载](download.md)。
- 完整版本记录见[更新日志](changelog.md)。
- 功能与操作说明见左侧导航。

> 1.2.4 起协议升至 11。多人游戏客户端与服务端必须使用协议兼容的同一代 hANTE，不能与 1.2.3 或更早版本混用。更新前请备份世界；实验性路线工具请先在测试世界验证。

## 1.2.5 修复

- 附近乘客不再重置本地行走玩家的插值锚点，修复只有附近有人乘车时才出现的车外行走卡顿。
- 停稳列车继续发布乘员位置，并在无视图偏移时使用原生相机相对渲染；修复停车后第三人称看不见自己与其他乘客。
- 路线路径创建器遇到跨 MTR 版本的不兼容路径缓存时记录警告并忽略，不再使 MTR 3.2.2 在物品提示阶段崩溃。
- 轨道连接预览在空气或水面前方未命中实体时，按视线最远 5 方块显示落点。

## 1.2.4 新增

- **轨道连接预览与 Bezier 编辑**：实时预测目标轨道；高级轨道工具支持三分量位移、自由点、旋转、吸附、撤回重做及预设，并可视化拖动 Bezier P1/P2。
- **乘员与摄像**：移植 ANTE DEV-1307 的滚转、位置与第三人称渲染，加入可调 CRH 风格列车蛇行、虚拟车钩与速度／方向曲线。
- **编辑工具**：新增铁轨路径编辑器；路线路径创建器按 MTR34 `DepotPathGen` 真正使用选定走线。
- **兼容与性能**：修复动态贴图释放；改进远坐标精度、方速／电梯／接触网及第三方排队渲染兼容，清理调试路径与无用代码。

## 文档导航

资源包制作者可从[将 OBJ 模型用于列车](trainmodel.md)、[可转动转向架](bogie-rotation.md)、[轨道高度与高级轨道编辑](rail-shaping.md)、[列车蛇行与悬挂](train-hunting.md)及 [JavaScript 支持](js-general.md)开始。Wiki 源文件位于本仓库 `docs/`，由 GitHub Pages 发布。

## 授权与来源

hANTE 保留上游历史与许可证。MTR-ANTE（原名 MTRSteamLoco）由 Zbx1425 创建；上游仓库为 [aphrodite281/mtr-ante](https://github.com/aphrodite281/mtr-ante)。本分支不是准备合并回上游的 PR 分支，也不代表 MTR 官方发行版。
