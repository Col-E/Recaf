# Proposal

## Why

当前 Workspace 树中 JVM 类的右键菜单只提供反编译编辑、汇编器编辑、复制和导出等操作，无法直接使用外部编译好的 `.class` 文件整体替换当前类。用户若在 Recaf 外部重新编译了某个类，只能先删除或手动修改已有类，再通过其他方式导入，流程繁琐且容易破坏原有类条目与工作区历史记录。

## What Changes

- 在 Workspace 树中 JVM 类节点的上下文菜单（Edit 子菜单）新增“替换类文件”入口。
- 点击该入口后弹出文件选择器（默认过滤 `*.class`），允许用户选择一个本地 `.class` 文件。
- 使用现有的 `InfoImporter` 解析所选文件，仅接受有效的 JVM 类文件；解析失败、非类文件或类名与目标类不匹配时弹出错误提示，且不修改工作区。
- 校验通过后，用所选类文件的字节码整体替换当前类所在的 bundle 条目，保留 bundle 的历史记录与“已修改”标记，使工作区树和已打开的类视图按现有机制刷新。
- 仅替换当前选中的类自身，不自动导入或替换其内部类，也不改变其他类。
- 该能力仅面向 JVM 类；Android/DEX 类节点不提供该入口。

## Capabilities

### New Capabilities

- `class-replacement`: 通过类上下文菜单从本地 `.class` 文件整体替换工作区中的 JVM 类，包括入口可见性、文件选择与校验、替换后的工作区状态与错误处理。

### Modified Capabilities

（无）

## Impact

- `recaf-ui`:
  - `BasicClassContextMenuProviderFactory`：在 JVM 类声明节点的菜单中添加替换入口。
  - `Actions`：新增替换类文件动作（文件选择、导入解析、名称校验、写入 bundle、错误提示）。
  - `en_US.lang`、`zh_CN.lang` 等翻译资源：新增菜单项与错误对话框文案。
- 复用现有服务与工具：`InfoImporter`、`FileChooserBuilder`、`ErrorDialogs`、`JvmClassBundle`/`VersionedJvmClassBundle`。
- 不新增依赖，不修改核心工作区模型接口。
