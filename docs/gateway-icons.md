# 消息渠道图标来源

`GatewaysScreen.kt` 按渠道标识使用 `app/src/main/res/drawable-nodpi/ic_gateway_*.png`。这些图片仅用于识别服务，相关标志权利归各自权利人所有。显示时保留原色和宽高比，无需在线下载。未知渠道使用通用消息图标。

| 渠道标识 | 资源后缀 | 原始来源 | 收录方式 |
| --- | --- | --- | --- |
| `telegram` | `telegram` | [Telegram](https://telegram.org/img/apple-touch-icon.png) | 原 PNG，180 × 180 |
| `qqofficial` | `qq` | [QQ](https://static-res.qq.com/static-res/imqq/qq-logo.png) | 原 PNG，62 × 62 |
| `napcat` | `napcat` | [NapCatQQ 文档站](https://napcat.napneko.icu/) 的[导航标志](https://napcat.napneko.icu/assets/newnewlogo.png) | 3053 × 4114 按比例缩小到 106 × 144 |
| `feishu` | `feishu` | [飞书](https://www.feishu.cn/favicon.ico) | ICO 中的 48 × 48 图像无损转为 PNG |
| `weixin` | `weixin` | [微信](https://res.wx.qq.com/a/wx_fed/assets/res/NTI4MWU5.ico) | 原 PNG，32 × 32 |
| `openclawweixin` | `openclaw` | [OpenClaw](https://openclaw.ai/apple-touch-icon.png) | 原 PNG，180 × 180 |

经过转换的两份源文件可用以下 SHA-256 校验。

- NapCatQQ `a3383e175fd6c9898881f60cda623e70f1856ab9ffb79291384b501496add50d`
- 飞书 `69da9be6053530750202e4f674d621274bd86a9fc23f44a16c5e6c7aa56dfd9e`
