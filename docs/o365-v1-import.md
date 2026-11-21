# 从 O365 v1 导入

本功能用于把旧版 O365 v1 的**租户/应用凭据**迁移到当前版本。

## 在 v1 导出

在 v1 中进入 **Configuration / 配置**，点击 **Export apps / 导出应用**，得到：

```text
export_app_info.csv
```

v1 的导出文件通常是 GB2312 编码，v2 同时支持 UTF-8、GB18030/GB2312。

CSV 列为：

```text
userid,password,tenantid,appid,secretid,remarks
```

## 在 v2 导入

1. 使用 **ADMIN** 账号登录。
2. 打开 **Tenants** 页面。
3. 点击 **Import v1**。
4. 选择 `export_app_info.csv`，先 **Preview CSV** 检查结果。
5. 点击 **Import N tenants**。该操作需要最近一次密码验证（step-up）。

## 导入规则

- 导入 `userid`、`tenantid`、`appid`、`secretid`、`remarks`。
- 旧版 `password` 列不会导入；当前版本已不再使用该字段。
- `secretid` 会通过当前 envelope encryption 加密后保存，不会在预览或结果中返回。
- 已存在的 `tenantid` 会跳过，不会覆盖现有凭据。
- 同一个文件内重复的 `tenantid` 只处理第一条。
- 如果当前没有任何已选租户，第一条成功导入的租户会被设为当前租户。
- 文件最大 2 MB，最多 5000 条数据行。
- 导入不会调用 Microsoft Graph，也不会验证凭据是否仍然有效。导入后在租户页面执行 **Sync**，再处理失效凭据。

## 不导入的内容

v1 的 `export_app_info.csv` 只包含租户/应用配置，不包含：

- 平台管理员账号
- 全局设置（企业微信、Cloudflare、默认角色等）
- 邀请码
- 历史报表、审计、任务和用户快照

这些数据需要在 v2 中重新配置或通过对应页面重新生成。若需要迁移邀请码等额外数据，应先在 v1 中评估旧 `seqNo` 与新租户 ID 的映射关系，单独设计迁移流程。

## 安全提示

- CSV 中包含租户客户端密钥，只应在受控环境中上传。
- 不要把文件提交到 Git、上传到 issue 或放入日志。
- 导入前备份当前数据目录。
- 导入后确认租户列表和 Sync 结果，再删除旧 v1 数据和导出文件。
