# Minecraft 1.19.2 适配（独立分支）

分支：`hante-1.19.2`。构建产物版本为 `1.2.5+1.19.2`，协议为 **11**。此为独立的 1.19.2 适配分支，不代表 1.20.1 主线或 GitHub Release。

## 构建

```powershell
gradlew --no-daemon -PbuildVersion=1.19.2 :forge:remapJar :fabric:remapJar mergeJars
```

必须先运行 `setupLibrary`（或不要排除它）以取得对应版本的 MTR 映射。1.19.2 的旧 Forge 注册适配由 `buildstubs/legacy/ForgeUtilities-1.19.2.java` 覆盖；不能直接沿用 1.20.1 生成的平台源码。

## 当前适配内容

- 1.2.5 全部公共功能沿用：轨道塑形、Bezier、连接预览、路线/铁轨路径工具、乘员滚转与混音修复、蛇行、精度和动态贴图修复。
- 旧版 Mojang 四元数实现恢复滚转／相机姿态；1.19.2 没有 JOML，因此使用原生 `Matrix4f`／`PoseStack`。
- 编辑器界面使用 `cn.zbx1425.mtrsteamloco.gui.GuiGraphics` 作为 1.19.2 的轻量绘制适配，不进入 1.20 构建。
- 世界空间蛇行姿态（`TrainHunting.applyWorld`）在 1.19.2 暂不启用；车体及脚本本地姿态仍生效。
- 原生转向架独立转向补偿、电缆抓手保持无摆动姿态依赖 JOML，本分支暂不启用；原生 MTR 转向架仍按原方式绘制。
- 虚拟驾驶旧式 HMI（`DriveConsoleOverlay`／`VirtualDriveHmi`）暂仅在 1.20 构建中启用；其核心驱动数据与指令仍保留。
- 铁路机械师编辑器中的彩色实体方块向导在 1.19.2 暂不绘制（旧版没有 `RenderType.debugQuads`）；线条、轴向手柄、菜单、输入框与轨道编辑仍可用。
- 可选 Yamanote 标识兼容只针对早期版本；1.19.2 构建跳过该可选渲染重定向。

## 验证口径

- Forge 1.19.2／Fabric 1.19.2 源码真实重新编译，平台入口使用各自的版本适配；Forgix 合并成功。
- 已安装到 `D:\Minecraft\.minecraft\versions\温州南站MTR\mods`（该实例为 Fabric 1.19.2、MTR Fabric 3.6.7.4 与多款附属模组）。
- 最终包实机启动至标题界面，日志输出 `NTE version: 1.2.5+1.19.2 (int 10205) (protocol 11)`，MTR-ANTE 自定义资源加载完成，无 Mixin／FATAL 错误。
- **尚未完成**多人游戏、进城、乘员、轨道编辑器、连接器预览、路线工具及蛇行视觉的逐项实机回归；以上边界项在 1.19.2 不应宣传为已完全兼容。

## 产物

- `MTR-hANTE-1.2.5+1.19.2-universal.jar`
- 大小：**23,619,148 字节**
- SHA-256：`bb692e4ed39f4d117003ce4664a732eb1c602e4e3a6007268e3b1f2abb4bd500`

未创建 GitHub Release／tag，未改写 1.20.1 主线成品。
