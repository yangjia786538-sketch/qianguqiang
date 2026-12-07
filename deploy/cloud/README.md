# 千古情 Docker 部署

独立 Compose 项目 `qianguqing`，包含管理后台、Java 接口、MySQL 和 Redis。默认仅绑定服务器本机 `127.0.0.1:18080`，不占用 80/443，不公开数据库与 Redis。

在新部署目录执行：

```bash
bash deploy/cloud/bootstrap.sh
cd deploy/cloud
docker compose build api
docker compose build web
docker compose up -d
docker compose ps
curl -I http://127.0.0.1:18080/
```

bootstrap 只支持首次安装；检测到配置或现有卷立即停止，禁止用来重建业务数据。管理员初始随机密码写入本目录 `credentials.txt`，数据库及缓存随机密码写入 `.env`，均不提交 Git。默认示例用户停用、模拟支付开启，业务后台为空；小程序、门票及微信凭据在后台配置。

首次安装时可通过 `QGQ_PUBLIC_BASE_URL=https://admin.example.com` 指定公开图片地址；可通过 `QGQ_INITIAL_ADMIN_PASSWORD` 设置已约定的初始密码（4-16 位），不设置时自动生成。上述变量只影响首次初始化，不修改现有数据库或凭据。

上传图片使用数据库存储，随 MySQL 数据卷保留。`keys` 卷保存游客及微信凭据的加密密钥，备份必须同时包含 MySQL 与 keys。不得只备份订单表或删除密钥卷。

外部访问应通过已有反向代理及可信 HTTPS 域名接入；上线前设置实际支付回调地址、微信合法域名、支付凭据和备份计划，并完成真实微信支付与退款验收。当前模拟支付不代表生产支付已验证。

日志：`docker compose logs --tail=80 api`。更新前备份数据库与 keys，禁止使用 `docker compose down -v`。

## 更新已有部署

使用已审核并推送的完整 Git 提交号执行 `bash deploy/cloud/upgrade.sh <commit>`。
脚本在独立源码目录构建镜像，期间旧服务继续运行；随后暂停接口，备份数据库、图片及加密密钥，再切换接口与管理后台。
原来的环境配置、登录方式、支付模式和 MySQL/Redis 数据卷都会保留。更新失败时自动恢复原应用镜像。
运行状态、构建日志及私有备份存放于服务器 `/root/qianguqing-deploy/update-<commit>/`，不要上传到 Git。
