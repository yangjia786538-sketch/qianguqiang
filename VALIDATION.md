# 验证记录（2026-11-24）

## 购票信息补充验证（北京时间 2026-11-25 00:57）

当前实现仍为手机号后六位或身份证后六位二选一。已询问用户是否改为完整手机号与完整身份证号两项必填，等待明确范围；本节不代表完整实名购票已实现。

| 检查 | 本轮结果 | 边界 |
| --- | --- | --- |
| `focused-java-check.ps1 -JdkPath <本机 JDK17>` | 退出码 0；13/13 通过 | H2 MySQL 模式的真实 JDBC 事务；支付为 Mockito 模拟；不是完整 Maven reactor |
| `node --test verification/frontend-api.test.mjs` | 退出码 0；5/5 通过 | uni API 模拟 |
| `node --test verification/ticket-buy-flow.test.mjs` | 退出码 0；4/4 通过 | 执行 buy.vue 的真实脚本逻辑，模拟 Vue refs、uni 与后端；未渲染 UI |
| `node verify-frontend.cjs` | 退出码 0；7 个组件、TypeScript 语法和页面配置通过 | 不代替完整后台构建 |
| 微信小程序 `uni.js build -p mp-weixin` | 设置 `UNI_INPUT_DIR` 为小程序根目录及 `UNI_OUTPUT_DIR` 为 verification/mp-weixin 后退出码 0 | 未配置真实 AppID，未做真机支付 |

新增数据库用例覆盖：非法取票类型、空尾号、长度不符、全角数字、PHONE 中的 X、ID 中间的 X、完整证件号均被拒绝，且未创建支付或占用库存；合法身份证末位小写 x 归一化为 X；同一幂等键不能改换取票信息；手机号前导零保留；查询区分 PHONE 与 ID。原有跨用户/小程序隔离、20 人抢 5 张库存、支付回滚、重复通知和并发交票用例同时通过。

新增前端用例覆盖：未确认须知不可提交；库存不足和非整数数量不可提交；切换取票方式必须重新填写并确认；身份证小写 x 转大写；前导零保留；网络超时重试复用幂等键，修改信息后更换键。

第一次直接调用 uni 构建时因默认寻找 src/manifest.json 退出 1；按项目根目录布局补齐上述构建环境变量后构建成功。这是调用参数修正，未改写项目目录结构。完整后端打包、生产连接与真机支付不在本轮通过范围内。

| 检查 | 结果 | 实际覆盖与限制 |
| --- | --- | --- |
| 微信小程序生产构建 | 通过 | 使用 uni-app 3.0.0-5020420260813003、Vue 3.4.21、Vite 5.2.8，生成 app.js/app.json、project.config.json 及五个页面的 JS/WXML/WXSS/JSON。AppID 留空，未做微信登录/付款真机验证 |
| Vue 单文件组件 | 7 个通过 | 管理台票务页、App.vue、五个小程序页的脚本、模板与样式编译检查 |
| 前端 API 测试 | 5 项通过 | 多 AppID Token 隔离、并发登录合并、幂等请求参数、401 不自动重发购票、packageValue 支付参数转换、网络错误；使用 uni API 测试替身 |
| 票务 Java 定向源码编译 | 通过 | JDK 17 编译新增业务代码及其实际引用的上游源码，使用缓存中的第三方 JAR。不同于 Maven 完整依赖版本构建 |
| 票务数据库测试 | 10 项通过 | H2 2.3.232 MySQL 模式执行真实增量建表脚本和 JDBC 事务；支付服务为 Mockito 替身，不发生外部交易 |
| 完整 Maven reactor | 未通过环境准备阶段 | 缓存缺少上游 Spring Boot 3.5.16 等 9 项 BOM，网络无法解析 GitHub/依赖下载域名；不是已成功完成整套后端构建 |
| 上游关单实现的两项新增回归测试 | 已编写，未执行 | `PayExpirySafetyTest` 引用完整支付实现，其编译还需要未缓存的 org.apache.fesod.sheet 等依赖；补齐依赖后通过 Maven 执行 |
| 完整 Vue 管理后台构建 / 类型检查 | 未完成 | 已完成票务页组件与 TypeScript 语法编译，尚未安装整套后台锁文件依赖；不等同于整仓 vue-tsc 或 Vite 构建通过 |
| MySQL 8、Redis、真实微信、完整 HTTP 链路 | 未执行 | 无本项目真实配置，不声称联调通过 |

## 十项数据库测试

1. 重复请求只生成一笔订单；金额取数据库票价，幂等键不能改购票参数。
2. 不能读取别人的订单、跨小程序读取订单或购买另一小程序的票。
3. 缺少租户或请求其他租户时拒绝执行。
4. 20 个买家并发争抢 5 张票，仅 5 笔成功；库存不超卖。
5. 创建支付单失败时，业务订单与库存占用同时回滚。
6. 支付成功通知重复处理只结转一次库存；错误支付单号被拒绝。
7. 关单状态不确定时不释放库存；确认关闭后才释放。
8. 未付款不能交票；两个工作人员并发确认同一订单，只成功一次并仅写一条记录。
9. 相同后六位的多笔订单全部返回，留给工作人员进一步核对。
10. 公开商品接口不返回登录凭据引用/支付应用配置；总库存不能调低到占用与已售之下。

证据：`verification/java-tests.log`、`verification/mini-build.log`。本地更详细日志位于 `verification/java/tests.log` 与 `maven-initial.log`。

## 复现

- 有完整 Maven 依赖时：在后端目录运行 `mvn -pl yudao-module-ticket -am test`。
- 定向离线验证：在当前工作目录运行 `focused-java-check.ps1 -JdkPath <JDK17目录>`，需要 `.maven-cache` 中的依赖；`-IncludeUpstreamPayment` 扩大至上游支付实现测试，需要对应额外依赖。
- 前端 API：`node --test verification/frontend-api.test.mjs`。
- SFC 编译：`node verify-frontend.cjs <已安装Vue3和TypeScript的项目/package.json>`。
- 小程序：在小程序源码目录 `npm run build:mp-weixin`。本次输出位于 `verification/mp-weixin`。


