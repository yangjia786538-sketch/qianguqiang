# 本地服务与数据库隔离

## 本地测试统一入口

日常启动或恢复测试环境，双击本目录 start-test.cmd。它使用已构建并校验完整的新版后端，检查 MySQL/Redis 与票务表，再核对并重启属于本项目的后端、管理后台和小程序预览。当前入口开启模拟支付，既有正式订单仍按原支付流程处理。启动过程直接显示在窗口，完整记录在 local-run/local-test-start.log；只有票务 HTTP 接口正常响应、两个前端端口均就绪后才显示 READY。

安装包和数据库预检在停止进程之前完成。失败时直接显示实际原因，进程记录需全部核对通过才开始停止进程。启动器采用仅本次 PowerShell 进程有效的 RemoteSigned 策略。

重新构建时，每次使用独立的 backend-build-日期-随机编号 目录。完整包检查会拒绝旧 backend-simulated-build 中被覆盖的不完整包。当前可用完整包位于 local-run/backend-configurable-sales-build/yudao-server.jar。

Windows PowerShell 5.1 与 PowerShell 7 的模拟检查不能替代真实本机验收。仍需实际启动后查看本轮 READY 记录，并在浏览器验证列表加载、保存及预览。

两个项目共用已有 MySQL 和 Redis：原项目保留 `changan_dev` / Redis DB 0；千古情使用 `qgq_ticket_dev` 和第一个空闲的非零 Redis DB，通常是 DB 1。Redis DB 1 已有数据时会跳过，实际分配结果由脚本显示。MySQL 账号只授权千古情库；Redis 普通键与 Stream 由逻辑库隔离，Pub/Sub 额外使用 `qgq:` 前缀。

首次切换，在自己的 PowerShell 执行：

```powershell
& 'D:\work\work-2\ruoyi-vue-pro-master-jdk17\script\qgq-local\start-local.ps1' -UseSharedServices -Restart -SkipInstall
```

这次需要重新构建后端，不能使用尚未包含消息频道隔离的旧 JAR。后续启动会自动读取共用配置，可使用 `-Restart -SkipInstall -SkipBackendBuild`。执行策略阻止脚本时，只对当前窗口执行 `Set-ExecutionPolicy -Scope Process -ExecutionPolicy RemoteSigned`。

脚本默认找到宿主机 13306 端口对应的原 MySQL、16379 对应的原 Redis；验证原库存在，并保留原容器的认证方式，不更改原账号和 Redis 密码。初次切换要求专用 `qgq-ticket-local-mysql-1` 容器正在运行，以备份和迁移已有千古情数据。脚本先核对并停止记录中的千古情应用进程，不停止其他项目。

迁移时先保存 SQL 备份，再创建新库并导入，比较所有业务表的精确记录数；新建随机专用账号并仅授权 `qgq_ticket_dev`。Redis 使用空库和归属标记，不使用 FLUSHDB、FLUSHALL，不覆盖已有键。首次迁移不复制 Redis 缓存，需重新登录。MySQL 业务数据、订单、图片地址和配置随数据库保留。

目标库已存在但没有本项目匹配的迁移记录时，脚本拒绝覆盖；导入中断时保留备份及阶段记录，并停止自动切换。不要删除失败记录或手动清库来重试，应先查明原因。

备份、连接配置、归属信息保存在工作区 `local-run/shared-services/`，限制为当前 Windows 用户和 SYSTEM 访问。文件含本地连接凭据，不应提交或发送。脚本不修改原项目目录。只有在千古情三个进程正常监听后才停止自己的专用 MySQL/Redis 容器，不删除旧数据卷。迁移后的新增业务写入只进入共用库，旧卷不再实时同步。

同一 Redis 的不同 DB 隔离键空间，但共用内存、持久化和服务重启；全局管理命令也会影响所有 DB。MySQL 的两个库同样共用服务器资源。

如果原服务端口或数据库名称不同，可先单独运行 `setup-shared-services.ps1 -MySqlPort <端口> -RedisPort <端口> -OriginalDatabase <库名>`。主启动器随后从保存的状态读取端口与库名。需要额外密码时，setup 脚本提供 SecureString 参数，请在本机用 `Read-Host -AsSecureString` 输入，勿在聊天或命令历史填写密码。

专用容器模式保留供开发使用：`-DedicatedServices`。切换回旧专用库前必须核对迁移后新增数据，脚本不会自动反向同步。

