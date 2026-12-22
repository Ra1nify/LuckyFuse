# AGENTS

LuckyFuse：LSPosed / libXposed 模块。一个 APK 同时是 UI 与注入代码。按 scope 划分宿主，`<host>` 与 `xposed/hooks/<host>` 目录同名（取值集合见 `app/build.gradle.kts` 的 `SCOPE_KEYS`）。

## 0. 项目地图

- `app/src/main/java/io/github/ra1nify/luckyfuse/xposed/hooks/<host>/`：宿主侧 hook、符号解析、注入逻辑。
- `.../xposed/hooks/loader/`：共享 loader（`SpecLoader`、`SpecRegistry`、`SpecPackages`、`HookConfig`、`HookLoader`）。
- `.../xposed/symbol/`：符号解析基建（`DexKitSession`、`SymbolCache`、`SymbolDescriptors`、`HookPointReport`）。
- `.../xposed/LuckyFuseModule.kt`：模块入口。
- `app/src/main/java/io/github/ra1nify/luckyfuse/{ui,viewmodel,data}/`：应用侧（Compose、配置、偏好）。
- `app/src/main/res/values*/strings.xml`：UI 文案（7 个 locale）。
- `app/build.gradle.kts`：scope 门控与 import 图检查。
- `dev/`：本地笔记，已被 `.gitignore` 忽略。

## 1. 原则（正向优先）

- **先取证再改**：先读代码与宿主反编译，确认调用链、参数、返回值，再动代码。
- **多版本**：解析规则从反编译提炼稳定结构（签名、字段类型、接口、关键字符串），适配多个版本。
- **Fail closed**：解析失败、候选不唯一、条件不满足 → 跳过该 hook 点并输出可定位原因，其他 hook 点继续生效。
- **最小变更**：只改完成任务必需的文件与行，沿用现有风格与命名。
- **复用优先**：先找模块内既有设施（`DexKitSession`、`SymbolCache`、`SymbolDescriptors`、`HookPointReport`、`SpecLoader` 生命周期）与成熟开源实现。
- **功能独立**：每个 hook 点属于一个 scope，单点失败不影响其他 hook 点。
- **默认轻量**：回调只做轻量判断；解析、反射、IO、日志放在安装或扫描阶段。
- **用户构建**：默认只做静态检查；构建、安装、设备操作由用户执行。

## 2. 修改前确认

- 要改的 host 与文件；是否涉及混淆 hook 点、资源 ID、UI 文案、日志、持久化、缓存。
- 符号解析入口与符号数据模型。新增或修改混淆 hook 点时同步：符号数据类、缓存序列化与恢复、`RULE_VERSION`、`HookPoint[...]` 状态、`scanErrors`、配置项与可用状态的一致性、关闭功能时的短路。
- 宿主行为以反编译代码为准；libxposed API 以 `C:\R1p0\libxposed` 源码为准。
- `dev/` 存放历史论证与调研笔记，主文档和代码注释引用它。

## 3. 混淆符号与解析架构

- 混淆类、方法、字段一律走 `xposed/symbol`：`DexKitSession` 扫描 → 结构校验 → 唯一化 → `MethodDescriptor` / `ClassDescriptor` / `FieldDescriptor` → `SymbolCache`（`ruleVersion` + 宿主指纹）→ 恢复时重新校验签名。
- 业务 hook 消费已解析、已校验的符号；解析不到就 fail closed。
- 可以直接写死的范围：Android SDK、Kotlin/Java 标准库、libxposed API、宿主中未混淆且跨版本稳定的公开类/字段、本模块自身的类/资源/配置键。
- 候选用多维特征验证：参数类型、返回值、字段数量与类型、接口/父类、构造器、关键字符串组合、调用关系。
- 每个 hook 点输出可定位状态：`HookPoint[<name>] state=FOUND/MISSING/ERROR/OPTIONAL reason=...`。扫描异常隔离到当前点并记入 `scanErrors`。