## 小程序导航与科技蓝视觉调整（北京时间 2026-11-25）

- 四个一级入口：首页、购票、客服、我的。微信端使用 pages.json 原生 tabBar；H5 预览使用共用 TicketNav，并保持选中态和底部安全区。
- 首页改为深海蓝、冰蓝轨道光效、主购票卡片和统一蓝色图标。未配置封面时显示可用的品牌占位，不再请求不存在的 hero.jpg。
- 个人中心保留微信登录、真实订单数量与状态入口，增加取票夹，连接待取票订单列表。未登录时先登录；未添加模拟订单或虚构会员等级。
- 修正根目录项目的构建脚本，使用 scripts/uni.cjs 设置 UNI_INPUT_DIR；npm 脚本和直接执行脚本均使用该入口。
- 已通过：12 个 Vue 组件编译检查、9 项 API/购票回归检查、微信小程序构建和 H5 构建。编译产物确认四个原生 tab、八个图标以及个人中心页面均存在。
- 浏览器在 390×844 视口检查首页、个人中心、客服和购票页；底部导航可见，使用键盘激活验证页面切换与选中态。浏览器鼠标控制出现超时，因此不能把键盘验证描述为真机触摸验证。
- 预览未配置 VITE_QGQ_PREVIEW_APPID，商品和客服请求显示配置提示；真实微信登录、订单数量和支付仍须配置实际 AppID 后真机验证。本次未上传、发布小程序。
# 底部导航与个人中心调整（2026-11-25）

- 四个一级入口：首页、购票、客服、我的。微信端使用 `pages.json` 原生 tabBar，H5 使用 TicketNav，避免重复导航。
- 首页和个人中心采用深蓝导航栏、冰蓝光效、统一线性图标；个人中心包含登录、四种订单状态、取票夹、购票说明与客服入口。
- 取票夹区分未登录、加载中、加载失败、无待取票和有待取票状态。订单汇总失败时清空旧计数，避免把过期计数展示为当前状态。
- `node verify-frontend.cjs`：12 个 Vue 组件及配置检查通过。
- `node --test verification/frontend-api.test.mjs verification/ticket-buy-flow.test.mjs`：9 项回归通过。
- 微信小程序构建通过，产物位于 `verification/mp-weixin`；检查 app.json 的四个 tab、8 个页面、导航图标及 mine.wxml 均存在。
- 在 390 × 844 手机尺寸 H5 预览中逐个验证四个入口切换，并检查个人中心布局。预览未配置 AppID，未验证真实登录、订单汇总和微信真机显示；本次未部署线上或提交审核。

# 本地启动修复（2026-11-25）

- 后端在独立目录 `local-run/backend-runtime` 完成 Maven 离线构建，日志 `local-run/startup-runtime-build.log` 记录 BUILD SUCCESS。启动包约 210 MB，包含 273 个 Spring Boot 依赖 JAR。
- `yudao-server/pom.xml` 支持 `qgq.server.buildDir`，启动脚本已使用独立目录并检查包内 BOOT-INF 依赖，避免再次将被使用的原路径 JAR 覆盖为普通 JAR。脚本语法检查通过。
- 实际尝试启动新包后，MySQL 连接被当前执行环境以 `java.net.SocketException: Permission denied: connect` 拒绝，启动退出；Docker 命名管道访问也被拒绝。不能认定后端已启动。
- 当前受限进程列表、端口列表不能完整反映宿主机状态。小程序预览端口曾报告占用，旧后端日志仍收到请求并出现 ClassNotFoundException，因此先前“整台电脑无后端进程”的判断不可靠。
- 本次启动的管理前端进程已停止，避免妨碍用户在正常本机 PowerShell 运行完整启动脚本。可执行：`& 'D:\work\work-2\ruoyi-vue-pro-master-jdk17\script\qgq-local\start-local.ps1' -Restart -SkipInstall -SkipBackendBuild`。该命令需要本机 Docker 正常运行及当前用户具有其访问权限。

# 启动脚本进程记录解析修复（2026-11-25）

- 修复 `start-local.ps1 -Restart` 将 `ConvertFrom-Json` 的数组管道输出包成嵌套数组的问题。先赋值再逐条枚举，并校验 PID 为正整数；继续核对进程命令行，防止 PID 被其他程序重用后误停。
- 同步修复两个 Docker inspect 读取点，先解析结果，再取唯一的容器记录。测试夹具改用真实 Docker inspect 的 JSON 数组格式。
- PowerShell 7.6.9：8 项重启逻辑、6 项支付表初始化、5 项存储隔离模拟通过，共 19 项。没有停止真实进程、访问 Docker 或修改真实数据库。
- Windows PowerShell 的 `-File` 测试调用被当前环境以 AuthorizationManager UnauthorizedAccess 拒绝，未降低执行策略，不能声称该环境下完整测试已通过。用户可在截图中的本机终端重跑原启动命令验证真实启动。

# 统一商户收款界面与自动关联（2026-11-25）

- 小程序资料页删除“关联的微信收款配置编号”输入框，改为只读“统一商户收款”说明。微信登录配置折叠区独立命名，明确与收款商户无关。
- 新增 `TicketPaymentBinding`：以小程序 AppID 匹配平台统一商户下启用的 `wx_lite` 配置，已有正确关联优先保留。不匹配、停用或属于其他商户的配置不能用于启用小程序。接入未完成时仍可保存为未启用的草稿。
- API 支付应用编号变为可选项，旧前端传入的生成编号仍兼容；最终关联由服务器决定。编辑已有小程序时不会接受前端随意替换原来正确的关联。下单时的 AppID 与统一商户号核验继续保留。
- Maven 离线测试：14 项原购票测试及 7 项收款关联测试全部通过（`local-run/unified-merchant-tests.log`）。新测试包含两个小程序共用同一商户、不同商户拒绝、停用配置拒绝、重复配置和已有关联保留，以及省略编号的真实 H2 数据保存流程。
- 最终前端 10 项工作台回归、12 个 Vue 组件及配置语法检查、页面和 API 的定向 ESLint 检查通过。管理后台构建通过，产物在 `local-run/admin-unified-merchant-build`。
- 后端独立打包构建通过，新包位于 `local-run/backend-merchant-build/yudao-server.jar`，日志为 `local-run/unified-merchant-backend-build.log`；未覆盖可能正在运行的 `backend-runtime` 启动包。
- 未修改真实商户凭据、未发起真实支付。本次修改尚未加载到现有后端进程；请用启动脚本 `-Restart -SkipInstall` 重新构建后启动，不要使用 `-SkipBackendBuild` 复用旧包。



