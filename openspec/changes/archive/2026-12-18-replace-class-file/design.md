# Design

## Context

- JVM 类声明节点的菜单由 `BasicClassContextMenuProviderFactory.populateJvmMenu` 构建，`source.isDeclaration()` 分支下的 Edit 子菜单已包含汇编器编辑、增删成员、修改版本、复制和删除等动作；动作统一委托给 `Actions`。
- 现有类导入解析由 `InfoImporter.readInfo(name, ByteSource)` 提供：有效的类字节码返回 `JvmClassInfo`，解析失败时会退化为带 `IllegalClassSuspectProperty` 的 `FileInfo`，因此调用方必须显式检查返回类型。
- bundle 的 `put` 会按条目的 `getName()` 替换内容、递增历史栈、继承持久属性，并通过 `BundleListener` / 工作区修改监听器通知树和编辑器刷新；`BasicVersionedJvmClassBundle` 会自动为写入条目附加版本属性。
- 现有导出路径通过 `PathExportingManager` + `FileChooserBuilder` 实现，错误提示统一使用 `ErrorDialogs.show` 与 `Lang.getBinding`。

## Goals / Non-Goals

**Goals:**

- 在类声明菜单中提供低门槛的整体替换入口。
- 复用现有类解析与 bundle 替换机制，保证校验失败时工作区零副作用。
- 保持与现有动作一致的 UX（文件选择器、错误对话框、i18n）。

**Non-Goals:**

- 不处理 DEX/Android 类。
- 不自动同步所选类文件携带的内部类或外部依赖。
- 不引入“编辑源代码后编译回类”的新流程。
- 不改变导出、保存及自动导出行为。

## Decisions

### 入口放在 Edit 子菜单

在 `BasicClassContextMenuProviderFactory.populateJvmMenu` 的 `source.isDeclaration()` 分支中，通过 `edit.infoItem("menu.edit.replace-class", ...)` 添加菜单项，与汇编器编辑、复制、删除等修改操作归在一组；引用节点与 Android 菜单不加该入口。

备选：放在顶层菜单（如 “Export class” 旁边）。未采用，因为替换属于修改类内容的编辑操作，Edit 子菜单已有完整的类修改动作集合。

### 新增 `Actions.replaceClass` 动作并注入 `InfoImporter`

动作签名与其他类动作保持一致：

`replaceClass(Workspace workspace, WorkspaceResource resource, JvmClassBundle bundle, JvmClassInfo info)`

- 使用 `FileChooserBuilder` 打开文件选择器，扩展名过滤为 `*.class`，初始文件名使用目标类简单名 + `.class`。
- 在 `RecentFilesConfig` 中新增独立的 `last-class-import-path`（`getLastClassImportDirectory()`）记录最近替换目录，避免与导出目录互相污染；首次使用回退到 `user.dir`。
- 读取选中的文件并调用 `InfoImporter.readInfo` 解析。

备选：新建类似 `PathExportingManager` 的 `PathImportingManager` 服务。未采用，当前仅一个动作需要导入解析，直接在 `Actions` 中注入 `InfoImporter` 与 `RecentFilesConfig` 改动最小，也避免过早抽象。

### 校验与错误处理

1. I/O 异常或 `readInfo` 抛出异常：通过 `ErrorDialogs.show` 显示读取/解析失败。
2. 返回类型不是 `JvmClassInfo`（含 `IllegalClassSuspectProperty` 的 `FileInfo` 等）：提示所选文件不是有效 JVM 类文件。
3. `jvmClass.getName()` 与目标 `info.getName()` 不一致：提示类名不匹配，并展示期望类名与实际类名。
所有失败路径均在 `bundle.put` 之前返回，不修改工作区。

### 校验逻辑可单元测试

将“解析结果是否为 `JvmClassInfo`”与“内部类名是否与目标类一致”的判定提取为无 UI 依赖的包级静态辅助方法（返回可展示的错误描述或空结果），便于在 `recaf-ui` 中直接编写单元测试，同时在正式流程中由 `Actions.replaceClass` 统一转换为错误对话框。

### 使用 `bundle.put` 完成替换

校验通过后直接调用 `bundle.put(jvmClass)`：
- `BasicBundle.put` 会按 `jvmClass.getName()` 定位条目，因名称已校验为一致，等价于替换目标类条目。
- 历史栈与脏标记由现有 `BasicBundle` 维护，版本化 bundle 由 `BasicVersionedJvmClassBundle` 监听器自动附加版本属性，无需额外处理。
- 其他类（含目标类的内部类）不被触碰。

备选：调用 `WorkspaceSaveService.commit`。未采用，因为上下文菜单里的其他修改动作（复制、删除、新建类等）也直接操作 bundle，替换动作不应隐式触发“保存后自动导出”。

### 文案与翻译

在 `en_US.lang` 与 `zh_CN.lang` 中新增：
- `menu.edit.replace-class`
- `dialog.error.replaceclass.title/header/content`
- 类名不匹配专用提示文案（使用 `%s` 占位符配合 `Lang.get` 格式化）

其余语言文件缺少键时由资源加载回退机制处理，不强制补齐。

## Risks / Trade-offs

- [所选类文件内部类未同步] → 在错误/提示文案与文档中说明仅替换当前类；用户可按需逐个替换内部类。若所选类引用了不存在的内部类，属于用户输入本身的语义，与普通导入行为一致。
- [大体积类文件在 FX 线程解析可能短暂卡顿] → 与现有导出动作一致，当前类文件通常较小；如后续出现性能问题，可将读取解析移至后台线程并回到 FX 线程更新 UI。
- [InfoImporter 的补丁配置会影响替换后的字节码] → 复用用户现有导入配置是预期行为，保证与工作区导入其他类的行为一致。
- [误替换覆盖手工修改] → bundle 历史栈保留旧版本，仍可通过现有历史/撤销机制追踪；后续如需可在替换前增加确认对话框（不在本次范围内）。