## 4. 资源与 UI 文案

- 目标应用资源经资源名解析后缓存，再按解析结果读取。
- 本模块资源使用 `R.xxx`。
- 用户可见文案集中在 `app/src/main/res/values*/strings.xml`，7 个 locale 保持键一致。
- 文案风格见 §9。

## 5. Hook 性能与模块轻量

- 回调只做：读参数、改返回值、简单判断、`chain.proceed()`。扫描、反射、资源查找、IO、日志放在安装或扫描阶段。
- 调试日志默认关闭；开启时限制频率与长度。
- 新增依赖、资源或 native 文件前先说明用途、体积与运行期成本；Android/Kotlin 标准能力能做的就不加依赖。
- 删除功能时同步清理配置键、字符串、缓存字段、依赖与资源。

## 6. 生命周期与开关

- 入口时机由 `SpecLoader` 生命周期决定：`onPackageReady`（宿主初始化前）、`onAppPreStart`（`onCreate` 前）、`onAppStart`（`onCreate` 后）、`onHotReload`。
- 每个 `SpecLoader` 安装自己的 hook，保持幂等（`AtomicBoolean` 等）。
- 用户开关默认 `false`；开关关闭时不装对应 hook。依赖开关的逻辑读取轻量快照（参考 `OShinConfig` 的 1s TTL 快照）。
- 每个功能有独立安装入口与状态输出；同一方法被多处 hook 时确认顺序与互相影响。

## 7. scope 门控与分层

- `local.properties` 的 `luckyfuse.scope.<host>=1|0` 决定打包哪些 host；`<host>` 与 `xposed/hooks/<host>` 目录同名（取值集合见 `SCOPE_KEYS`）。
- 优先级：`-Pluckyfuse.scope.<host>` > `ORG_GRADLE_PROJECT_luckyfuse.scope.<host>` > `local.properties` > 默认 `0`。取值 `1/0/true/false`；未知 key 或非法值告警并忽略。
- 未写出的 host 视为关闭，要保留的 host 全部列出。
- 三重门控：`BuildConfig.SCOPE_*`（`SpecRegistry` 只注册启用的 scope）、keep 规则（只为启用 scope 生成 `-keep`）、动态 `scope.list`（只列启用的 scope）。
- 作用域静态声明：`module.prop` 的 `staticScope=true`。`scope.list` 是推荐作用域而不是注入白名单；模块按进程名/包名自行过滤，必要时 `detach()`。
- 构建期检查 import 图：启用的 scope 依赖未启用 scope 时构建失败。
- 分层：`xposed/hooks/<host>/**` 放 hook、解析、注入；`xposed/hooks/loader/**` 放共享设施；应用侧（`ui`/`viewmodel`/`data`）不 import `xposed.hooks.<host>.*`；共享常量放应用侧能访问的包。
- `dev/` 里的笔记不进版本库。

## 8. 验证与输出

- 默认执行静态检查：diff 检查（逐 hunk 确认只改应改的行）、引用检查（删除或改名的符号）、必要时 XML 校验。构建、安装、设备操作由用户执行；只在用户要求或需要确认编译错误时运行最小范围构建。
- 输出包含：改了哪些文件及目的、是否涉及混淆 hook 点/资源/文案/依赖、执行的检查与结果、未验证的内容与原因。
- 文档、注释、文案类改动输出：变更摘要、验证、未验证。

## 9. 文档、注释与文案风格

- 写功能与结果：哪个入口、什么返回值、哪项失效、默认值、是否需重启。
- 原因、目的、动机、设计取舍、历史版本、实测经过写进 `dev/` 本地笔记。
- 一句说完就一句；表格优先于段落；同一事实只出现一次。
- 写可验证的事实：测试版本、默认值、是否需重启、失败表现。
- 中英文文档使用同一术语与标识符；GUI 文案取必要长度。