## 小程序卡片入口与门票上架流程（2026-11-25）

- 管理员默认进入“我的小程序”卡片列表，不再通过顶部全局下拉框选小程序。桌面宽屏每行三张卡片，小屏自动调整。
- 点击卡片进入该小程序的门票管理空间，提供返回列表、小程序设置、门票、客服、订单入口；汇总订单单独从总览进入。
- 添加门票默认不上架，操作者选择上架后按钮明确显示“保存并上架”，请求保留所属小程序编号。
- 返回列表和切换小程序会清空上个小程序的内容、查询条件并使未完成请求失效，防止迟到响应覆盖当前页面。
- 验证：12 个 Vue 组件检查通过，后台菜单与工作台共 18 项测试通过，Vue 后台构建通过。
- 浏览器已检查真实空列表、汇总订单与返回流程；当前数据库没有小程序记录，因此未在真实后台进行卡片点击和保存上架。卡片选择、所属范围和上架参数由隔离测试数据验证，未写入演示小程序或虚构商品。
# 经营后台简化（2026-11-25）

- 彻底移除“微信登录接入”折叠输入区域。添加小程序只填写名称、AppID、选填首页图及启用状态；经营表单不提交登录配置名称和支付应用编号，统一商户收款只读展示。
- 后端 Channel 请求允许省略登录配置名称。新增时按 AppID 自动生成引用；编辑时优先保留数据库中原有引用，防止日常修改名称或图片破坏已完成的微信登录接入。首次实际 AppSecret 仍由部署人员在服务器配置，未自动取得密钥。
- 小程序管理空间增加门票、客服联系方式、启用三个经营准备入口，区分加载失败、尚未上架、联系方式隐藏和待启用状态。保存提示明确区分保存草稿与保存并上架。原有按小程序隔离的导航和查询保留。
- 前端 10 项工作台回归、12 个 Vue 组件与配置语法检查、定向 ESLint 检查通过。后端 14 项购票回归及 8 项关联与配置保存测试通过，共 22 项；新增测试包含 HTTP Bean Validation 允许简单表单、自动生成登录引用、修改资料不重置旧引用。
- 本次前后端产物分别生成到 `local-run/admin-simple-workbench-build` 和 `local-run/backend-simple-workbench-build`，未替换可能正在使用的启动包。未验证真实微信密钥、微信真机登录或真实支付；现有运行进程需要重新构建后重启才能使用新接口。

# 保存失败诊断与旧启动包修复（2026-11-25）

- 从实际后端日志确认：13:50—13:52 的 `/ticket/channel/save` 请求被 `TicketRequests.Channel` 中旧的 `secretEnv` / `payAppKey` 两个 NotBlank 校验拒绝，业务保存方法未执行。失败请求包含有效 AppID 和 HTTPS 图片地址，暂不启用的请求同样被旧规则拒绝。
- 核对启动包：`backend-runtime/yudao-server.jar` 仍为 13:07 的旧包，内嵌 13:01 的票务模块；`backend-simple-workbench-build` 为 13:45 的新包，内嵌模块与当前票务模块 JAR 一致。
- 启动脚本改为比较候选启动包内嵌票务模块和当前已构建模块的 SHA256。选择匹配版本，拒绝仅有不匹配旧包的情况；扩展重启归属核对以涵盖本项目的独立构建目录。`-SkipBackendBuild` 也会使用匹配的新包，而不固定取旧 runtime 包。
- 经营表单增加持久可见的失败原因。票务保存请求单独启用业务错误透传，保留具体提示且不再用笼统弹窗覆盖；正常接口和 401 登录处理保持原行为，500 不暴露内部服务详情。
- 检查通过：8 项安全重启模拟、2 项启动包匹配模拟、1 项本项目实际包只读匹配（选中 `backend-simple-workbench-build`）、11 项工作台回归、5 项错误透传回归、Vue 组件语法与定向 ESLint。未在受限环境停止宿主机进程或写入真实业务记录。
- 当前宿主机仍需运行修正后的启动脚本以换成新后端。替换运行版本前，不能声称用户的真实保存已验证成功。



## 2026-11-25 门票加载失败修复

宿主后台日志确认 ticket/product/list 查询缺失 scheduled 字段；同一时间 support/list 和 order/list 返回成功。旧库未随 CREATE TABLE IF NOT EXISTS 增加字段，前端又将门票和客服合并处理，导致客服同时显示加载失败。

新增 initialize-ticket-schema.ps1，由 start-local.ps1 在应用启动前调用，也可单独运行。脚本限定千古情数据库与容器归属，先验证完整变更计划，再仅创建缺失票务表和补齐允许的新版字段，保留已有业务记录；重复运行不重复修改。前端门票与客服分别加载和显示错误，失败的一项不再禁用另一项。

验证：13 项工作台回归、9 项模拟数据库升级场景、12 个 Vue 组件语法检查、修改页面 ESLint 均通过；管理后台 dev 模式构建通过，产物位于 local-run/admin-schema-fix-build。升级模拟覆盖旧库、重复运行、新库、当前库、缺失基础列、其他项目容器、错误数据库和共用库归属，不代表真实 MySQL 执行结果。真实升级受当前运行环境 Docker 权限限制，需在宿主 PowerShell 运行脚本后刷新后台。


## 模拟支付（2026-11-25）