地址：管理后台 http://127.0.0.1:5173/ ，购票 H5 http://127.0.0.1:5178/ ，后端 http://127.0.0.1:48080/ 。微信支付仍需要真实 AppID 与商户配置。

验证：PowerShell 5.1 语法检查；`verification/shared-storage.test.ps1` 使用模拟 Docker 响应验证迁移成功、重复运行、目标库冲突、记录数不一致、Redis 占用竞争，不连接真实数据库。真实迁移需要在有 Docker 权限的本机 PowerShell 中执行。
## 门票表字段升级

启动脚本会在启动应用前执行 initialize-ticket-schema.ps1，补齐旧票务库缺少的新版字段与表，保留已有小程序和订单。若运行中的后台报 Unknown column scheduled，无需重启或重建库，可在本机 PowerShell 执行：

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy RemoteSigned -Force
& 'D:\work\work-2\ruoyi-vue-pro-master-jdk17\script\qgq-local\initialize-ticket-schema.ps1'
```

看到 QGQ ticket schema ready 后刷新管理后台。脚本自动读取已保存的共用服务记录；无记录时验证千古情专用 MySQL 容器。验证失败会停止，不应通过删库或清数据来重试。


## 本地模拟支付

目前本地 qgq-local 配置默认开启模拟支付。普通 ticket 配置默认关闭。模拟模式可先启用小程序、上架门票并测试订单/取票，无需微信收款商户配置；微信登录仍需原有真实接入。

在本机双击本目录 enable-simulated-payment.cmd，可只重启已核对属于本项目的本地后端，保留当前前端和数据库服务。脚本会从 local-run/backend-* 中选择包含当前票务模块的完整安装包；本次可配置售票版本位于 local-run/backend-configurable-sales-build/yudao-server.jar。结果记录在 local-run/simulated-payment-restart.log；READY 表示运行中的服务已确认模拟模式。启动器采用仅本次 PowerShell 进程生效的 RemoteSigned 执行策略，并将完整启动输出保存到 local-run/simulated-payment-launch.log。

快捷脚本会先比较安装包内票务模块与当前已构建模块的 SHA256，确认版本一致；核对进程记录，补齐旧数据库字段，并保存上一次启动日志。停服前再次核对进程创建时间、路径和启动命令，避免 PID 被其他进程复用。安装包、进程或数据库预检失败会保留原后端运行，不会显示启用成功。

若提示无法访问 CIM 资源或 Docker 管道权限不足，需要在可以访问本机进程和 Docker 的 PowerShell 中运行。仅生成新版安装包、通过自动化测试或刷新页面，都不会让正在运行的旧服务自动更新。以日志中的 READY 和后台“模拟支付已开启”提示作为切换完成的依据。

脚本回归：`& ./tests/restart-simulated-payment.test.ps1`。13 项检查覆盖旧安装包、重复模块、缺失构建、进程记录不匹配、数据库升级失败、PID 复用和进程消失；测试使用模拟进程和数据库，不会停真实服务。

测试订单固定标记为模拟，不会写入正式支付订单表或请求微信扣款。它仍会占用测试库存；正式上线前应清理测试数据并核对库存。关闭模拟模式不会把测试订单转换为真实订单。

恢复正式支付时，设置 QGQ_SIMULATED_PAYMENT=false，完成微信商户与每个 AppID 的收款接入，然后用正常 start-local.ps1 流程重启，勿再运行强制启用模拟的快捷脚本。

## 可配置上票流程（2026-11-25）

进入小程序后点“添加票档”：填写名称、封面、购票说明，默认按日期和场次售卖。套餐人数、优待条件、区域和附加体验放在折叠的选填区。保存新票档后进入价格日历，设置日期范围、场次、单价和每场总库存，再预览上架。也可选择固定价格门票，沿用原来的总库存售卖方式。

日历支持批量生成、按周几售卖、单场修改、停售和覆盖已有排期。默认跳过已有场次，覆盖需主动勾选。总库存包含已售和付款中暂占，不能调至低于两者之和。每个票档的每场库存独立计算，套餐按套扣减；尚未实现多个套餐共用座位库存池，请独立分配库存。

小程序读取真实排期和价格；已过停售时间或售罄的组合不可下单。后端按排期锁定库存、读取价格，下单保存日期、场次、套餐内容与金额快照，后续改价不影响历史订单。待付款订单最多保留15分钟，且不超过该场次的停售时间。支付确认或超时关闭，只变动对应场次的库存。模拟支付和真实支付订单仍分别处理。

后端验证采用真实 JDBC/H2 数据库及模拟微信支付网关，不代表真实扣款验收。前端回归执行实际组件脚本；完整管理后台、后端和微信小程序分别构建。项目全量 vue-tsc 仍存在其他既有模块类型错误，本轮票务页面与 API 未报告类型错误。运行环境需要切换新版后再验证真实 MySQL/Redis 与页面保存。

## 本地微信登录与启动

双击 start-wechat-local.cmd，复用依赖与匹配的后端包启动本地服务。启用本地微信配置时使用模拟支付；启动器在完成表结构检查后，仅按该 AppID 新建或更新租户 1 的测试小程序，保留其他小程序与已有门票、订单。

本地登录凭据位于后端 .local/wechat-login.clixml，使用 Windows DPAPI 加密，目录已被 git 忽略。须由保存凭据的同一 Windows 账号启动；密钥仅传给 Java 子进程，随后恢复环境变量。前端仅保存公开 AppID，H5 使用 .env.local 的预览 AppID。切换真实支付前需完成商户配置，不能用此测试启动器代替正式部署。

微信开发工具导入 verification/mp-weixin。H5 可预览票档，微信登录仍应在开发工具或真机中验证。

## 门票保存与上架的数据库代理修复（2026-11-25）

真实服务中的 TicketStore 是 Spring 类代理，直接访问 db.jdbc 会读取代理对象上未初始化的字段，导致修改门票、客服、登录建档与订单写入报空指针。统一改为调用 TicketStore.update，并将 JdbcTemplate 字段设为 private，防止再次绕过代理访问字段。

订单服务数据库回归现在使用类代理，验证代理自身字段为空时仍能完成修改门票、上下架、套餐快照、排期下单、支付确认与库存更新。本轮36项后端测试通过；完整后端在独立 backend-repository-proxy-fix-* 目录打包通过。正式确认修复还需本地后端加载该包后重试上架接口。

## 鸡蛋商城菜单

双击 add-egg-mall-menu.cmd，在当前千古情数据库中注册一级菜单“鸡蛋商城”，下设“精选好物”和“销售订单”。不需要重启服务；安装成功后退出后台并重新登录，以更新浏览器缓存的菜单。正常 start-local.ps1 也会自动执行此项注册。SQL 可重复执行，不自动分配角色、不修改现有用户；超级管理员按现有权限规则可见，其他角色仍需授权。

本次只新增导航和独立页面，商品与销售订单业务暂未启用；页面显示明确提示，不调用尚未启用的商城接口。

## 微信手机号授权登录

启动 start-wechat-local.cmd 后，现有身份表会自动补齐手机号相关字段；无需删库。开发者工具对 verification/mp-weixin 点击编译，在“我的”点击“登录千古情”，进入简洁登录页，再点击“微信手机号授权登录”并在微信弹窗确认。授权成功后自动返回；取消或失败留在登录页重试。手机号绑定到当前小程序身份，不自动合并相同手机号的其他账号；取票凭证继续按订单单独填写。

测试保留原有订单及账号状态。授权成功后页面显示脱敏手机号；取消授权不会发起绑定。真实手机号授权依赖对应小程序的微信接口可用性，构建和模拟测试成功不代表微信线上接口已验证。

## 后台配置微信登录（2026-11-28）

小程序管理卡片 → 微信接入 → 填写此 AppID 的 AppSecret → 保存密钥。
接口需要 ticket:config:update 权限，不回显密钥，不记录请求和响应内容；普通经营资料保存不会覆盖密钥。保存只校验格式，是否具备微信登录及手机号接口权限需在微信端实际授权验证。

密钥以 AES-256-GCM 加密保存在 ticket_wechat_credential，绑定租户、小程序编号与 AppID；微信登录和手机号客户端立即读取新配置，无需重启。没有后台配置时兼容已有环境变量引用。

服务器加密主密钥默认位于后端 .local/ticket-secret.key，仅当前运行账号可读；可用 qgq.ticket.secret-key-file 指定路径。迁移或备份必须同时保留该文件和数据库，不能只迁移数据库。多实例须使用同一主密钥。生产后台应通过 HTTPS 访问。

## 微信登录的会员表

本地启动自动检查 qgq-member.sql 中的 member_user 表，用于微信账号建档。旧库缺表可单独运行 initialize-member-schema.ps1 -DockerExe <docker.exe路径>（共用存储需加 -Shared）。脚本不清空已有会员或票务数据。微信身份尚未授权手机号时允许 mobile 为 NULL。
