# 装饰物件

(A)NTE 允许通过 ”装饰物件“ 方块在游戏内显示 OBJ 模型。
本篇主要与装饰物件的注册有关，更进一步的，您可以查看[源代码-EyeCandyRegistry.java](https://github.com/aphrodite281/mtr-ante/blob/alpha/common/src/main/java/cn/zbx1425/mtrsteamloco/data/EyeCandyRegistry.java)

![Teapot](img/teapot.jpg)

## 使用

在 hANTE 1.2.0 中，装饰物件有独立的创造模式页签 **“装饰物件 / Decorative Objects”**。页签先显示基础的装饰物件物品，随后为当前已安装的**每一个** EyeCandy 模型各生成一个条目（包含内置、资源包与仅脚本物件）；每个条目携带对应的 `prefabId` 和显示名称，可直接搜索、拿取和放置。条目图标会以**真实三维模型预览**绘制（由模型包围盒自动旋转、缩放并放入物品栏槽位，支持快捷栏、手持与掉落物渲染）。

也可以先拿取基础装饰物件方块，放置后使用刷子右键它设定要展示的模型。内置了一个 “茶壶” 模型供您试用，更多物件模型可通过资源包导入。

此方块不可见。当您手持刷子时，方块所在位置会显示旋转的刷子图标，以便您寻找。如果您的资源包内缺少某模型，它将显示为旋转的屏障方块图标（红色带斜线的 0 字）。

按住 Ctrl 的同时按鼠标中键，即可复制一个保持选定的模型的物品，以便放置多个。不过，考虑到性能影响，不建议您使用得太多。

顺带一提，这个茶壶是在 1975 年由计算机图形学者马丁·纽维尔 (Martin Newell) 于犹他大学 (University of Utah) 工作期间创作的，因此得名 “Utah 茶壶”。



## 制作新物件

您可以通过在 `assets/mtrsteamloco/eyecandies` 文件夹内添加 JSON 文件来导入模型制作物件。其写法大致如下：

```json
{
    "name": "茶壶",
    "model": "mtrsteamloco:eyecandies/teapot.obj"
}
```

在上述例子里，`assets/mtrsteamloco/eyecandies/teapot.json` 文件里有着以上内容，同时 `assets/mtrsteamloco/eyecandies/teapot.obj` 文件是茶壶的 OBJ 模型。

如上是一个 JSON 文件说明一个物件的写法。也可以在一个 JSON 文件内说明多个物件。

```json
{
    "key1": {
        "name": "Name1",
        "model": "mtrsteamloco:eyecandies/model1.obj"
    },
    "key2": {
        "name": "Name2",
        "model": "mtrsteamloco:eyecandies/model2.obj",
        "textureId": "mtrsteamloco:textures/eyecandies/foobar.png",
        "flipV": true,
        "translation": [ 0, 0, 0 ],
        "rotation": [ 0, 0, 0 ],
        "scale": [ 1, 1, 1 ],
        "mirror": [ false, false, false ]
    },
    "key3": {
        "name": "Name3",
        "scriptFiles": ["mtrsteamloco:eyecandies/script.js"]
    },
    "key4": {
        "name": "obj.aph.obj4",
        "scriptFiles": ["mtrsteamloco:eyecandies/script.js"],
        "shape": "0, 0, 0, 16, 8, 16/ 0, 8, 8, 16, 16,16",
        "collisionShape": "0, 0, 0, 16, 8, 16/ 0, 8, 8, 16, 16,16",
        "fixedMatrix": true,
        "isTicketBarrier": true,
        "isEntrance": true,
        "lightLevel": 15
    }
}
```

其中：

- 在一个 JSON 文件内说明多个物件的写法中，`key1`、`key2` 等是内部记录这个模型时所使用的名称，可任意选取，不会显示给玩家，但每个必须不同。在一个 JSON 文件说明一个模型的写法中，会把 JSON 文件的文件名用作这一用途。

### 使用模型
- `key` 是这个模型的内部名称，不可重复，不能为""。

- `name` 是这个模型显示在选择列表里的名称，可以是字符串，也可以是lang文件加中的key。

- `model` 是这个模型所使用的 OBJ 文件的位置。

  需要按照 Minecraft 的 “资源位置” 写法转写，即 `assets/mtrsteamloco/eyecandies/teapot.obj` 需写为 `mtrsteamloco:eyecandies/teapot.obj`。

  设定贴图、渲染批次等的方法与 [OBJ 模型相关适配](objschem.md) 中相同。
  
  您使用的 OBJ 文件应当符合：相对于您放置物件时的朝向，X 轴正方向向右，Y 轴正方向向上，Z 轴正方向向后。每个单位长度为 1m。

以上是必填项。以下是可选项：

- `shape` 是方块的形状，每组六个值分别代表了最小点的坐标和最大点的坐标，每组用/分割，进行 or 运算。 默认为 `0, 0, 0, 16, 16, 16`。
- `collisionShape` 是方块的碰撞形状，同 `shape`。 默认为 `0, 0, 0, 0, 0, 0`。 **超出16 * 16 *16范围的碰撞箱可能不起作用**
- `isTicketBarrier` (Ticket 大写) 是否作为闸机，默认为 false。
- `isEntrance` 是否作为入口，默认为 false。
- `fixedMatrix` (Matrix 大写) 设为 true 后，物件的移动与旋转将会在装饰物件设置中锁定。默认为 false。
- `lightLevel` (Level 大写) 设置光照级别 0 到 15，默认为 0 (不发光)。
  
对于包含 `model` 的物件：
- `textureId` 可用于创建多个同一模型不同贴图的物件。用法与 OBJ 列车模型中相同。
- `flipV` (V大写) 设为 true 将把 OBJ 模型加载改为适配贴图 V 坐标正方向向上的导出方式的模式。
- `translation` 对模型进行平移，后接 X、Y、Z 轴向上的移动距离。
- `rotation` 对模型进行旋转，后接绕 X、Y、Z 轴向上的转动角度。
- `scale` 对模型进行缩放，后接 X、Y、Z 轴向上的缩放比例，1 代表 100%。
- `mirror` 对模型进行翻转，后接三个布尔值，表示是否要对于 YZ、XZ、XY 平面翻转。
- `itemModel`（可选）指定创造模式页签/物品栏三维图标预览所用的**独立原始模型文件**（如 `.obj`，写法同资源位置）。未指定时自动使用该装饰物件自身的 `model`；若不想用主模型作为图标，可另做一个简化/居中好的 OBJ 只用于预览。目前 `.png` 或烘焙模型名的 `itemModel` 尚未支持，会回退为主模型预览。


请注意大括号、中括号、双引号与逗号的使用。同时，所有文件名必须为全英文小写。

### 使用脚本
如 `key3`：

- `name` 是这个模型显示在选择列表里的名称。

- `scriptFiles` 是这个模型所使用的脚本文件的位置；hANTE 中可以与 `model` 同时出现，模型与脚本都会生效。详见 [装饰物件相关](js-eyecandy.md)。

### 注册与资源加载补充（hANTE 1.2.0）

- 顶层 JSON 可以只包含 `scriptFiles` / `scriptTexts` 而没有 `model`，这类脚本物件也会出现在独立页签中（使用基础物品图标）。
- 一个 JSON 中声明多个物件时，非对象字段会被跳过；某个物件的解析出错只记录该条目并继续加载同一文件里的其他物件，不会整个文件丢失。
- 由于页签每个条目是一个带 `BlockEntityTag.prefabId` 的物品堆叠，物品 ID 仍为 `mtrsteamloco:eye_candy`，旧存档/旧命令兼容。页签刷新会读取当前已加载的全部 EyeCandy；资源包重载后条目与预览自动更新。