- 新增后端 qgq.ticket.simulated-payment 开关；默认关闭，本地 qgq-local 配置默认开启，可用 QGQ_SIMULATED_PAYMENT 覆盖。真实微信登录与原有身份鉴权保持不变。
- 模拟模式允许未接入统一商户收款的小程序保存并启用。模拟订单持久化 simulated_payment 标记，不创建微信支付单，不请求微信网关。用户确认模拟支付后由服务端更新订单及库存；重复确认不重复扣库存，超时测试订单释放占用。
- 切换模式不改变历史订单类型；真实订单仍走原支付流程。关闭模拟模式后，模拟订单不能继续模拟付款或作正式取票。测试订单会使用测试库存，上线前需要清理测试数据并核对库存。
- 后台与小程序显示模拟支付/未扣款，用户取消确认不发起付款；前端不自行写入已付款状态。测试付款不代表真实收款，模拟取票不是正式入场凭证。
- 新库脚本含模拟标记；旧库启动时进行只新增列的升级，旧订单默认非模拟，不清空业务数据。
- 已验证：27 项 Java/H2 数据库及绑定测试通过（focused-java-check.ps1）；23 项前端 API、购票与工作台测试通过；12 个 Vue 组件检查通过；完整 Spring Boot 后端、Vue 管理后台及微信小程序构建通过。完整 Maven 上游测试因自动附加代理停滞被停止，使用显式 Java agent 的专项测试完成验证。
- 当前运行服务未切换：原生命令执行环境不能操作宿主机进程，应用授权等待超时。已准备 script/qgq-local/enable-simulated-payment.cmd 与 restart-simulated-payment.ps1，用户在本机运行后重启已确认属于本项目的后端，保留前端与存储服务，并检查服务实际返回模拟模式。没有声称已通过真实微信登录或宿主机订单联调。


## 2026-11-25 本地小程序登录配置

已配置请求中的 AppID，AppSecret 仅以 Windows DPAPI 加密形式保存到忽略目录，不写入前端。启动器会为匹配 AppID 准备租户 1 的本地测试小程序并启用模拟支付，不覆盖其他 AppID；正常和模拟支付重启入口均加载同一本地凭据。

Windows PowerShell 5 下完成 5 项加密读写和 Java 子进程环境恢复检查；11 项模拟表结构/本地渠道检查、9 项进程重启模拟通过；微信小程序编译完成，project.config.json 的 AppID 与目标一致。实际启动已尝试，在停止任何现有服务前因 Docker API permission denied 而退出，因此未声称实际后端、真实数据库关联或微信登录已验证。需由宿主 Windows 账号运行 start-wechat-local.cmd 完成实际启动。


## 2026-11-25 价格日历 MySQL 时间类型修复

真实后台日志在 schedule/list 报 ClassCastException：LocalDateTime cannot be cast to java.sql.Timestamp，调用位置 TicketScheduleService.rows。相同强转也用于购票截止时间、模拟支付、真实支付与订单超时判断。TicketStore 在读取 JDBC 行时将 LocalDateTime 统一为原有 Timestamp 行数据契约，保留日期与时间的墙上时间，不做时区转换，也不更新业务表。

回归在真实 H2 SQL 与事务外包一层 ResultSet，模拟 Connector/J getObject 对 DATETIME 返回 LocalDateTime，覆盖原有 26 项订单/场次测试（含新增后台和公开日历的时间格式断言）及 9 项支付绑定测试，35/35 通过。初次未显式加载 Byte Buddy agent 的测试停在 Mockito 初始化，已终止该测试执行；后续显式加载缓存中的 agent 完成完整验证。测试日志 local-run/calendar-fix-tests.log。构建使用独立目录 local-run/backend-calendar-fix-build，避免改写运行中的 Spring Boot JAR。真实 MySQL HTTP 复验需宿主启动新包后进行。


## 2026-11-25 鸡蛋商城导航

新增父菜单 /egg-mall（鸡蛋商城），子菜单 goods（精选好物）和 orders（销售订单），对应 egg-mall/goods/index、egg-mall/orders/index 两个独立页面。页面明确显示业务暂未启用。本次不启用原模板的 product/trade 后端模块。

后台菜单注册 SQL 使用幂等 INSERT SELECT WHERE NOT EXISTS，不更改角色或用户授权。启动器在既有数据库归属检查通过后注册菜单；add-egg-mall-menu.cmd 可不重启应用单独注册。前端仅保留后端授权返回的新页面，没有注入无授权菜单。菜单过滤 9 项回归、现有表升级与本地渠道 11 项模拟检查通过，新增页面及配置 ESLint 通过。宿主 Docker 访问限制下未执行真实菜单写入；需运行上述 CMD 并重新登录后台。


## 2026-11-25 微信手机号授权登录

范围经用户确认：先补齐微信手机号授权登录，不在本次接通鸡蛋商城交易。新增 App API /ticket/profile、/ticket/phone/bind，必须登录且校验租户、启用的小程序、账号归属和账号状态，之后才交换一次性手机号授权码。WxJava 客户端与 access-token 缓存按 AppID 分开，密钥变化后重建客户端。手机号保存在 ticket_identity 的 mobile/country_code/phone_verified_at；不同小程序使用相同手机号不合并成员、身份或订单。接口仅返回脱敏手机号，控制器关闭请求/响应日志，SDK 异常以通用错误返回且不携带原异常。

前端“我的”增加原生 getPhoneNumber 按钮，区分微信身份登录与手机号授权；拒绝授权不发送请求、不宣称成功。授权交换前确认登录，登录 code 和手机号 code 分开使用，失败可重新授权，保留原有登录。补充隐私说明；授权手机号不替代取票凭证。请求的 401 清理对应 AppID 的 token，登录任务按 AppID 合并。

