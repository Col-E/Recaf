# Tasks

## 1. 配置与文案

- [x] 1.1 在 `RecentFilesConfig` 中新增 `last-class-import-path` 配置值及 `getLastClassImportDirectory()` 访问器（默认 `user.dir`），运行 `./gradlew :recaf-ui:compileJava` 验证编译通过
- [x] 1.2 在 `en_US.lang` 与 `zh_CN.lang` 中添加 `menu.edit.replace-class`、`dialog.error.replaceclass.title/header/content` 及类名不匹配提示文案，并用检索命令确认两个语言文件均包含全部新键

## 2. 替换动作与校验逻辑

- [x] 2.1 在 `Actions` 中注入 `InfoImporter` 与 `RecentFilesConfig`，实现 `replaceClass(Workspace, WorkspaceResource, JvmClassBundle, JvmClassInfo)`，涵盖 `.class` 文件选择器、`InfoImporter.readInfo` 解析、错误对话框与 `bundle.put` 替换，验证编译通过
- [x] 2.2 将解析结果类型校验与内部类名一致性校验提取为包级静态辅助方法并在 `Actions` 中接入，新增单元测试覆盖有效类、非类解析结果、类名不匹配三类场景并运行 `./gradlew :recaf-ui:test --tests "*ReplaceClass*"` 通过
- [x] 2.3 验证替换成功后的 bundle 行为：目标类条目内容更新且进入修改历史，同名内部类及其他类条目不变，版本化 bundle 条目保留版本标记，通过针对 `JvmClassBundle`/`VersionedJvmClassBundle` 的单元测试或现有测试断言确认

## 3. 菜单入口与集成验证

- [x] 3.1 在 `BasicClassContextMenuProviderFactory.populateJvmMenu` 的声明节点 Edit 子菜单中添加“替换类文件”菜单项并绑定 `actions::replaceClass`，验证引用节点、Android 类节点及其他菜单分支不出现该入口
- [ ] 3.2 运行 `./gradlew :recaf-ui:test` 确认现有测试和新增测试全部通过，并手动验证选择有效类文件可替换、取消选择与选择无效/类名不匹配文件时工作区保持不变且出现对应提示
