# 企业微信回调配置

企业微信登录审批是可选功能。默认 `WX_CALLBACK_IND=N`，不启用时系统只使用普通账号密码登录。

## 配置项

在 Settings 页面填写以下值，值只保存在本地数据库，不会写入源码或镜像：

- `WX_CORPID`
- `WX_AGENTID`
- `WX_CORPSECRET`
- `WX_CALLBACK_TOKEN`
- `WX_CALLBACK_AESKEY`

配置项在 API 中默认掩码显示。不要把真实值粘贴到 issue、截图、日志或提交记录中。

## 回调地址

在 O365 应用中配置接收消息的 URL：

```text
https://<your-host>/callback
```

要求：

1. 公网可访问，并使用 HTTPS。
2. 反向代理正确传递 `X-Forwarded-Proto` 和 `Host`。
3. 先在测试环境验证回调签名和 `GET` 校验。
4. 验证通过后再把 `WX_CALLBACK_IND` 改为 `Y`。
5. 如果保存或验证失败，立即改回 `N`，检查 CorpID、AgentID、Secret、Token 和 AESKey。

## 限制

- 登录审批会在认证线程等待最多 60 秒，不适合高并发部署。
- 企业微信不可用时，启用审批会导致管理员无法登录；请保留本地密码登录的应急路径。
- 本项目不负责企业微信应用注册、实名认证或消息模板配置。