验证：45 项 Java 回归通过（含 6 项真实 H2 数据归属与绑定检查、3 项 SDK 客户端隔离和错误脱敏模拟），12 项前端 API/页面流程测试通过，11 项表升级/本地渠道模拟检查通过，13 个 Vue 组件语法检查通过。后端完成独立目录打包，启动器确认选择 backend-phone-login-build-20261125-171434/yudao-server.jar；微信小程序编译完成，AppID 保持原配置，原生手机号按钮及事件已生成，编译产物确认不含本地 AppSecret。后端与 SDK 的网络响应在测试中模拟，未用真实微信手机号接口或用户实际手机号验证。日志：local-run/phone-login-backend-build.log、phone-login-tests.log、phone-login-mini-build.log。

需要在宿主运行 start-wechat-local.cmd 后，在开发者工具重新编译或真机测试“我的→手机号授权登录”；启动器先为现有身份表补齐三个新增字段，保留已有身份与订单。本操作环境无法访问宿主 Docker，因此没有声称真实数据库升级或真实微信授权已完成。


## 2026-11-25 本地点击与微信授权入口恢复

开发工具实际打开 verification/mp-weixin，已同步完整微信编译产物。此前个人中心的新 WXML 对应旧 JS（运行时旧作用域 2e1d9596，磁盘新作用域 bdbba85c），产生 object Object、5,6,0 错位内容和失效事件。重开项目及模拟器文件缓存清理未解决；通过右上角扫帚菜单「清除编译缓存」，再点击编译按钮后恢复。未清理登录状态或业务数据库。

已在微信开发者工具实测：首页购票须知、门票预订、选择门票、日期与场次选择可响应；个人中心正常显示「手机号授权登录」及订单分类；隐私说明链接可打开并返回。未提交订单、支付或真实手机号授权，真实微信手机号交换仍待本人授权验证。前端 API 与授权事件回归 12/12 通过；小程序构建成功。

构建入口 scripts/uni.cjs 默认输出 verification/mp-weixin，并保留私有配置，将整包构建的 compileHotReLoad 设为 false。后续若出现旧脚本或模板错位，应清除「编译缓存」后重新编译；「清除文件缓存」并不等同于该操作。


## 2026-11-25 简化手机号授权登录

按用户参考图调整为独立的登录账户页：白色卡片、欢迎语及一个微信手机号授权登录按钮。个人中心仅保留登录入口，去掉两种登录方式和单独的手机号卡片；已绑定用户在个人中心显示脱敏手机号。订单列表登录入口统一进入此页，未登录购票时保留表单并进入登录页，返回后仍由用户确认提交。取消或失败不会跳转或显示成功，成功后返回原页面；订单分类入口可在成功后恢复原分类。

前端 API、手机号授权及购票流程 25/25 回归通过，14 个 Vue 组件语法检查通过；小程序完整构建成功，产物 verification/mp-weixin，登录页面仅有一个原生 getPhoneNumber 按钮。开发者工具清理编译缓存后已实际点击“我的”及“登录千古情”，确认进入新登录页且卡片正常显示。未触发真实手机号授权或提交订单；微信授权后的线上交换仍待本人验证。


## 2026-11-25 精简个人中心

移除用户指定的“我的取票夹”与“下一场心动，等你赴约”卡片，同时清理对应计算属性、无用导入和样式。保留登录入口、订单分类及帮助服务入口。14 个 Vue 组件检查通过，微信小程序构建成功；已核对 verification/mp-weixin/pages/ticket/mine.wxml 中两块内容均不存在，订单与服务区域保留。本轮开发工具在缓存清理后的截图请求返回 helper already has an active request，未完成最终页面截图确认。

## 2026-11-28 多小程序后台简化与古风购票界面

- 后台保留小程序、门票、全部订单三个主要操作入口；订单来源列固定左侧，支持按小程序切换；新增小程序仅展开名称与 AppID，封面和接入说明折叠。
- 首页以米白、朱红、淡金和山水装饰替换科技蓝；门票列表、日期场次表单、订单、个人中心及导航图标同步调整。购票逻辑与现有身份校验保留。
- 13 项后台工作台、5 项价格日历、9 项菜单、25 项 API/购票/手机号授权回归通过；14 个 Vue 组件检查通过，后台 ESLint 与完整构建通过；H5 和微信小程序构建通过。
- 390×844 手机视口检查首页并点击购票导航，页面正常切换。当前预览 AppID 无已启用的渠道，展示配置提示，没有新增演示门票或订单。
- 浏览器无法附加宿主 Chrome，因此未在已登录的真实后台验证保存操作；后台逻辑通过既有隔离回归验证。未进行真实微信授权或付款。

## 2026-11-28 后台微信接入配置

- 新增独立微信接入弹窗及仅配置编辑权限可用的状态、保存接口；只返回已配置状态，不返回密钥或密文。弹窗关闭/保存成功清除输入；未填写不改原配置。
- AES-256-GCM 加密，使用服务器本地权限受限的主密钥；AAD 绑定租户、渠道编号、AppID。微信登录与手机号客户端读取后台保存值，兼容环境变量。
- 41 项 Java 专项测试通过，含 5 项新增加密、轮换、隔离、防篡改、主密钥丢失回归。首次受限沙盒无法设置 Windows 文件 ACL，改在本机执行后通过。16 项后台工作台回归（含3项凭据弹窗回归）、14 个 Vue 组件检查、定向 ESLint、后台与完整后端构建通过。
- 本地启动包切换到 local-run/backend-wechat-config-final-build。未保存真实 AppSecret、未用真实微信授权码验证。

## 2026-11-28 微信登录缺失会员表修复

- 真实 15:21:40 登录日志确认微信 code 交换后，MemberUserMapper 写入时报 member_user 表不存在。现有库没有 member_* 表，ticket_identity 为零条。
- 新增与 MemberUserDO 字段对齐的 qgq-member.sql，手机号允许 NULL 以支持先创建微信身份再绑定手机号；只有 CREATE TABLE IF NOT EXISTS，不包含清表和演示账号。
- initialize-member-schema.ps1 沿用支付表升级的数据库/容器归属检查；start-local 和新容器初始化均纳入会员表检查。
- 当前真实 MySQL 创建成功，连续执行两次成功；事务内插入无手机号用户、确认默认字段，再回滚，最终 member_user 仍为零条。脚本语法检查通过。未复用或伪造微信授权码，实际微信登录需用户再次授权验证。

## 2026-11-28 门票商品多规格后台

新增商品层、规格组合和四步编辑流程：编辑商品 → 设置规格 → 价格库存 → 预览上架。支持最多4个规格项、200个组合；演出场次按 HH:mm 校验。组合以原有 ticket_product 为销售单位，历史订单与原有票档保持兼容；新表 ticket_goods 和 ticket_goods_variant 由启动初始化器增量创建，独立 SQL 为 sql/mysql/qgq-ticket-goods.sql。

- 管理端组件：TicketGoodsManager.vue、TicketGoodsEditor.vue；商品卡片、规格标签、批量价格/库存、草稿、预览、日期差异。
- 商品、组合和排期在一个事务中保存；失败全部回滚。覆盖排期必须明确勾选，且库存不能小于已售与占用之和。移除规格仅停售并保留原销售记录；重新添加可复用原产品 ID。
- 日期差异配置不能添加与该规格不一致的场次，服务端同样校验。
- 本次调整后台上架流程。小程序继续使用兼容的产品、排期和下单接口；小程序前台没有在本次改成商品聚合展示。

验证证据：
- local-run/goods-final-backend.log：完整 Maven reactor package 成功，指定的 TicketGoodsServiceTest 7项、TicketOrderServiceTest 27项、TicketPaymentBindingTest 9项，共43项全部通过。
- verification/ticket-goods.test.mjs：直接运行 node，3项全部通过，覆盖组合生成、已有价格/ID/停售状态保留及数量上限。
- local-run/goods-final-frontend.log：Vite 生产构建成功，产物 local-run/admin-goods-build。
- local-run/backend-goods-build/yudao-server.jar：新版完整后端包。
- local-run/goods-eslint.log：本次页面及API文件 ESLint 通过。
- 全项目 vue-tsc 存在既有其他业务模块错误（如 ElMessageBox 未声明及表单引用可能为空）；新组件没有对应错误。票务 index.vue 已修正可选 channel ID 的类型问题。
- 较早 focused-java-check 执行中的3项旧微信密钥测试失败：Windows 临时目录密钥权限/文件不可用；本次未更改其凭据实现。

尚未生效的本地运行状态：
- 尝试现有 restart-simulated-payment.ps1 两次，均在停止服务之前因无法解密 .local/wechat-login.clixml 退出，原服务未停止。
- 需要在保存该配置的 Windows 用户环境中重启；若配置仍不可解密，应由用户通过现有 configure-wechat-login.cmd 在本机重新保存 AppSecret，再使用重启脚本。不要把 AppSecret 发到聊天中。
- 浏览器工具绑定本地后台失败，错误为 Browser attachment requires a network policy；没有完成浏览器端交互或视觉验收，不能将构建通过视为已完成视觉检查。

### 2026-11-28 15:39 本地新版已启用

用户要求“启动”后，核实当前后端实际已使用后台管理的微信配置；使用 local-run/activate-goods-build.ps1 保留现有启动参数与模拟支付模式，仅替换为 backend-goods-build/yudao-server.jar，后台静态服务切换至 admin-goods-build。脚本验证包、核对进程身份，并包含启动失败恢复旧后端的分支。旧 CLIXML 文件未改动。

启动检查：后台 http://127.0.0.1:5173/tickets 返回200，实际返回内容与新构建 index.html 完全相同；后端 ticket/payment-mode 返回 code=0、simulated=true；processes.json 已更新新PID。前一节“尚未生效”的后端/前端状态已解决。浏览器视觉检查仍受连接工具限制。

## 2026-11-28 参考图布局与菜单调整

按用户确认图将商品编辑从弹窗向导改为工作台内页面：左封面、右侧名称/固定门票类目/规格摘要/价格区间/库存/购票说明。规格页改为横向规格标签表格，价格页提供“规格价格库存/日期差异设置”两个页签；预览页为左商品选择、右上架检查。按钮遵循：编辑规格 → 下一步价格库存 → 确认规格返回商品 → 立即上架进入预览 → 确认上架。表单禁止原生提交，避免按钮或回车刷新页面。

新增或明确五个工作台菜单：小程序管理、门票商品、价格日历、订单管理、客服设置。价格日历通过 TicketCalendarOverview.vue 列出商品规格，支持搜索与直接打开排期编辑。编辑过程中切换菜单先确认未保存修改，取消后保留原页。规格编辑往返保留已有组合价格和ID。

证据：
- verification/ticket-goods-flow.test.mjs：7/7，通过真实组件脚本与Vue响应式状态验证完整上架请求、日期缺失、往返保留、保存失败不丢失、草稿、取消离开和菜单切换；API在流程测试中为mock，不能等同于浏览器端端到端验证。
- verification/ticket-goods.test.mjs：3/3规格组合测试通过。
- yudao-ui-admin-vue3-master/tsconfig.goods-check.json：票务工作台及相关组件的vue-tsc检查通过，日志 local-run/goods-reference-types.log为空。菜单扁平化时保留原对象字段，修复其泛型转换类型错误。
- ESLint通过；Vite生产构建成功，local-run/goods-reference-build.log。
- 本地静态后台由 local-run/activate-admin-reference.ps1 切换至 local-run/admin-goods-reference-build；后端与小程序预览没有重启。HTTP 200，返回HTML与新构建完全一致；后端健康检查code=0、simulated=true。
- 浏览器工具仍报告 Browser attachment requires a network policy，未完成浏览器截图或逐像素视觉验收，不能宣称已证明一比一还原。

## 2026-11-28 单列主导航优化

移除票务工作台内部第二列 business-nav 与预留宽度，在原框架主侧栏显示 TicketNavigation.vue：小程序管理、门票商品、价格日历、订单管理、客服设置。员工账号、图片文件、支付配置等从已有授权路由提取，归入底部系统设置；不添加无权限的系统页面。折叠时显示图标及提示。业务页仍保留小程序选择器。

通过 ticketNavigation.ts 连接主导航与工作台原有切换逻辑，复用未保存提示；离开工作台进入系统页面也检查未保存修改。切换至订单时保留当前小程序，全部订单仍可通过单独操作查看。系统页面可通过主菜单返回指定业务页。

验证：相关页面及 Menu.vue 的 vue-tsc、ESLint 均通过；verification/ticket-goods-flow.test.mjs 7项通过；local-run/single-navigation-build.log 构建成功。通过 activate-admin-single-navigation.ps1 启用新前端，/tickets 返回200且内容与新构建完全一致。当前后端与小程序服务未重启。本次未完成浏览器视觉验收，电脑操作工具的URL识别限制尚未解决。

## 2026-11-28 后台日常操作打磨

前端体验调整：规格配置不再要求先填完整商品资料，实际保存和上架仍校验必填信息；规格值移除再恢复保留已有价格库存；未保存提示改为内容快照对比，撤销回原内容后不会误提示；已上架商品主保存按钮为“保存修改”，保持原上架状态。价格区间仅汇总启用规格；基准库存与实际日期余票明确区分。

已有商品未开启排期更新时禁用价格、库存及停售分钟编辑，提供“设置更新日期”入口与覆盖规则说明，避免只修改基准值却误以为已更新实际排期。批量操作显示应用数量与保存后生效提示。图片与资料错误可返回商品资料修正。

商品列表增加总数/上架数/未上架数、刷新入口；区分空库与无筛选结果，支持清除筛选。加载/错误期间禁用新增，避免误操作。去掉重复页面标题，当前小程序选择器集中显示状态和设置按钮；编辑页明确未保存状态，统一操作区域与键盘焦点样式。

验证：verification/ticket-goods-flow.test.mjs 11项通过；本次涉及页面及导航相关 vue-tsc、ESLint 通过；local-run/admin-polish-build.log 生产构建成功。已通过 activate-admin-polished.ps1 启用，/tickets 返回200且与 admin-polished-build/index.html 完全相同。未更改业务数据或支付模式。浏览器工具连接限制未解除，未完成实际视觉和微信端购买验收。

## 2026-11-28 购票主流程复核

后台已通过浏览器上架“流程验收测试票（不可入园）”，两个场次13:00/17:30，11月29日至30日，价格120/150分，每日期场次库存5。公开catalog及calendar接口返回正常。小程序首页改用onShow刷新，已重新构建，模拟器显示测试票。

购票页面已简化为门票日期场次、取票信息、须知确认和固定支付栏。H5界面已验证选择11月29日13:00后显示合计1.20元和余票5；该步骤未创建订单。H5不能完成微信登录。

本次验证：frontend-api 8项、ticket-phone-login 8项、ticket-buy-flow 9项通过。使用现有verification/java/run.args在独立H2库运行43项后台回归全部通过，日志local-run/purchase-main-flow-tests.log，涵盖模拟支付幂等、库存扣减、并发、订单归属及取票。测试不代表当前小程序实际付款完成。实际登录授权、模拟付款结果及运行库库存变化仍待用户在模拟器完成后核验；自动点击未可靠生效。

## 2026-11-29 手机确认购票页调整

压缩商品摘要，票档以场次和席位两级文字显示；日期按钮统一三列宽度；单一可售场次自动选择但不自动选择日期；增加已选日期场次摘要。底部按钮根据缺少的资料显示操作，并滚动至日期、取票信息或须知区域，尾号校验与手机号/身份证类型一致。须知仍由用户自行勾选。

verification/ticket-buy-flow.test.mjs 共11项通过，包括单场次自动选择及未填资料的定位引导。小程序生产构建通过并更新verification/mp-weixin。未完成本轮微信模拟器购票页视觉复核，未完成实际模拟付款。

## 2026-11-29 参考图选票布局

将buy.vue重做为产品详情/选票页：商品摘要、横向日期与日历入口、场次按钮、两列票种价格卡、底部立即预订。弹出日历含月份切换及日期价格；关联规格日历合并后按所选日期、场次过滤，选票页不收取票信息。新增confirm.vue并注册页面：从选票页传入productId/scheduleId/month，重新读取后台价格和库存后显示确认订单；失效场次要求返回重选，不替换成其他场次。

12项确认订单逻辑测试、2项选票联动测试通过。mp-weixin与H5构建通过。以390x844视口通过浏览器实际验证日期、17:30场次、票种1.50元余票5、日历弹出及11月30日确认订单跳转；截图verification/purchase-ui/reference-selection.png、reference-calendar.png、reference-confirm.png。未执行登录授权或实际模拟付款。本轮最终小程序构建统一使用已有document/support图标。

## 2026-11-29 门票下架入口

TicketGoodsManager列表增加下架确认及检查并上架入口，权限沿用ticket:config:update。复用goods/save，enabled=false、applySchedule=false、overwrite=false，保留规格启用配置和原有排期；取消、渠道切换不提交。3项下架流程逻辑测试、ESLint和后台构建通过，已启用admin-polished-build。

浏览器实际对“流程验收测试票（不可入园）”执行下架，列表上架数1→0，公开catalog可见票档2→0。通过检查并上架预览及确认恢复，列表上架数回到1。截图verification/purchase-ui/admin-unpublished.png及admin-unpublish-action.png。测试票最终恢复上架；未删除订单或覆盖日期库存。

## 2026-11-29 后台一页式上架

TicketGoodsEditor默认简洁模式，在同一页依次展示门票资料、可售日期与场次、票价与每日每场库存；移除基础页重复的规格/价格汇总入口；规格新增使用内联输入。普通编辑底部直接保存待上架/立即上架，已上架商品保存修改保持上架状态。新增商品预填通用席、成人票。高级编辑保留原四步，切换不丢字段；提前停售和特殊日期设置默认收起。已有商品默认不更新排期，主动开启更新并明确勾选覆盖后才变更已有价格库存。列表下架入口保留。

12项ticket-goods-flow测试通过，3项ticket-unpublish测试通过，相关文件ESLint及生产构建通过。已启用admin-polished-build。浏览器工具Transport closed，尝试恢复一次仍失败，本轮未完成真实页面视觉验收，未新增真实商品。构建日志local-run/admin-simple-publish-build.log。

## 2026-11-29 新用户上架引导

简洁编辑增加三项完成提示；隐藏普通席位区域配置；场次使用时间选择器与增加场次，票种用名称输入与增加票种。新增门票按票种统一填写售价、每天每场张数，自动同步所有场次；新增场次继承同票种的价与张数。单独场次或人数/资格等设置不一致时保留逐场表格，避免隐藏差异。移除新规格默认1元，必须主动填写价格。

底部显示中文上架摘要，确认上架弹窗复述实际日期、时间、票价和张数；零张数阻止上架；成功提示明确当前小程序是否开放购买。保留草稿、未保存离开保护、原始高级编辑、日期覆盖选择及列表下架功能。

14项商品编辑逻辑、3项下架逻辑通过，相关ESLint和生产构建通过。浏览器工具仍返回Transport closed，本轮未完成实际视觉复核，未新建业务门票。

## 2026-11-29 门票管理日常操作整理

简洁模式对新增和已有同价规格均按票种统一填写价格/张数。已有门票默认只改资料，价格输入禁用；通过我要改价格或张数明确开启指定日期更新并默认覆盖选定日期，其他日期保持不动。只改资料的摘要不再误显示基准价格为实际日期售价。不同场次存在差价或人数等差异时仍使用逐场编辑。

门票列表去掉重复预览按钮，保留编辑、改价/改张数及上下架；卡片直接显示演出时间、票种数量，统一操作按钮宽度和间距。编辑表格、分区、边框及留白整理。

15项商品编辑测试及3项下架测试通过，相关ESLint和生产构建通过。已启用admin-polished-build；未新增或变更门票业务数据。构建日志local-run/admin-comfortable-build.log。本轮未进行实际浏览器视觉验收。

## 2026-11-29 区域设置价格

移除编辑页批量设置价格、批量设置库存入口及勾选组合列。价格改为区域卡片，每个区域内按票类独立填写售价，使用非场次维度分组，同区域同票类价格同步所有场次；不同区域和票类不受影响。原有场次差价不会静默取首值，显示价格不同并留空待明确统一。库存独立列在各场次库存表，区域改价不变更库存。简洁模式开放座位区域添加。

16项商品编辑测试通过，新增贵宾/尊宾、成人/儿童、两个场次的隔离定价和库存保持验证。相关ESLint及生产构建通过，已启用admin-polished-build。日志local-run/admin-area-pricing-build.log。本轮未改动业务票价数据，未完成实际浏览器视觉验收。

## 2026-11-29 小程序商品列表合并

新增ticket/catalog.js，为有商品ID的票档按goodsId分组；旧格式仅对名称严格含完整规格后缀且封面/说明等一致的排期票档合并，独立旧票档不按同名盲目合并。列表每门票一张卡，汇总场次/区域和最低当前可订价格，入口选可订的真实productId，详情保持原票档与scheduleId购买。

3项商品分组测试、2项日期场次联动测试通过；mp-weixin与H5构建通过。读取当前公开catalog实测8个票档合为1张长恨歌卡片，2个场次、4个区域、150元起。未修改后台价格库存和订单数据。本轮未完成实际浏览器视觉复核。

## 2026-11-29 修复开发者工具旧构建目录

用户截图仍显示8张卡片。核对发现verification/mp-weixin为02:22新版，而local-run/mp-weixin为02:00旧版。更新scripts/uni.cjs，在成功构建已知目录后同步生成文件到另一个已存在项目目录，保留各自project.config.json与project.private.config.json，只关闭整包更新不适用的compileHotReLoad。自定义输出目录不受影响。

重新构建成功，核对两份pages/ticket/tickets.js及ticket/catalog.js的SHA256一致，均已含商品合并逻辑。当前电脑控制工具Transport closed，未实际点击开发者工具编译，未确认当前模拟器最终显示。

## 2026-11-29 小程序旧列表运行排查

本轮读取当前公开catalog再次确认8个原始票档在新版groupCatalogProducts中合为1张长恨歌。两份已导入构建tickets.js均包含groupCatalogProducts，ticket/catalog.js存在且哈希一致。电脑控制工具Transport closed，不能直接读取模拟器画面。

开发者工具官方CLI现已可连接HTTP服务40400。执行cache --clean compile成功（未清storage/auth/session），close verification/mp-weixin成功，再open verification/mp-weixin成功。auto接口仍在准备项目，9420/9421无法连接，因此没有宣称模拟器已显示1款；已询问用户当前实际卡片数量。验证工具miniprogram-automator仅安装于verification/mini-automation。未绕过微信登录或修改支付模式。

## 2026-11-29 产品详情手机布局适配

依据用户模拟器截图，详情页覆盖全局宋体/装饰标题，统一清晰无衬线字重；2至3个日期自动平分横向区域，保留右侧日历入口；压缩未选择场次/票种占位和分区间距。底部工具与主按钮按弹性宽度布局，明确触控尺寸、全面屏底部安全区和360px以下字号。弹出日历限制视口高度。

2项选择流程、3项列表合并测试通过，mp-weixin构建成功并同步verification/mp-weixin与local-run/mp-weixin。未完成模拟器画面视觉复核，未修改购票数据及交易逻辑。

## 2026-11-29 实际模拟器网络故障定位

官方CLI islogin=true、auto成功，自动化连接端口9422可用。SDK实际读取当前页面pages/ticket/home并截图mini-current.png；switchTab进入pages/ticket/tickets后截图mini-after-navigation.png显示网络连接失败。原生wx.request诊断实际返回request:fail url not in domain list。当前verification/mp-weixin/project.private.config.json urlCheck=true，本地http://127.0.0.1:48080被合法域名校验拦截。后台catalog接口本身正常。

已请求用户决定是否仅本地调试关闭域名校验；尚未更改该安全设置。未修改正式域名、支付、登录或订单。等待用户答复后再继续验证列表1款与区域选择。
